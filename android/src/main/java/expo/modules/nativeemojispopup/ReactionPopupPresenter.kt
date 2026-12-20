package expo.modules.nativeemojispopup

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

object ReactionPopupPresenter {
  internal class DragToken

  private class Presentation(
    val host: ViewGroup,
    val anchor: EmojisPopupWrapper,
    val params: ReactionPopupShowParams,
    val overlay: ReactionPopupOverlayView,
    val token: DragToken?,
  ) {
    var dragging = token != null
    var closing = false
    var action: ReactionAction? = null
    var onDragComplete: ((ReactionAction?) -> Unit)? = null

    fun finishDrag() {
      val callback = onDragComplete
      onDragComplete = null
      callback?.invoke(action)
    }
  }

  private val mainHandler = Handler(Looper.getMainLooper())
  // Weak, so this process-wide lookup can't keep an abandoned window alive.
  private var activeReference: WeakReference<Presentation>? = null
  private var active: Presentation?
    get() = activeReference?.get()
    set(value) {
      activeReference = value?.let { WeakReference(it) }
    }

  suspend fun show(
    activityProvider: () -> Activity?,
    params: ReactionPopupShowParams,
    onPresented: () -> Unit = {},
  ): Map<String, Any?> = withContext(Dispatchers.Main.immediate) {
    val presentation = prepare(activityProvider(), params)
    suspendCancellableCoroutine { continuation ->
      present(presentation, continuation, onPresented)
    }
  }

  suspend fun dismiss() {
    withContext(Dispatchers.Main.immediate) {
      active?.let { close(it) }
    }
  }

  internal fun showForDrag(
    activity: Activity?,
    params: ReactionPopupShowParams,
    source: EmojisPopupWrapper,
    onComplete: (ReactionAction?) -> Unit,
  ): DragToken? {
    val presentation = try {
      prepare(activity, params, source)
    } catch (_: Exception) {
      return null
    }
    present(presentation)
    if (active !== presentation || presentation.closing) return null
    presentation.onDragComplete = onComplete
    return presentation.token
  }

  internal fun updateDragPosition(token: DragToken, rawX: Float, rawY: Float): ReactionAction? =
    dragging(token)?.overlay?.contentView?.updateHover(rawX, rawY)

  internal fun endDrag(token: DragToken) {
    val presentation = dragging(token) ?: return
    val content = presentation.overlay.contentView
    val action = content.hoveredAction
    if (action != null || presentation.params.dismissOnDragOut) {
      close(presentation, action)
    } else {
      content.clearHover()
      enableTaps(presentation)
    }
  }

  internal fun cancelDrag(token: DragToken) {
    active?.takeIf { it.token === token }?.let { close(it) }
  }

  private fun dragging(token: DragToken): Presentation? =
    active?.takeIf { it.token === token && it.dragging && !it.closing }

  internal fun anchorRemoved(anchor: EmojisPopupWrapper) {
    active?.takeIf { it.anchor === anchor }?.overlay?.dispose()
  }

  private fun prepare(
    activity: Activity?,
    params: ReactionPopupShowParams,
    source: EmojisPopupWrapper? = null,
  ): Presentation {
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
      throw EmojisPopupException(
        EmojisPopupErrorCode.PRESENTATION_FAILED,
        "Emojis popup requires an active activity.",
      )
    }
    // A drag belongs to its actual row even if multiple mounted rows share an ID.
    val anchor = source ?: EmojisPopupWrapper.anchorView(params.anchorId)
    if (anchor == null || anchor.anchorId != params.anchorId) {
      throw EmojisPopupException(
        EmojisPopupErrorCode.ANCHOR_NOT_FOUND,
        "No emojis popup anchor is registered for ${params.anchorId}.",
      )
    }
    val host = anchor.rootView as? ViewGroup
      ?: throw EmojisPopupException(
        EmojisPopupErrorCode.PRESENTATION_FAILED,
        "Emojis popup could not resolve the anchor's window.",
      )

    val frame = anchor.requireVisibleFrame(host, params.anchorId, opening = true)
    val content = ReactionPopupLayout(host.context, params)
    val overlay = ReactionPopupOverlayView(host.context, params, content)
    overlay.positioner = ReactionPopupPositioner(host, anchor, params, overlay, frame)
    overlay.accessibilityAnchor = anchor
    return Presentation(host, anchor, params, overlay, if (source != null) DragToken() else null)
  }

  private fun present(
    presentation: Presentation,
    continuation: CancellableContinuation<Map<String, Any?>>? = null,
    onPresented: () -> Unit = {},
  ) {
    val overlay = presentation.overlay
    var failure: Throwable? = null
    // Installed before attachment; the overlay drains it on every exit path.
    overlay.onDisposed = {
      if (active === presentation) active = null
      presentation.finishDrag()
      if (continuation?.isActive == true) {
        val error = failure
        continuation.resumeWith(
          if (error == null) Result.success(resultFor(presentation.action)) else Result.failure(error),
        )
      }
    }
    continuation?.invokeOnCancellation {
      mainHandler.post { overlay.dispose() }
    }
    if (continuation?.isActive == false) return

    val previous = active
    active = presentation
    previous?.overlay?.dispose()
    if (active !== presentation) return

    overlay.onSystemDismiss = { close(presentation) }
    if (!presentation.dragging) enableTaps(presentation)
    try {
      presentation.host.addView(overlay)
      if (active !== presentation || continuation?.isActive == false) return overlay.dispose()
      haptic(overlay.contentView, presentation.params.haptics.onOpen, HapticFeedbackConstants.LONG_PRESS)
      overlay.animateIn()
      onPresented()
    } catch (error: Exception) {
      failure = error
      overlay.dispose()
    }
  }

  private fun enableTaps(presentation: Presentation) {
    presentation.dragging = false
    presentation.overlay.contentView.onActivate = { action -> close(presentation, action) }
    presentation.overlay.enableTaps { close(presentation) }
  }

  private fun close(presentation: Presentation, action: ReactionAction? = null) {
    if (active !== presentation || presentation.closing) return
    presentation.closing = true
    presentation.action = action
    val content = presentation.overlay.contentView
    content.clearHover()
    val haptics = presentation.params.haptics
    when (action) {
      is ReactionAction.Select -> haptic(content, haptics.onSelect, selectHaptic)
      ReactionAction.Plus -> haptic(content, haptics.onPlus, HapticFeedbackConstants.KEYBOARD_TAP)
      null -> Unit
    }
    presentation.overlay.passesTouchesThrough = true
    presentation.overlay.animateOut()
    // Drag events belong to the current row. Do not delay them until after reuse.
    presentation.finishDrag()
  }

  private fun resultFor(action: ReactionAction?): Map<String, Any?> =
    when (action) {
      is ReactionAction.Select -> mapOf("type" to "select", "id" to action.id)
      ReactionAction.Plus -> mapOf("type" to "plus")
      null -> mapOf("type" to "dismiss")
    }

  private fun haptic(view: View, enabled: Boolean, constant: Int) {
    if (enabled) view.performHapticFeedback(constant)
  }

  private val selectHaptic =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      HapticFeedbackConstants.CONFIRM
    } else {
      HapticFeedbackConstants.KEYBOARD_TAP
    }
}
