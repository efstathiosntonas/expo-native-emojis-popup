package expo.modules.nativeemojispopup

import android.app.Dialog
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.RootView
import com.facebook.react.uimanager.ThemedReactContext
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.ViewEvent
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
import org.mockito.MockedConstruction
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
  private val events = mutableListOf<String>()
  private lateinit var eventSink: MockedConstruction<ViewEvent<*>>
  private lateinit var anchor: EmojisPopupWrapper

  @Before
  @Suppress("DEPRECATION", "UNCHECKED_CAST")
  fun setUp() {
    // Expo's delegate creates a ViewEvent per emission. Observe invoke, before the JS bridge.
    eventSink = Mockito.mockConstruction(ViewEvent::class.java) { event, context ->
      val name = context.arguments().first() as String
      Mockito.doAnswer {
        events.add(name)
        Unit
      }.`when`(event as ViewEvent<Map<String, Any>>).invoke(Mockito.anyMap())
    }
    val app = Mockito.mock(AppContext::class.java)
    Mockito.`when`(app.currentActivity).thenReturn(activity)
    val react = Mockito.mock(ReactApplicationContext::class.java)
    Mockito.`when`(react.isBridgeless).thenReturn(true)
    anchor = EmojisPopupWrapper(ThemedReactContext(react, activity, null, 0), app).apply {
      anchorId = params.anchorId
      enableDrag(config)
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
  private fun EmojisPopupWrapper.enableDrag(options: Map<String, Any?>) {
    gestureProps.mode = "longPressDrag"
    gestureProps.updateDragParams(options)
    onViewDidUpdateProps()
  }

  private fun EmojisPopupWrapper.setGestureMode(mode: String) {
    gestureProps.mode = mode
    onViewDidUpdateProps()
  }

  private fun EmojisPopupWrapper.setDragParams(options: Map<String, Any?>?) {
    gestureProps.updateDragParams(options)
    onViewDidUpdateProps()
  }

  private fun sibling(id: String, options: Map<String, Any?>? = config + ("anchorId" to id)) =
    EmojisPopupWrapper(anchor.context, anchor.appContext).apply {
      anchorId = id
      if (options != null) enableDrag(options)
      (anchor.parent as ViewGroup).addView(this, 120, 80)
      idle()
    }

  private fun showError(options: ReactionPopupShowParams = params): String {
    val failed = show(options)
    assertTrue(failed.isCompleted)
    return assertThrows(EmojisPopupException::class.java) { runBlocking { failed.await() } }.code
  }

  private fun refreshInsets() {
    root.requestApplyInsets()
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

  private fun touch(
    target: View,
    action: Int,
    down: Long,
    time: Long = SystemClock.uptimeMillis(),
    x: Float = 10f,
    y: Float = 10f,
    pointerId: Int = 0,
    handled: Boolean = true,
  ) {
    val event = MotionEvent.obtain(
      down, time, action, 1,
      arrayOf(MotionEvent.PointerProperties().apply { id = pointerId; toolType = MotionEvent.TOOL_TYPE_FINGER }),
      arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y }),
      0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
    )
    try {
      assertEquals(handled, target.dispatchTouchEvent(event))
    } finally {
      event.recycle()
    }
  }

  private fun View.centre(): Pair<Float, Float> {
    val at = IntArray(2).also(::getLocationInWindow)
    return at[0] + width / 2f to at[1] + height / 2f
  }

  private fun View.moveTo(left: Int, top: Int) {
    (layoutParams as ViewGroup.MarginLayoutParams).setMargins(left, top, 0, 0)
    requestLayout()
    idle()
  }

  private fun blocker() = View(activity).apply {
    isClickable = true
    (anchor.parent as ViewGroup).addView(this, 120, 80)
    moveTo(0, 200)
  }

  // Dispatches through Window.Callback, like the system, so the window sees every pointer.
  private fun windowTouch(action: Int, down: Long, vararg points: Pair<Float, Float>) {
    val properties = Array(points.size) {
      MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER }
    }
    val coords = Array(points.size) { MotionEvent.PointerCoords().apply { x = points[it].first; y = points[it].second } }
    val event = MotionEvent.obtain(
      down, SystemClock.uptimeMillis(), action, points.size, properties, coords,
      0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
    )
    try {
      activity.window.callback.dispatchTouchEvent(event)
    } finally {
      event.recycle()
    }
  }

  private fun mountUnderReact(
    onStart: (MotionEvent) -> Unit,
    onEnd: (MotionEvent) -> Unit,
    onChild: (MotionEvent) -> Unit,
  ): FrameLayout {
    val reactRoot = object : FrameLayout(activity), RootView {
      override fun onChildStartedNativeGesture(childView: View?, ev: MotionEvent) {
        onStart(ev)
      }

      override fun onChildEndedNativeGesture(childView: View, ev: MotionEvent) {
        onEnd(ev)
      }

      override fun handleException(t: Throwable) = throw t
    }
    (anchor.parent as ViewGroup).removeView(anchor)
    reactRoot.addView(anchor, 120, 80)
    activity.setContentView(reactRoot)
    anchor.addView(View(activity).apply {
      setOnTouchListener { _, event ->
        onChild(event)
        true
      }
    }, 100, 60)
    idle()
    return reactRoot
  }

  @Test fun stationaryPressConvertsToTapAndCancelsTheChild() {
    val actions = mutableListOf<Int>()
    val nativeGesture = mutableListOf<Int>()
    mountUnderReact(
      { nativeGesture.add(it.actionMasked) },
      { nativeGesture.add(it.actionMasked) },
      { actions.add(it.actionMasked) },
    )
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
    assertEquals(listOf("onDragDismiss"), events)
  }

  @Test fun wrapperOwnsDeclinedTouchesAndRevokingDragOptionsRemovesTheOverlay() {
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    assertEquals(1, overlays().size)
    anchor.setDragParams(null)
    idle()
    assertTrue(overlays().isEmpty())
    assertEquals(listOf("onDragDismiss"), events)
    val tap = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, tap)
    touch(anchor, MotionEvent.ACTION_UP, tap)
    idle()
    assertTrue(overlays().isEmpty())
    assertEquals(listOf("onDragDismiss", "onTap"), events)
  }

  @Test fun aCancelledPressCannotStartADelayedDrag() {
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    touch(anchor, MotionEvent.ACTION_CANCEL, down)
    idle()
    assertTrue(overlays().isEmpty())
    assertTrue(events.isEmpty())
  }

  @Test fun earlyDismissalDrainsTheCancelledTouchUntilRelease() {
    val order = mutableListOf<String>()
    mountUnderReact(
      { order.add("start") },
      { order.add("end ${it.actionMasked}") },
      { order.add("child ${it.actionMasked}") },
    )
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(overlays().isEmpty())
    assertEquals(listOf("onDragDismiss"), events)
    val claimed = listOf("child ${MotionEvent.ACTION_DOWN}", "start", "child ${MotionEvent.ACTION_CANCEL}")
    assertEquals(claimed, order)
    touch(anchor, MotionEvent.ACTION_MOVE, down)
    touch(anchor, MotionEvent.ACTION_UP, down)
    assertEquals(claimed + "end ${MotionEvent.ACTION_UP}", order)
    assertEquals(listOf("onDragDismiss"), events)
  }

  @Test fun replacementSurvivesOldTouchAndDetachBalancesAnInterruptedGesture() {
    val endings = mutableListOf<Int>()
    val reactRoot = mountUnderReact({}, { endings.add(it.actionMasked) }, {})
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    val replacement = show()
    assertTrue(endings.isEmpty())
    touch(anchor, MotionEvent.ACTION_CANCEL, down)
    assertEquals(listOf(MotionEvent.ACTION_CANCEL), endings)
    assertFalse(replacement.isCompleted)
    touch(anchor, MotionEvent.ACTION_DOWN, SystemClock.uptimeMillis())
    idle()
    assertTrue(replacement.isCompleted)
    anchor.setGestureMode("none")
    assertEquals(1, endings.size)
    reactRoot.removeView(anchor)
    assertEquals(listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_CANCEL), endings)
  }

  @Test fun secondPointerDismissesOnceButOnlyTheFinalUpEndsTheNativeGesture() {
    val endings = mutableListOf<Int>()
    val actions = mutableListOf<Int>()
    mountUnderReact({}, { endings.add(it.actionMasked) }, { actions.add(it.actionMasked) })
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    for (action in listOf(MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP)) {
      val event = MotionEvent.obtain(
        down, SystemClock.uptimeMillis(), action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2,
        Array(2) { index -> MotionEvent.PointerProperties().apply {
          id = index
          toolType = MotionEvent.TOOL_TYPE_FINGER
        } },
        Array(2) { index -> MotionEvent.PointerCoords().apply { x = 10f + index * 20f; y = 10f } },
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
      )
      try {
        assertTrue(anchor.dispatchTouchEvent(event))
      } finally {
        event.recycle()
      }
      assertTrue(endings.isEmpty())
      assertEquals(listOf("onDragDismiss"), events)
    }
    touch(anchor, MotionEvent.ACTION_UP, down)
    idle()
    assertTrue(overlays().isEmpty())
    assertEquals(listOf(MotionEvent.ACTION_UP), endings)
    assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), actions)
    assertEquals(listOf("onDragDismiss"), events)
  }

  @Test fun newDownRetiresInterruptedGestureAndAllowsNextTap() {
    val endings = mutableListOf<Int>()
    mountUnderReact({}, { endings.add(it.actionMasked) }, {})
    touch(anchor, MotionEvent.ACTION_DOWN, SystemClock.uptimeMillis())
    idle()
    anchor.setDragParams(null)
    idle()
    assertTrue(endings.isEmpty())
    val next = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, next)
    assertEquals(listOf(MotionEvent.ACTION_CANCEL), endings)
    touch(anchor, MotionEvent.ACTION_UP, next)
    assertEquals(listOf("onDragDismiss", "onTap"), events)
  }

  @Test fun reactCancellationUsesCurrentTimeAndRootCoordinatesWhileChildStaysLocal() {
    val origin = IntArray(2)
    var started = false
    var childCancelled = false
    var down = 0L
    val reactRoot = mountUnderReact({ event ->
      started = true
      assertEquals(MotionEvent.ACTION_CANCEL, event.actionMasked)
      assertEquals(down, event.downTime)
      assertEquals(SystemClock.uptimeMillis(), event.eventTime)
      assertEquals(7, event.getPointerId(0))
      assertEquals(45f, event.x, 0f)
      assertEquals(92f, event.y, 0f)
      assertEquals(origin[0] + 45f, event.rawX, 0f)
      assertEquals(origin[1] + 92f, event.rawY, 0f)
    }, {}, { event ->
      if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
        childCancelled = true
        assertTrue(started)
        assertEquals(6f, event.x, 0f)
        assertEquals(9f, event.y, 0f)
        assertEquals(7, event.getPointerId(0))
      }
    })
    reactRoot.translationX = 16f
    reactRoot.translationY = 22f
    anchor.translationX = 35f
    anchor.translationY = 80f
    anchor.getChildAt(0).translationX = 4f
    anchor.getChildAt(0).translationY = 3f
    reactRoot.getLocationOnScreen(origin)
    down = SystemClock.uptimeMillis()
    val event = MotionEvent.obtain(
      down, down, MotionEvent.ACTION_DOWN, 1,
      arrayOf(MotionEvent.PointerProperties().apply { id = 7; toolType = MotionEvent.TOOL_TYPE_FINGER }),
      arrayOf(MotionEvent.PointerCoords().apply { x = origin[0] + 45f; y = origin[1] + 92f }),
      0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
    )
    try {
      event.setLocation(10f, 12f)
      assertTrue(anchor.dispatchTouchEvent(event))
    } finally {
      event.recycle()
    }
    idle()
    assertTrue(started && childCancelled)
    touch(anchor, MotionEvent.ACTION_CANCEL, down)
  }

  @Test fun delayedDownUsesTheOriginalDeadline() {
    val down = SystemClock.uptimeMillis() - 80
    touch(anchor, MotionEvent.ACTION_DOWN, down, down)
    idle(269)
    assertTrue(overlays().isEmpty())
    idle(1)
    assertEquals(1, overlays().size)
    touch(anchor, MotionEvent.ACTION_UP, down)
    idle()
    assertTrue(overlays().single().contentView.isEnabled)
    assertTrue(events.isEmpty())
  }

  @Test fun queuedReleaseAtDeadlineCancelsChildWithoutReopeningTheFinishedReactGesture() {
    val actions = mutableListOf<Int>()
    mountUnderReact({ fail("React already received UP") }, { fail("Unexpected end") }, { actions.add(it.actionMasked) })
    val down = SystemClock.uptimeMillis() - 350
    touch(anchor, MotionEvent.ACTION_DOWN, down, down)
    touch(anchor, MotionEvent.ACTION_UP, down)
    idle()
    assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), actions)
    assertTrue(overlays().single().contentView.isEnabled)
    assertTrue(events.isEmpty())
  }

  @Test fun failedHoldLeavesTheChildAloneAndCannotRetryAtRelease() {
    val actions = mutableListOf<Int>()
    mountUnderReact({ fail("Unexpected cancellation") }, { fail("Unexpected end") }, { actions.add(it.actionMasked) })
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    anchor.visibility = View.INVISIBLE
    idle()
    anchor.visibility = View.VISIBLE
    touch(anchor, MotionEvent.ACTION_UP, down)
    idle()
    assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), actions)
    assertTrue(overlays().isEmpty())
    assertTrue(events.isEmpty())
  }

  @Test fun nestedHoldBelongsToTheInnerWrapperThroughRelease() {
    val inner = EmojisPopupWrapper(anchor.context, anchor.appContext).apply {
      anchorId = "inner"
      enableDrag(config + ("anchorId" to anchorId))
    }
    anchor.addView(inner, 100, 60)
    idle()
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    idle()
    assertTrue(events.isEmpty())
    val overlay = overlays().single()
    touch(anchor, MotionEvent.ACTION_UP, down)
    assertTrue(overlay.contentView.isEnabled)
    anchor.anchorId = "rebound-outer"
    assertSame(overlay, overlays().single())
    inner.anchorId = "rebound-inner"
    assertTrue(overlays().isEmpty())
    assertTrue(events.isEmpty())
  }

  @Test fun rebindingDropsOldWrapperEventsWhetherDraggingOrConverted() {
    for (converted in listOf(false, true)) {
      anchor.anchorId = "row"
      anchor.enableDrag(config)
      val down = SystemClock.uptimeMillis()
      touch(anchor, MotionEvent.ACTION_DOWN, down)
      idle()
      if (converted) touch(anchor, MotionEvent.ACTION_UP, down)
      assertEquals(1, overlays().size)
      if (converted) anchor.gestureProps.updateDragParams(null) else anchor.gestureProps.mode = "none"
      anchor.anchorId = "next"
      anchor.onViewDidUpdateProps()
      if (!converted) touch(anchor, MotionEvent.ACTION_UP, down)
      idle()
      assertTrue(overlays().isEmpty())
      assertTrue(events.isEmpty())
    }
    val pending = show(params.copy(anchorId = "next"))
    anchor.anchorId = "third"
    idle()
    assertTrue(pending.isCompleted)
    assertEquals(mapOf("type" to "dismiss"), runBlocking { pending.await() })
  }

  @Test fun changingValidOptionsDoesNotRetargetAnActiveTouch() {
    val down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    anchor.setDragParams(config + ("dismissOnDragOut" to true))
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

  @Test fun invisibleReplacementFailsBeforeReadingAnyTargets() {
    val original = show()
    val overlay = overlays().single()
    val hidden = EmojisPopupWrapper(anchor.context, anchor.appContext).apply {
      anchorId = "hidden"
      visibility = View.INVISIBLE
    }
    val parent = anchor.parent as ViewGroup
    parent.addView(hidden, 120, 80)
    idle()
    var reads = 0
    val items = object : AbstractList<ReactionPopupItemPayload>() {
      override val size = 10
      override fun get(index: Int): ReactionPopupItemPayload {
        reads++
        return params.items.single()
      }
    }
    val failed = show(params.copy(anchorId = "hidden", items = items))
    assertTrue(failed.isCompleted)
    val error = assertThrows(EmojisPopupException::class.java) { runBlocking { failed.await() } }
    assertEquals("ANCHOR_NOT_MEASURABLE", error.code)
    assertEquals(0, reads)
    assertSame(overlay, overlays().single())
    assertFalse(original.isCompleted)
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

  @Test fun stationaryHoverFollowsAHorizontalOffsetBeforeRelease() {
    anchor.translationX = 120f
    anchor.translationY = 280f
    val options = params.copy(items = (1..3).map { params.items.single().copy(id = "$it", emojiName = "Item $it") })
    val token = drag(options)
    val tray = overlays().single().contentView
    val label = tray.getChildAt(1) as TextView
    val origin = IntArray(2)
    tray.getLocationOnScreen(origin)
    val x = origin[0] + tray.width / 2f
    val y = origin[1] + tray.height / 2f
    assertEquals(ReactionAction.Select("2"), presenter.updateDragPosition(token, x, y))
    idle()
    val left = tray.left
    val stride = tray.dp(params.style.itemSize) + tray.dp(params.style.gap)
    anchor.translationX += stride
    idle()
    assertEquals(left + stride, tray.left)
    assertEquals(ReactionAction.Select("1"), tray.hoveredAction)
    assertEquals("Item 1", label.text.toString())
    presenter.endDrag(token)
    assertEquals(listOf(ReactionAction.Select("1")), results)
  }

  @Test fun changedSafeAreaCanHideAndRestoreALabelWithoutMovingTheTray() {
    anchor.translationY = 120f
    val token = drag(params.copy(preferredPlacement = ReactionPopupPlacement.BELOW))
    val overlay = overlays().single()
    val tray = overlay.contentView
    val label = tray.getChildAt(1)
    val origin = IntArray(2)
    tray.getLocationOnScreen(origin)
    val selected = presenter.updateDragPosition(token, origin[0] + tray.width / 2f, origin[1] + tray.height / 2f)
    idle()
    assertEquals(ReactionAction.Select("__plus__"), selected)
    assertEquals(1f, label.alpha, 0f)
    val oldTop = tray.top
    tray.getLocationInWindow(origin)
    val safeTop = origin[1] - tray.dp(params.edgePadding) - 1
    val insets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, safeTop, 0, 0))
      .build()
    Mockito.mockStatic(ViewCompat::class.java, Mockito.CALLS_REAL_METHODS).use { compat ->
      compat.`when`<WindowInsetsCompat> { ViewCompat.getRootWindowInsets(root) }.thenReturn(insets)
      compat.`when`<WindowInsetsCompat> { ViewCompat.getRootWindowInsets(tray) }.thenReturn(insets)
      refreshInsets()
      assertEquals(oldTop, tray.top)
      assertEquals(selected, tray.hoveredAction)
      assertEquals(0f, label.alpha, 0f)
    }
    refreshInsets()
    assertEquals(oldTop, tray.top)
    assertEquals(1f, label.alpha, 0f)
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

  @Test fun modalEscapeHandlesOnlyTheActiveTrayAndLeavesANewerWindowCallbackInstalled() {
    (anchor.parent as ViewGroup).removeView(anchor)
    val dialog = ComponentDialog(activity)
    val modalKeys = mutableListOf<Int>()
    dialog.setOnKeyListener { _, key, _ -> modalKeys.add(key); true }
    dialog.setContentView(anchor, ViewGroup.LayoutParams(220, 200))
    dialog.show()
    try {
      idle()
      val window = checkNotNull(dialog.window)
      val original = window.callback
      val first = show()
      val delegate = checkNotNull(window.callback)
      assertNotSame(original, delegate)
      val outer = object : Window.Callback by delegate {}
      window.callback = outer
      outer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A))
      outer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE))
      assertFalse(first.isCompleted)
      outer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
      idle()
      assertTrue(first.isCompleted)
      assertEquals(listOf(KeyEvent.KEYCODE_A), modalKeys)
      assertSame(outer, window.callback)
      // Check both possible retention paths directly, without relying on GC timing.
      val references = delegate.javaClass.declaredFields.map { it.isAccessible = true; it.get(delegate) }
      assertFalse(references.any { it is ReactionPopupOverlayView || it is OnBackPressedCallback })
      outer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
      assertEquals(listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_ESCAPE), modalKeys)
    } finally {
      dialog.dismiss()
    }
  }

  @Test fun aFocusedTextFieldKeepsFocusWhileEscapeStillDismisses() {
    val input = EditText(activity)
    (anchor.parent as ViewGroup).addView(input, 200, 60)
    idle()
    assertTrue(input.requestFocus())
    val original = activity.window.callback
    assertTrue(original is WindowPointers)
    val pending = show()
    assertTrue(input.isFocused)
    val callback = checkNotNull(activity.window.callback)
    assertNotSame(original, callback)
    callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE))
    callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
    idle()
    assertEquals(mapOf("type" to "dismiss"), runBlocking { pending.await() })
    assertTrue(input.isFocused)
    assertSame(original, activity.window.callback)
    val next = show()
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(next.isCompleted)
    assertTrue(input.isFocused)
    assertFalse(activity.isFinishing)
  }

  @Test fun trayIsModalForTalkBackAndReturnsFocusToTheAnchor() {
    val manager = activity.getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
    // Robolectric leaves the window GONE, which clears accessibility focus on every traversal.
    root.parent.javaClass.getMethod("dispatchAppVisibility", Boolean::class.java).invoke(root.parent, true)
    val row = Button(activity).apply { text = "Row" }
    anchor.addView(row, 100, 60)
    val behind = (0 until root.childCount).map(root::getChildAt)
    behind.first().importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    val before = behind.map { it.importantForAccessibility }
    idle()
    val pending = show()
    idle()
    val overlay = overlays().single()
    assertEquals("Reactions", ViewCompat.getAccessibilityPaneTitle(overlay))
    assertTrue(behind.all { it.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS })
    assertFalse(row.isImportantForAccessibility)
    val like = checkNotNull(overlay.contentView.findViewWithText("Like"))
    assertTrue(like.createAccessibilityNodeInfo().isAccessibilityFocused)
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(pending.isCompleted)
    assertEquals(before, behind.map { it.importantForAccessibility })
    assertTrue(row.createAccessibilityNodeInfo().isAccessibilityFocused)
  }

  private fun View.findViewWithText(label: String): View? {
    val found = ArrayList<View>()
    findViewsWithText(found, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
    return found.firstOrNull()
  }

  @Test fun aSecondFingerOnAnotherRowRefusesBothHolds() {
    val other = sibling("other").apply { moveTo(200, 0) }
    val down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    idle(100)
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    idle()
    assertTrue(overlays().isEmpty())
    windowTouch(MotionEvent.ACTION_POINTER_UP, down, anchor.centre(), other.centre())
    windowTouch(MotionEvent.ACTION_UP, down, other.centre())
    assertTrue(events.isEmpty())
    val next = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, next, other.centre())
    idle()
    assertEquals(1, overlays().size)
  }

  @Test fun aSecondRowHoldsFromItsOwnLandingOnceTheFirstFingerLifts() {
    val other = sibling("other").apply { moveTo(200, 0) }
    val down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    idle(100)
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    idle(100)
    windowTouch(MotionEvent.ACTION_POINTER_UP, down, anchor.centre(), other.centre())
    assertEquals(listOf("onTap"), events)
    idle(249)
    assertTrue(overlays().isEmpty())
    idle(1)
    assertEquals(1, overlays().size)
  }

  @Test fun aFingerAnywhereOnTheWindowRefusesAHold() {
    val other = blocker()
    val down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    idle(100)
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    idle()
    assertTrue(overlays().isEmpty())
    windowTouch(SECOND_UP, down, anchor.centre(), other.centre())
    windowTouch(MotionEvent.ACTION_UP, down, anchor.centre())
    assertTrue(events.isEmpty())
  }

  @Test fun aMissedUpOrCancelCannotRefuseHoldsForever() {
    val other = blocker()
    val tracker = activity.window.callback as WindowPointers
    var down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    assertEquals(2, tracker.count)
    // Both UPs are lost; the next gesture starts a fresh count.
    down = SystemClock.uptimeMillis() + 1
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    assertEquals(1, tracker.count)
    idle()
    assertEquals(1, overlays().size)
    windowTouch(MotionEvent.ACTION_UP, down, anchor.centre())
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(overlays().isEmpty())
    down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    windowTouch(MotionEvent.ACTION_CANCEL, down, anchor.centre(), other.centre())
    assertEquals(0, tracker.count)
  }

  @Test fun aTrackerOutsideTheCallbackChainIsIgnored() {
    val other = blocker()
    val tracker = activity.window.callback as WindowPointers
    val down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    activity.window.callback = activity
    windowTouch(MotionEvent.ACTION_DOWN, SystemClock.uptimeMillis() + 1, anchor.centre())
    idle()
    assertEquals(2, tracker.count)
    assertEquals(1, overlays().size)
  }

  @Test fun detachingOrChangingWindowResetsTracking() {
    val other = blocker()
    val tracker = activity.window.callback as WindowPointers
    val down = SystemClock.uptimeMillis()
    windowTouch(MotionEvent.ACTION_DOWN, down, anchor.centre())
    windowTouch(SECOND_DOWN, down, anchor.centre(), other.centre())
    val parent = anchor.parent as ViewGroup
    parent.removeView(anchor)
    assertEquals(0, tracker.count)
    parent.addView(anchor, 120, 80)
    idle()
    assertSame(tracker, activity.window.callback)
    parent.removeView(anchor)
    val dialog = ComponentDialog(activity)
    dialog.setContentView(anchor, ViewGroup.LayoutParams(120, 80))
    dialog.show()
    try {
      idle()
      val dialogTracker = checkNotNull(dialog.window).callback
      assertTrue(dialogTracker is WindowPointers)
      assertNotSame(tracker, dialogTracker)
    } finally {
      dialog.dismiss()
    }
  }

  @Test fun holdAndTapTolerateTwentyDpOfDrift() {
    var down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    touch(anchor, MotionEvent.ACTION_MOVE, down, x = 28f)
    idle()
    assertEquals(1, overlays().size)
    touch(anchor, MotionEvent.ACTION_UP, down, x = 28f)
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertEquals(listOf("onDragDismiss"), events)
    down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    touch(anchor, MotionEvent.ACTION_MOVE, down, x = 28f)
    touch(anchor, MotionEvent.ACTION_UP, down, x = 28f)
    assertEquals(listOf("onDragDismiss", "onTap"), events)
    down = SystemClock.uptimeMillis()
    touch(anchor, MotionEvent.ACTION_DOWN, down)
    touch(anchor, MotionEvent.ACTION_MOVE, down, x = 31f)
    idle()
    touch(anchor, MotionEvent.ACTION_UP, down, x = 31f, handled = false)
    assertTrue(overlays().isEmpty())
    assertEquals(listOf("onDragDismiss", "onTap"), events)
  }

  @Test fun aNewHoldStartsWhileThePreviousTrayFadesOut() {
    val (x, y) = IntArray(2).also(anchor::getLocationInWindow).map { it + 10f }
    var down = SystemClock.uptimeMillis()
    touch(root, MotionEvent.ACTION_DOWN, down, x = x, y = y)
    idle()
    val closing = overlays().single()
    touch(root, MotionEvent.ACTION_UP, down, x = x, y = y)
    activity.onBackPressedDispatcher.onBackPressed()
    assertSame(closing, overlays().single())
    down = SystemClock.uptimeMillis()
    touch(root, MotionEvent.ACTION_DOWN, down, x = x, y = y)
    idle()
    assertNotSame(closing, overlays().single())
    assertEquals(listOf("onDragDismiss"), events)
  }

  @Test fun aZeroSizeWrapperIsMeasuredByItsChildren() {
    (anchor.parent as ViewGroup).clipChildren = false
    val wrapper = sibling("zero", options = null)
    wrapper.layoutParams = FrameLayout.LayoutParams(0, 0)
    wrapper.addView(View(activity), 100, 60)
    idle()
    assertEquals(0, wrapper.width)
    val pending = show(params.copy(anchorId = "zero"))
    assertFalse(pending.isCompleted)
    assertEquals(1, overlays().size)
  }

  @Test fun aTransparentAnchorCannotOpenButAnOpenTraySurvivesAFade() {
    anchor.alpha = 0f
    assertEquals("ANCHOR_NOT_MEASURABLE", showError())
    touch(anchor, MotionEvent.ACTION_DOWN, SystemClock.uptimeMillis())
    idle()
    assertTrue(overlays().isEmpty())
    touch(anchor, MotionEvent.ACTION_CANCEL, SystemClock.uptimeMillis())
    anchor.alpha = 1f
    val parent = anchor.parent as View
    parent.alpha = 0.005f
    assertEquals("ANCHOR_NOT_MEASURABLE", showError())
    parent.alpha = 1f
    val pending = show()
    anchor.alpha = 0f
    idle()
    assertFalse(pending.isCompleted)
    assertEquals(1, overlays().size)
  }

  @Test fun showPrefersAVisibleCopyOfADuplicatedAnchor() {
    sibling("row", options = null).visibility = View.INVISIBLE
    idle()
    val pending = show()
    assertFalse(pending.isCompleted)
    assertEquals(1, overlays().size)
  }

  @Test fun aBelowTrayStaysAboveTheKeyboard() {
    anchor.translationY = 560f
    val keyboard = 300
    val insets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
      .build()
    Mockito.mockStatic(ViewCompat::class.java, Mockito.CALLS_REAL_METHODS).use { compat ->
      compat.`when`<WindowInsetsCompat> { ViewCompat.getRootWindowInsets(root) }.thenReturn(insets)
      drag(params.copy(preferredPlacement = ReactionPopupPlacement.BELOW))
      val tray = overlays().single().contentView
      val origin = IntArray(2)
      tray.getLocationInWindow(origin)
      assertTrue(origin[1] + tray.height <= root.height - keyboard)
    }
  }

  @Test fun unchangedInsetsAreNotQueriedAgainEachFrame() {
    drag()
    val positioner = checkNotNull(overlays().single().positioner)
    Mockito.mockStatic(ViewCompat::class.java, Mockito.CALLS_REAL_METHODS).use { compat ->
      repeat(3) { positioner.onPreDraw() }
      compat.verify({ ViewCompat.getRootWindowInsets(root) }, Mockito.never())
    }
  }

  @Test fun removingTheAnchorClosesTheTrayButReparentingDoesNot() {
    val parent = anchor.parent as ViewGroup
    val pending = show()
    parent.removeView(anchor)
    parent.addView(anchor, 120, 80)
    idle()
    assertFalse(pending.isCompleted)
    parent.removeView(anchor)
    idle()
    assertEquals(mapOf("type" to "dismiss"), runBlocking { pending.await() })
  }

  private companion object {
    const val SECOND_DOWN = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
    const val SECOND_UP = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
  }
}
