package expo.modules.nativeemojispopup

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.core.view.ancestors
import com.facebook.react.uimanager.RootView
import com.facebook.react.uimanager.events.NativeGestureUtil
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import expo.modules.kotlin.views.ExpoView
import java.lang.ref.WeakReference

class EmojisPopupWrapper(
  context: Context,
  appContext: AppContext,
) : ExpoView(context, appContext) {
  private val moduleAppContext = appContext

  init {
    clipChildren = false
    clipToPadding = false
  }

  var anchorId: String = ""
    set(value) {
      if (field == value) return
      cancelTouch()
      ReactionPopupPresenter.anchorRemoved(this)
      field = value
      refreshRegistration()
    }

  var gestureMode: String = "none"
    set(value) {
      field = value
      if (value != DRAG_MODE) invalidateDrag()
    }

  fun updateDragParams(value: Map<String, Any?>?) {
    val parsed = value?.let {
      try {
        ReactionPopupShowParams.fromMap(it)
      } catch (_: EmojisPopupException) {
        null
      }
    }
    if (parsed == null && parsedDragParams != null) invalidateDrag()
    parsedDragParams = parsed
  }

  private val onDragSelect by EventDispatcher()
  private val onDragPlus by EventDispatcher()
  private val onDragDismiss by EventDispatcher()
  private val onTap by EventDispatcher()

  private class Press(down: MotionEvent, val params: ReactionPopupShowParams?) {
    val startX = down.rawX
    val startY = down.rawY
    var latest = MotionEvent.obtainNoHistory(down)
    var dragging = false
    var notifiedReact = false
  }

  private var parsedDragParams: ReactionPopupShowParams? = null
  private var press: Press? = null
  // The token outlives the touch if an outside release converts the popup to taps.
  private var dragToken: ReactionPopupPresenter.DragToken? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private var registeredAnchorId: String? = null

  private val longPressRunnable = Runnable {
    val current = press ?: return@Runnable
    val params = current.params ?: return@Runnable
    val token = ReactionPopupPresenter.showForDrag(
      moduleAppContext.currentActivity, params, this, ::onDragComplete,
    ) ?: return@Runnable

    dragToken = token
    current.dragging = true
    // Keep the pointer and downTime so React can retire this touch's coalescing key.
    val cancel = MotionEvent.obtain(current.latest)
    cancel.action = MotionEvent.ACTION_CANCEL
    try {
      if (ancestors.any { it is RootView }) {
        NativeGestureUtil.notifyNativeGestureStarted(this, cancel)
        current.notifiedReact = true
      }
      // Route cancellation through ViewGroup so it also clears the child touch target.
      super.dispatchTouchEvent(cancel)
    } finally {
      cancel.recycle()
    }
    if (press === current) parent?.requestDisallowInterceptTouchEvent(true)
  }

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
      cancelTouch()
      if (gestureMode == DRAG_MODE) press = Press(event, parsedDragParams)
    }

    val current = press ?: return super.dispatchTouchEvent(event)
    if (current.dragging) {
      val token = dragToken ?: return true
      when (event.actionMasked) {
        MotionEvent.ACTION_MOVE ->
          ReactionPopupPresenter.updateDragPosition(token, event.rawX, event.rawY)
        MotionEvent.ACTION_UP -> {
          finishTouch(event)
          ReactionPopupPresenter.updateDragPosition(token, event.rawX, event.rawY)
          ReactionPopupPresenter.endDrag(token)
        }
        MotionEvent.ACTION_POINTER_DOWN -> cancelTouch()
        MotionEvent.ACTION_CANCEL -> cancelTouch(event)
      }
      return true
    }

    val handled = super.dispatchTouchEvent(event)
    if (press !== current) return handled
    val dx = event.rawX - current.startX
    val dy = event.rawY - current.startY
    val moved = dx * dx + dy * dy > touchSlop * touchSlop
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        if (!handled) finishTouch()
        else if (current.params != null) mainHandler.postDelayed(longPressRunnable, LONG_PRESS_TIMEOUT)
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
        if (!moved && event.eventTime - event.downTime < LONG_PRESS_TIMEOUT) onTap(emptyMap())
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
    if (current.dragging) {
      parent?.requestDisallowInterceptTouchEvent(false)
      if (current.notifiedReact) {
        current.latest.action = MotionEvent.ACTION_CANCEL
        NativeGestureUtil.notifyNativeGestureEnded(this, terminal ?: current.latest)
      }
    }
    current.latest.recycle()
  }

  private fun cancelTouch(terminal: MotionEvent? = null) {
    val token = if (press?.dragging == true) dragToken else null
    finishTouch(terminal)
    token?.let(ReactionPopupPresenter::cancelDrag)
  }

  private fun invalidateDrag() {
    finishTouch()
    dragToken?.let(ReactionPopupPresenter::cancelDrag)
  }

  private fun onDragComplete(action: ReactionAction?) {
    if (press?.dragging == true) finishTouch()
    dragToken = null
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
    ReactionPopupPresenter.anchorDetached(this)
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
