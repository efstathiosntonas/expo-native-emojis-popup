package expo.modules.nativeemojispopup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.ancestors
import com.facebook.react.uimanager.RootView
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import expo.modules.kotlin.views.ExpoView
import java.lang.ref.WeakReference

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

    fun updateDragParams(value: Map<String, Any?>?) {
      params = value?.let {
        try {
          ReactionPopupShowParams.fromMap(it)
        } catch (_: EmojisPopupException) {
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

  private class Press(down: MotionEvent, var params: ReactionPopupShowParams?) {
    val startX = down.rawX
    val startY = down.rawY
    val deadline = down.downTime + LONG_PRESS_TIMEOUT
    var latest = MotionEvent.obtainNoHistory(down)
    // Once the child has been cancelled this stream is ours, even if the tray closes.
    var ownsStream = false
    var reactRoot: RootView? = null
  }

  private var press: Press? = null
  // The token outlives the touch if an outside release converts the popup to taps.
  private var dragToken: ReactionPopupPresenter.DragToken? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private var registeredAnchorId: String? = null

  private val longPressRunnable = Runnable { press?.let { startHold(it, it.latest) } }

  private fun startHold(current: Press, event: MotionEvent) {
    val params = current.params ?: return
    current.params = null // A failed attempt must not be retried on UP.
    mainHandler.removeCallbacks(longPressRunnable)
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
    val moved = dx * dx + dy * dy > touchSlop * touchSlop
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
    refreshRegistration()
  }

  override fun onDetachedFromWindow() {
    cancelTouch()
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
    private val anchorsById = mutableMapOf<String, MutableList<WeakReference<EmojisPopupWrapper>>>()

    internal fun anchorView(anchorId: String): EmojisPopupWrapper? =
      synchronized(anchorsById) {
        val views = anchorsById[anchorId] ?: return null
        views.removeAll { it.get() == null }
        if (views.isEmpty()) anchorsById.remove(anchorId)
        views.lastOrNull()?.get()
      }
  }
}
