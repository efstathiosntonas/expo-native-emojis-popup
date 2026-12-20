package expo.modules.nativeemojispopup

import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import androidx.activity.ComponentActivity
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.ThemedReactContext
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.ViewEvent
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.MockedConstruction
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class ReactionPopupJsContractTest {
  private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
  private val activity = controller.get()
  private val item = mapOf("id" to "one", "emoji" to "👍", "emoji_name" to "Like")
  private val config = mapOf(
    "anchorId" to "contract",
    "items" to listOf(item),
    "animation" to mapOf("openDurationMs" to 0),
  )
  private val events = mutableListOf<Pair<String, Map<*, *>>>()
  private lateinit var eventSink: MockedConstruction<ViewEvent<*>>
  private lateinit var anchor: EmojisPopupWrapper

  @Before
  @Suppress("DEPRECATION", "UNCHECKED_CAST")
  fun setUp() {
    eventSink = Mockito.mockConstruction(ViewEvent::class.java) { event, context ->
      val name = context.arguments().first() as String
      Mockito.doAnswer {
        events.add(name to it.arguments[0] as Map<*, *>)
        Unit
      }.`when`(event as ViewEvent<Map<String, Any>>).invoke(Mockito.anyMap())
    }
    val app = Mockito.mock(AppContext::class.java)
    Mockito.`when`(app.currentActivity).thenReturn(activity)
    val react = Mockito.mock(ReactApplicationContext::class.java)
    Mockito.`when`(react.isBridgeless).thenReturn(true)
    anchor = EmojisPopupWrapper(ThemedReactContext(react, activity, null, 0), app).apply {
      anchorId = "contract"
      gestureProps.mode = "longPressDrag"
      onViewDidUpdateProps()
    }
    activity.setContentView(anchor, ViewGroup.LayoutParams(120, 80))
    idle()
  }

  @After
  fun tearDown() {
    try {
      controller.pause().stop().destroy()
      idle()
    } finally {
      eventSink.close()
    }
  }

  // Mirrors Expo: props are stored first, then OnViewDidUpdateProps applies them.
  private fun EmojisPopupWrapper.updateDragParams(value: Map<String, Any?>?) {
    gestureProps.updateDragParams(value)
    onViewDidUpdateProps()
  }

  private fun idle(ms: Long = 500) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

  private fun overlays() =
    (activity.window.decorView as ViewGroup).let { root ->
      (0 until root.childCount).map(root::getChildAt).filterIsInstance<ReactionPopupOverlayView>()
    }

  @Test fun hoverHapticIsOptIn() {
    assertFalse(ReactionPopupShowParams.fromMap(config).haptics.onHover)
    assertFalse(ReactionPopupShowParams.fromMap(config + ("haptics" to mapOf("onSelect" to true))).haptics.onHover)
    assertTrue(ReactionPopupShowParams.fromMap(config + ("haptics" to mapOf("onHover" to true))).haptics.onHover)
    val error = assertThrows(EmojisPopupException::class.java) {
      ReactionPopupShowParams.fromMap(config + ("haptics" to mapOf("onHover" to 1)))
    }
    assertEquals("INVALID_PARAMS", error.code)
  }

  private fun hoverTicks(haptics: Map<String, Any>): Int {
    val tray = ReactionPopupLayout(activity, ReactionPopupShowParams.fromMap(config + ("haptics" to haptics)))
    activity.setContentView(tray, FrameLayout.LayoutParams(200, 80))
    idle(100)
    val scroll = tray.getChildAt(0) as HorizontalScrollView
    val origin = IntArray(2)
    scroll.getLocationOnScreen(origin)
    tray.updateHover(origin[0] + 23f, origin[1] + scroll.height / 2f)
    val ticks = if (shadowOf(tray).lastHapticFeedbackPerformed() == HapticFeedbackConstants.CLOCK_TICK) 1 else 0
    tray.clearHover()
    idle(1200)
    return ticks
  }

  @Test fun hoverTicksOnlyWhenEnabled() {
    assertEquals(0, hoverTicks(mapOf("onSelect" to true)))
    assertEquals(1, hoverTicks(mapOf("onHover" to true)))
  }

  @Test fun invalidDragParamsAreReportedOnceAndDisableTheHold() {
    anchor.updateDragParams(config + ("items" to emptyList<Any>()))
    anchor.updateDragParams(config + ("items" to emptyList<Any>()))
    assertEquals(
      listOf("onDragParamsError" to mapOf("code" to "EMPTY_ITEMS", "message" to "Emojis popup requires at least one item.")),
      events,
    )
    assertEquals(null, anchor.gestureProps.params)

    anchor.updateDragParams(config + ("haptics" to mapOf("onHover" to "yes")))
    assertEquals(2, events.size)
    assertEquals(mapOf("code" to "INVALID_PARAMS", "message" to "onHover must be a boolean."), events.last().second)

    anchor.updateDragParams(config)
    anchor.updateDragParams(config)
    assertEquals("contract", anchor.gestureProps.params?.anchorId)
    assertEquals(2, events.size)
  }

  @Test fun equalDragParamsKeepTheParsedOptions() {
    anchor.updateDragParams(config)
    val parsed = anchor.gestureProps.params
    anchor.updateDragParams(HashMap(config))
    assertTrue(parsed === anchor.gestureProps.params)
    anchor.updateDragParams(config + ("selectedId" to "one"))
    assertEquals("one", anchor.gestureProps.params?.selectedId)
    anchor.updateDragParams(null)
    assertEquals(null, anchor.gestureProps.params)
    assertTrue(events.isEmpty())
  }

  @Test fun showReportsOpenOnlyAfterPresenting() {
    val opened = mutableListOf<Int>()
    val shown = CoroutineScope(Dispatchers.Main.immediate).async {
      ReactionPopupPresenter.show({ activity }, ReactionPopupShowParams.fromMap(config)) { opened.add(overlays().size) }
    }
    idle()
    assertEquals(listOf(1), opened)
    assertFalse(shown.isCompleted)

    val missing = CoroutineScope(Dispatchers.Main.immediate).async {
      runCatching {
        ReactionPopupPresenter.show({ activity }, ReactionPopupShowParams.fromMap(config + ("anchorId" to "missing"))) {
          opened.add(-1)
        }
      }
    }
    idle()
    val failure = runBlocking { missing.await() }.exceptionOrNull()
    assertEquals("ANCHOR_NOT_FOUND", (failure as EmojisPopupException).code)
    assertEquals(listOf(1), opened)
  }
}
