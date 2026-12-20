package expo.modules.nativeemojispopup

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

private fun KeyEvent.isDismissKey() =
  keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE

// Another library may wrap the callback while the tray is open. Leave that chain
// intact on dismissal, but release the only reference from this delegate to the tray.
private class DialogKeyCallback(
  private val original: Window.Callback,
  private var overlay: ReactionPopupOverlayView?,
) : Window.Callback by original {
  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val target = overlay
    return if (target != null && event.isDismissKey()) target.dispatchKeyEvent(event)
    else original.dispatchKeyEvent(event)
  }

  fun detach() {
    overlay = null
  }
}

class ReactionPopupOverlayView(
  context: Context,
  private val params: ReactionPopupShowParams,
  val contentView: ReactionPopupLayout,
) : FrameLayout(context) {
  var onBackdropTap: (() -> Unit)? = null
  var onSystemDismiss: (() -> Unit)? = null
  var onDisposed: (() -> Unit)? = null
  internal var positioner: ReactionPopupPositioner? = null
  private var removeBackHandler: (() -> Unit)? = null
  private var animationFallback: Runnable? = null
  private var entered = false
  private var disposed = false

  private val backdropView =
    View(context).apply {
      setBackgroundColor(
        ColorUtils.setAlphaComponent(
          params.style.backdropColor,
          (params.style.backdropOpacity * 255).roundToInt().coerceIn(0, 255),
        ),
      )
      setOnClickListener { if (isEnabled) onBackdropTap?.invoke() }
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

  init {
    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    clipChildren = false
    clipToPadding = false
    isFocusable = true
    isFocusableInTouchMode = true
    addView(backdropView)
    addView(contentView)
    updateInteraction()
  }

  // Children retain first refusal for button taps and horizontal scrolling.
  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean = true

  fun enableTaps(onDismiss: () -> Unit) {
    onBackdropTap = onDismiss
    updateInteraction()
  }

  private fun updateInteraction() {
    val interactive = entered && !disposed && onBackdropTap != null
    contentView.isEnabled = interactive
    contentView.importantForAccessibility =
      if (interactive) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

    val dismissible = interactive && params.dismissOnBackdropPress
    backdropView.isEnabled = dismissible
    backdropView.isClickable = dismissible
    backdropView.contentDescription = if (dismissible) "Dismiss reactions" else null
    backdropView.importantForAccessibility =
      if (dismissible) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO
  }

  // The tray fades itself, so only its sibling backdrop fades here.
  fun animateIn() {
    backdropView.alpha = 0f
    contentView.animateIn()
    animateBackdropAlpha(1f, params.animation.openDurationMs) {
      entered = true
      updateInteraction()
    }
  }

  fun animateOut() {
    entered = false
    updateInteraction()
    stopPositioning()
    contentView.animateOut()
    animateBackdropAlpha(0f, CLOSE_DURATION_MS) { dispose() }
  }

  private fun stopPositioning() {
    positioner?.let { viewTreeObserver.removeOnPreDrawListener(it) }
    positioner = null
  }

  fun dispose() = dispose(detaching = false)

  private fun dispose(detaching: Boolean) {
    if (disposed) return
    disposed = true
    stopPositioning()
    removeBackHandler?.invoke()
    removeBackHandler = null
    cancelBackdropAnimation()
    contentView.cancelAnimations()
    contentView.onActivate = null
    onBackdropTap = null
    onSystemDismiss = null
    updateInteraction()
    val finish = onDisposed
    onDisposed = null
    val host = parent as? ViewGroup
    if (detaching) {
      // The parent may still be removing this child. A detached window may also
      // retain its whole hierarchy, so unlink only if it remains after teardown.
      Handler(Looper.getMainLooper()).post {
        if (parent === host) host?.removeView(this)
      }
    } else {
      host?.removeView(this)
    }
    finish?.invoke()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    if (disposed) return
    positioner?.let { viewTreeObserver.addOnPreDrawListener(it) }
    removeBackHandler = installBackHandler()
    requestFocus()
  }

  override fun onDetachedFromWindow() {
    dispose(detaching = true)
    super.onDetachedFromWindow()
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (!event.isDismissKey()) return super.dispatchKeyEvent(event)
    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onSystemDismiss?.invoke()
    return true
  }

  private fun installBackHandler(): () -> Unit {
    val owner = findViewTreeOnBackPressedDispatcherOwner()
    if (owner != null) {
      val back = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          onSystemDismiss?.invoke()
        }
      }
      owner.onBackPressedDispatcher.addCallback(back)

      // RN Modal consumes Back and Escape in Dialog.onKey before child dispatch.
      val window = (owner as? ComponentDialog)?.window
      val original = window?.callback
      val delegate = original?.let { DialogKeyCallback(it, this) }
      if (delegate != null) window.callback = delegate
      return {
        delegate?.detach()
        back.isEnabled = false
        back.remove()
        if (window != null && window.callback === delegate) window.callback = original
      }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val dispatcher = findOnBackInvokedDispatcher()
      if (dispatcher != null) {
        val back = OnBackInvokedCallback { onSystemDismiss?.invoke() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)
        return { dispatcher.unregisterOnBackInvokedCallback(back) }
      }
    }
    return {}
  }

  private fun cancelBackdropAnimation() {
    animationFallback?.let { removeCallbacks(it) }
    animationFallback = null
    backdropView.animate().cancel()
  }

  private fun animateBackdropAlpha(targetAlpha: Float, durationMs: Long, onEnd: () -> Unit) {
    cancelBackdropAnimation()
    if (durationMs <= 0L || !popupAnimationsEnabled()) {
      backdropView.alpha = targetAlpha
      onEnd()
      return
    }

    val fallback = object : Runnable {
      override fun run() = finish(forced = true)

      fun finish(forced: Boolean) {
        if (animationFallback !== this) return
        animationFallback = null
        removeCallbacks(this)
        if (forced) backdropView.animate().cancel()
        backdropView.alpha = targetAlpha
        onEnd()
      }
    }
    val durationScale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ValueAnimator.getDurationScale()
    } else {
      Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    animationFallback = fallback
    postDelayed(fallback, (durationMs * durationScale).toLong() + ANIMATION_END_FALLBACK_MS)
    backdropView.animate().alpha(targetAlpha).setDuration(durationMs).withEndAction { fallback.finish(false) }.start()
  }

  companion object {
    private const val CLOSE_DURATION_MS = 150L
    private const val ANIMATION_END_FALLBACK_MS = 80L
  }
}
