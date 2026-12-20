package expo.modules.nativeemojispopup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.app.Activity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.core.view.ancestors
import com.facebook.react.uimanager.RootView
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import expo.modules.kotlin.views.ExpoView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

// Counts pointers on the whole window, like iOS checking every touch on the root.
internal class WindowPointers(private val original: Window.Callback) : Window.Callback by original {
  var count = 0
    private set
  var downTime = -1L
    private set

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    downTime = event.downTime
    count = when (event.actionMasked) {
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 0
      MotionEvent.ACTION_POINTER_UP -> event.pointerCount - 1
      else -> event.pointerCount
    }
    return original.dispatchTouchEvent(event)
  }

  fun reset() {
    count = 0
    downTime = -1L
  }
}

class EmojisPopupWrapper(
  context: Context,
  appContext: AppContext,
) : ExpoView(context, appContext) {
  init {
    clipChildren = false
    clipToPadding = false
  }

  var anchorId: String = ""
    set(value) {
      if (field == value) return
      field = value
      retirePendingPress()
      refreshRegistration()
      ReactionPopupPresenter.anchorRemoved(this)
    }

  internal class GestureProps {
    var mode: String = "none"
    var params: ReactionPopupShowParams? = null
      private set
    var error: EmojisPopupException? = null
    private var source: Map<String, Any?>? = null

    fun updateDragParams(value: Map<String, Any?>?) {
      if (value != null && value == source) return
      source = value
      error = null
      params = value?.let {
        try {
          ReactionPopupShowParams.fromMap(it)
        } catch (failure: EmojisPopupException) {
          error = failure
          null
        }
      }
    }
  }

  internal val gestureProps = GestureProps()

  val gestureMode: String
    get() = gestureProps.mode

  // Revoke options only after the batch so a dismissal can't reach a recycled row.
  internal fun onViewDidUpdateProps() {
    gestureProps.error?.let {
      gestureProps.error = null
      onDragParamsError(mapOf("code" to it.code, "message" to (it.message ?: it.code)))
    }
    val optionsRemoved = gestureProps.params == null && (press?.params != null || dragToken != null)
    if (gestureMode != DRAG_MODE || optionsRemoved) {
      retirePendingPress()
      dragToken?.let(ReactionPopupPresenter::cancelDrag)
    }
  }

  private val onDragSelect by EventDispatcher()
  private val onDragPlus by EventDispatcher()
  private val onDragDismiss by EventDispatcher()
  private val onTap by EventDispatcher()
  private val onDragParamsError by EventDispatcher()

  private class Press(down: MotionEvent, var params: ReactionPopupShowParams?) {
    val startX = down.rawX
    val startY = down.rawY
    val downTime = down.downTime
    val deadline = down.eventTime + LONG_PRESS_TIMEOUT
    var latest = MotionEvent.obtainNoHistory(down)
    // Once the child has been cancelled this stream is ours, even if the tray closes.
    var ownsStream = false
    var reactRoot: RootView? = null
  }

  private var press: Press? = null
  // The token outlives the touch if an outside release converts the popup to taps.
  private var dragToken: ReactionPopupPresenter.DragToken? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private val holdSlop = dp(HOLD_SLOP_DP)
  private var pointers: WindowPointers? = null
  private var registeredAnchorId: String? = null

  private val longPressRunnable = Runnable { press?.let { startHold(it, it.latest) } }

  private fun startHold(current: Press, event: MotionEvent) {
    val params = current.params ?: return
    current.params = null // A failed attempt must not be retried on UP.
    mainHandler.removeCallbacks(longPressRunnable)
    if (anotherPointerIsDown(current)) return
    dragToken = ReactionPopupPresenter.showForDrag(
      appContext.currentActivity, params, this,
    ) { action -> onDragComplete(params.anchorId, action) } ?: return

    current.ownsStream = true
    val cancel = cancellationFor(event)
    try {
      // React has already ended a gesture whose UP beat the timer.
      if (event.actionMasked != MotionEvent.ACTION_UP) cancelReactTouch(current, cancel)
      cancelChildTouch(cancel)
    } finally {
      cancel.recycle()
    }
    parent?.requestDisallowInterceptTouchEvent(true)
  }

  // A tracker that missed this gesture is out of the callback chain, so it is ignored.
  private fun anotherPointerIsDown(current: Press): Boolean {
    val window = pointers ?: return false
    return window.downTime == current.downTime && window.count > 1
  }

  private fun hostWindow(): Window? {
    val owner = findViewTreeOnBackPressedDispatcherOwner()
    return listOfNotNull(
      (owner as? ComponentDialog)?.window,
      (owner as? Activity)?.window,
      appContext.currentActivity?.window,
    ).firstOrNull { it.peekDecorView() === rootView }
  }

  private fun cancelReactTouch(current: Press, cancel: MotionEvent) {
    val root = ancestors.filterIsInstance<View>().firstOrNull { it is RootView } ?: return
    val location = IntArray(2)
    root.getLocationOnScreen(location)
    val rootCancel = MotionEvent.obtain(cancel)
    try {
      rootCancel.setLocation(cancel.rawX - location[0], cancel.rawY - location[1])
      current.reactRoot = root as RootView
      root.onChildStartedNativeGesture(this, rootCancel)
    } finally {
      rootCancel.recycle()
    }
  }

  private fun cancelChildTouch(cancel: MotionEvent) {
    // ViewGroup skips its coordinate transform for CANCEL, so map into the single child.
    if (childCount == 1) {
      val child = getChildAt(0)
      cancel.offsetLocation((scrollX - child.left).toFloat(), (scrollY - child.top).toFloat())
      if (!child.matrix.isIdentity) {
        val inverse = Matrix()
        if (child.matrix.invert(inverse)) cancel.transform(inverse)
      }
    }
    super.dispatchTouchEvent(cancel)
  }

  // Build at the raw point, then localise, keeping both coordinate spaces and the pointer ID.
  private fun cancellationFor(event: MotionEvent): MotionEvent {
    val pointer = MotionEvent.PointerProperties().also { event.getPointerProperties(0, it) }
    val coords = MotionEvent.PointerCoords().also {
      event.getPointerCoords(0, it)
      it.x = event.rawX
      it.y = event.rawY
    }
    return MotionEvent.obtain(
      event.downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 1,
      arrayOf(pointer), arrayOf(coords), event.metaState, event.buttonState,
      event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags, event.source, event.flags,
    ).apply { setLocation(event.x, event.y) }
  }

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
      cancelTouch()
      if (gestureMode == DRAG_MODE) press = Press(event, gestureProps.params)
    }

    val current = press ?: return super.dispatchTouchEvent(event)
    val dx = event.rawX - current.startX
    val dy = event.rawY - current.startY
    val moved = dx * dx + dy * dy > holdSlop * holdSlop
    if (current.params != null && !moved && event.eventTime >= current.deadline &&
      (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_MOVE)
    ) {
      startHold(current, event)
    }
    if (current.ownsStream) {
      val token = dragToken
      when (event.actionMasked) {
        MotionEvent.ACTION_MOVE -> if (token != null) {
          ReactionPopupPresenter.updateDragPosition(token, event.rawX, event.rawY)
        }
        MotionEvent.ACTION_UP -> {
          finishTouch(event)
          if (token != null) {
            ReactionPopupPresenter.updateDragPosition(token, event.rawX, event.rawY)
            ReactionPopupPresenter.endDrag(token)
          }
        }
        MotionEvent.ACTION_POINTER_DOWN -> token?.let(ReactionPopupPresenter::cancelDrag)
        MotionEvent.ACTION_CANCEL -> cancelTouch(event)
      }
      return true
    }

    val handled = super.dispatchTouchEvent(event)
    if (press !== current) return handled
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        if (!handled) finishTouch()
        else if (current.params != null) {
          // Retire ancestors' pending holds; their child touch target stays intact.
          ancestors.filterIsInstance<EmojisPopupWrapper>().forEach { it.retirePendingPress() }
          mainHandler.postAtTime(longPressRunnable, current.deadline)
        }
      }
      MotionEvent.ACTION_MOVE -> {
        if (moved) {
          finishTouch()
        } else {
          current.latest.recycle()
          current.latest = MotionEvent.obtainNoHistory(event)
        }
      }
      MotionEvent.ACTION_UP -> {
        finishTouch()
        if (!moved && event.eventTime < current.deadline) onTap(emptyMap())
      }
      MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> finishTouch()
    }
    return handled
  }

  // Claim a declined DOWN so even a non-clickable child gets a matching UP or CANCEL.
  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean =
    press != null || super.onTouchEvent(event)

  private fun finishTouch(terminal: MotionEvent? = null) {
    val current = press ?: return
    press = null
    mainHandler.removeCallbacks(longPressRunnable)
    try {
      if (current.ownsStream) parent?.requestDisallowInterceptTouchEvent(false)
      current.reactRoot?.let { root ->
        current.latest.action = MotionEvent.ACTION_CANCEL
        root.onChildEndedNativeGesture(this, terminal ?: current.latest)
      }
    } finally {
      current.latest.recycle()
    }
  }

  private fun cancelTouch(terminal: MotionEvent? = null) {
    val token = if (press?.ownsStream == true) dragToken else null
    finishTouch(terminal)
    token?.let(ReactionPopupPresenter::cancelDrag)
  }

  private fun retirePendingPress() {
    if (press?.ownsStream == false) finishTouch()
  }

  private fun onDragComplete(owner: String, action: ReactionAction?) {
    dragToken = null
    if (owner != anchorId) return
    when (action) {
      is ReactionAction.Select -> onDragSelect(mapOf("id" to action.id))
      ReactionAction.Plus -> onDragPlus(emptyMap())
      null -> onDragDismiss(emptyMap())
    }
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    pointers = hostWindow()?.let(::windowPointers)
    refreshRegistration()
  }

  override fun onDetachedFromWindow() {
    cancelTouch()
    pointers?.reset()
    pointers = null
    unregisterCurrentAnchor()
    super.onDetachedFromWindow()
  }

  private fun refreshRegistration() {
    val nextId = anchorId.takeIf { it.isNotBlank() && isAttachedToWindow }
    if (registeredAnchorId == nextId) return
    unregisterCurrentAnchor()
    if (nextId != null) {
      registeredAnchorId = nextId
      synchronized(anchorsById) {
        val views = anchorsById.getOrPut(nextId) { mutableListOf() }
        views.removeAll { it.get() == null || it.get() === this }
        views.add(WeakReference(this))
      }
    }
  }

  private fun unregisterCurrentAnchor() {
    val id = registeredAnchorId ?: return
    registeredAnchorId = null
    synchronized(anchorsById) {
      val views = anchorsById[id] ?: return
      views.removeAll { it.get() == null || it.get() === this }
      if (views.isEmpty()) anchorsById.remove(id)
    }
  }

  companion object {
    private const val DRAG_MODE = "longPressDrag"
    private const val LONG_PRESS_TIMEOUT = 350L
    private const val HOLD_SLOP_DP = 20f
    private val anchorsById = mutableMapOf<String, MutableList<WeakReference<EmojisPopupWrapper>>>()
    // Weak values: the callback chain owns the tracker, and the tracker reaches the window.
    private val trackers = WeakHashMap<Window, WeakReference<WindowPointers>>()

    private fun windowPointers(window: Window): WindowPointers? = synchronized(trackers) {
      trackers[window]?.get()?.let { return it }
      val original = window.callback ?: return null
      WindowPointers(original).also {
        window.callback = it
        trackers[window] = WeakReference(it)
      }
    }

    internal fun anchorView(anchorId: String): EmojisPopupWrapper? =
      synchronized(anchorsById) {
        val views = anchorsById[anchorId] ?: return null
        views.removeAll { it.get() == null }
        if (views.isEmpty()) anchorsById.remove(anchorId)
        views.asReversed().firstNotNullOfOrNull { ref -> ref.get()?.takeIf { it.canPresent() } }
          ?: views.lastOrNull()?.get()
      }
  }
}
