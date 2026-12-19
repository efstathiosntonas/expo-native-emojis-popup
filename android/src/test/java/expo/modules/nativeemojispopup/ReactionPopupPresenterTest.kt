package expo.modules.nativeemojispopup

import android.app.Dialog
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.RootView
import com.facebook.react.uimanager.ThemedReactContext
import expo.modules.kotlin.AppContext
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class ReactionPopupPresenterTest {
  private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
  private val activity = controller.get()
  private val root = activity.window.decorView as ViewGroup
  private val presenter = ReactionPopupPresenter
  private val config = mapOf(
    "anchorId" to "row",
    "items" to listOf(mapOf("id" to "__plus__", "emoji" to "👍", "emoji_name" to "Like")),
    "animation" to mapOf("openDurationMs" to 0),
  )
  private val params = ReactionPopupShowParams.fromMap(config)
  private val results = mutableListOf<ReactionAction?>()
  private lateinit var anchor: EmojisPopupWrapper

  @Before
  @Suppress("DEPRECATION")
  fun setUp() {
    val app = Mockito.mock(AppContext::class.java)
    Mockito.`when`(app.currentActivity).thenReturn(activity)
    val react = Mockito.mock(ReactApplicationContext::class.java)
    Mockito.`when`(react.isBridgeless).thenReturn(true)
    anchor = EmojisPopupWrapper(ThemedReactContext(react, activity, null, 0), app).apply {
      anchorId = params.anchorId
      gestureMode = "longPressDrag"
      updateDragParams(config)
    }
    activity.setContentView(anchor, ViewGroup.LayoutParams(120, 80))
    idle()
  }

  @After
  fun tearDown() {
    controller.pause().stop().destroy()
    idle()
  }

  private fun idle(ms: Long = 500) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

  private fun overlays(host: ViewGroup = root) =
    (0 until host.childCount).map(host::getChildAt).filterIsInstance<ReactionPopupOverlayView>()

  private fun drag(options: ReactionPopupShowParams = params) =
    checkNotNull(presenter.showForDrag(activity, options, anchor) { results.add(it) }).also { idle() }

  private fun show(options: ReactionPopupShowParams = params) =
    CoroutineScope(Dispatchers.Main.immediate).async { presenter.show({ activity }, options) }
      .also { idle() }

  private fun touch(target: View, action: Int, down: Long) {
    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 10f, 10f, 0)
    try {
      assertTrue(target.dispatchTouchEvent(event))
    } finally {
      event.recycle()
    }
  }

  @Test fun stationaryPressConvertsToTapAndCancelsTheChild() {
    val actions = mutableListOf<Int>()
    val nativeGesture = mutableListOf<Int>()
    val reactRoot = object : FrameLayout(activity), RootView {
      override fun onChildStartedNativeGesture(childView: View?, ev: MotionEvent) {
        nativeGesture.add(ev.actionMasked)
      }

      override fun onChildEndedNativeGesture(childView: View, ev: MotionEvent) {
        nativeGesture.add(ev.actionMasked)
      }

      override fun handleException(t: Throwable) = throw t
    }
    (anchor.parent as ViewGroup).removeView(anchor)
    reactRoot.addView(anchor, 120, 80)
    activity.setContentView(reactRoot)
    anchor.addView(View(activity).apply {
      setOnTouchListener { _, event ->
        actions.add(event.actionMasked)
        true
      }
    }, 100, 60)
    idle()
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    touch(anchor, MotionEvent.ACTION_UP, down)
    assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), actions)
    assertEquals(listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP), nativeGesture)
    val overlay = overlays().single()
    assertTrue(overlay.contentView.isEnabled)
    assertTrue(overlay.getChildAt(0).performClick())
    idle()
    assertTrue(overlays().isEmpty())
  }

  @Test fun wrapperOwnsDeclinedTouchesAndRevokingDragOptionsRemovesTheOverlay() {
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    assertEquals(1, overlays().size)
    anchor.updateDragParams(null)
    idle()
    assertTrue(overlays().isEmpty())
    val tap = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, tap)
    touch(anchor, MotionEvent.ACTION_UP, tap)
    idle()
    assertTrue(overlays().isEmpty())
  }

  @Test fun aCancelledPressCannotStartADelayedDrag() {
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    touch(anchor, MotionEvent.ACTION_CANCEL, down)
    idle()
    assertTrue(overlays().isEmpty())
  }

  @Test fun changingValidOptionsDoesNotRetargetAnActiveTouch() {
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    anchor.updateDragParams(config + ("dismissOnDragOut" to true))
    idle()
    touch(anchor, MotionEvent.ACTION_UP, down)
    idle()
    assertTrue(overlays().single().contentView.isEnabled)
  }

  @Test fun staleTouchCannotSelectOrCancelAReplacement() {
    val old = drag()
    val current = drag()
    val tray = overlays().single().contentView
    val origin = IntArray(2)
    tray.getLocationOnScreen(origin)
    val x = origin[0] + tray.width / 2f
    val y = origin[1] + tray.height / 2f
    assertNull(presenter.updateDragPosition(old, x, y))
    assertEquals(ReactionAction.Select("__plus__"), presenter.updateDragPosition(current, x, y))
    presenter.endDrag(old)
    presenter.cancelDrag(old)
    assertEquals(listOf(null), results)
    presenter.endDrag(current)
    idle()
    assertEquals(listOf(null, ReactionAction.Select("__plus__")), results)
    assertTrue(overlays().isEmpty())
  }

  @Test fun backdropAlwaysConsumesTouchesAndConversionHonorsTheDismissPolicy() {
    val token = drag(params.copy(dismissOnBackdropPress = false))
    val overlay = overlays().single()
    val down = SystemClock.uptimeMillis()
    touch(overlay, MotionEvent.ACTION_DOWN, down)
    touch(overlay, MotionEvent.ACTION_UP, down)
    presenter.endDrag(token)
    assertFalse(overlay.getChildAt(0).isClickable)
    assertTrue(overlay.contentView.isEnabled)
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertEquals(listOf(null), results)
    assertTrue(overlays().isEmpty())
    assertFalse(activity.isFinishing)
  }

  @Test fun recycledAnchorClosesConvertedDragExactlyOnce() {
    presenter.endDrag(drag())
    anchor.anchorId = "next"
    idle()
    assertTrue(overlays().isEmpty())
    assertEquals(listOf(null), results)
  }

  @Test fun invalidReplacementLeavesTheCurrentSelectionAvailable() {
    val original = show()
    val overlay = overlays().single()
    val failed = show(params.copy(edgePadding = 200f))
    assertTrue(failed.isCompleted)
    val error = assertThrows(EmojisPopupException::class.java) { runBlocking { failed.await() } }
    assertEquals("INVALID_PARAMS", error.code)
    assertSame(overlay, overlays().single())
    assertFalse(original.isCompleted)
    overlay.contentView.onActivate!!(ReactionAction.Select("__plus__"))
    root.removeView(overlay)
    idle()
    assertTrue(original.isCompleted)
    assertEquals(mapOf("type" to "select", "id" to "__plus__"), runBlocking { original.await() })
  }

  @Test fun removingAnOpenOverlaySettlesShow() {
    val pending = show()
    root.removeView(overlays().single())
    idle()
    assertTrue(pending.isCompleted)
    assertEquals(mapOf("type" to "dismiss"), runBlocking { pending.await() })
  }

  @Test fun cancellingShowDoesNotRemoveItsReplacement() {
    val pending = show()
    pending.cancel()
    val next = show()
    assertTrue(pending.isCancelled)
    assertFalse(next.isCompleted)
    assertEquals(1, overlays().size)
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(next.isCompleted)
  }

  @Test fun anchorMovementUpdatesTheTrayButCenteringIgnoresTheAnchor() {
    drag()
    val tray = overlays().single().contentView
    val top = tray.top
    anchor.translationY = 350f
    idle()
    assertTrue(tray.top > top)
    drag(params.copy(centerOnScreen = true))
    val centered = overlays().single().contentView
    val center = centered.top
    anchor.translationY = 0f
    idle()
    assertEquals(center, centered.top)
    assertEquals(root.width / 2f, centered.left + centered.width / 2f, 1f)
    assertEquals(root.height / 2f, centered.top + centered.height / 2f, 24f)
  }

  @Test fun dialogAnchorPresentsInItsOwnWindow() {
    (anchor.parent as ViewGroup).removeView(anchor)
    val dialog = Dialog(activity)
    dialog.setContentView(anchor, ViewGroup.LayoutParams(220, 200))
    dialog.show()
    idle()
    val pending = show()
    assertTrue(overlays().isEmpty())
    assertEquals(1, overlays(dialog.window!!.decorView as ViewGroup).size)
    dialog.dismiss()
    idle()
    assertTrue(pending.isCompleted)
    assertEquals(mapOf("type" to "dismiss"), runBlocking { pending.await() })
  }

  @Test
  @Config(sdk = [24, 34])
  fun modalBackHandlersAreRestoredAfterDismissal() {
    (anchor.parent as ViewGroup).removeView(anchor)
    val dialog = ComponentDialog(activity)
    var modalBackCount = 0
    dialog.setOnKeyListener { _, key, _ ->
      if (key == KeyEvent.KEYCODE_BACK) modalBackCount++
      true
    }
    dialog.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() {
        modalBackCount++
      }
    })
    dialog.setContentView(anchor, ViewGroup.LayoutParams(220, 200))
    dialog.show()
    try {
      idle()
      val window = checkNotNull(dialog.window)
      val original = window.callback
      val first = show()
      window.callback!!.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
      idle()
      assertTrue(first.isCompleted)
      assertSame(original, window.callback)
      val second = show()
      dialog.onBackPressedDispatcher.onBackPressed()
      idle()
      assertTrue(second.isCompleted)
      assertEquals(0, modalBackCount)
      dialog.onBackPressedDispatcher.onBackPressed()
      assertEquals(1, modalBackCount)
    } finally {
      dialog.dismiss()
    }
  }
}
