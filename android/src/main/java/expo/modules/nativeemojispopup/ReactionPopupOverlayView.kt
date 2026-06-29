package expo.modules.nativeemojispopup

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

class ReactionPopupOverlayView(
  context: Context,
  private val params: ReactionPopupShowParams,
  val contentView: ReactionPopupLayout,
) : FrameLayout(context) {
  var onBackdropTap: (() -> Unit)? = null
  var onSystemDismiss: (() -> Unit)? = null
  var onDisposed: (() -> Unit)? = null
  private var animationGeneration = 0
  private var detaching = false

  private val backdropView =
    View(context).apply {
      setBackgroundColor(
        Color.argb(
          (params.style.backdropOpacity * 255).toInt().coerceIn(0, 255),
          Color.red(params.style.backdropColor),
          Color.green(params.style.backdropColor),
          Color.blue(params.style.backdropColor),
        ),
      )
      setOnClickListener { onBackdropTap?.invoke() }
      // setOnClickListener marks the view clickable, so disable it after
      // attaching the listener. It is enabled only after animateIn() finishes.
      isEnabled = false
      isClickable = false
      contentDescription = null
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
      layoutParams =
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

  init {
    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    clipChildren = false
    clipToPadding = false
    isFocusable = true
    isFocusableInTouchMode = true
    addView(backdropView)
    addView(contentView)
  }

  fun enableBackdropDismiss(handler: () -> Unit) {
    onBackdropTap = handler
    setBackdropDismissEnabled(true)
  }

  fun setTrayPosition(left: Int, top: Int) {
    contentView.layoutParams =
      LayoutParams(contentView.preferredWidth(), contentView.preferredHeight()).apply {
        this.leftMargin = left
        this.topMargin = top
      }
  }

  fun animateIn() {
    val generation = ++animationGeneration
    setBackdropDismissEnabled(false)
    contentView.isEnabled = false
    alpha = 0f
    animateOverlayAlpha(
      targetAlpha = 1f,
      durationMs = params.animation.openDurationMs,
      generation = generation,
    ) {
      if (generation == animationGeneration) {
        contentView.isEnabled = true
        if (params.dismissOnBackdropPress) {
          setBackdropDismissEnabled(true)
        }
      }
    }
    contentView.animateIn()
  }

  fun animateOut(onEnd: () -> Unit) {
    val generation = ++animationGeneration
    setBackdropDismissEnabled(false)
    contentView.isEnabled = false
    animateOverlayAlpha(
      targetAlpha = 0f,
      durationMs = CLOSE_DURATION_MS,
      generation = generation,
      onEnd = onEnd,
    )
    contentView.animateOut {}
  }

  fun dispose() {
    animationGeneration++
    setBackdropDismissEnabled(false)
    animate().cancel()
    contentView.cancelAnimations()
    contentView.isEnabled = false
    onBackdropTap = null
    onSystemDismiss = null
    val disposed = onDisposed
    onDisposed = null
    disposed?.invoke()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    post { requestFocus() }
  }

  override fun onDetachedFromWindow() {
    // Android dispatches detach before unlinking the child, so disposing here
    // must not re-enter removeView on the in-flight parent.
    detaching = true
    dispose()
    super.onDetachedFromWindow()
  }

  fun removeFromParent() {
    if (detaching) return
    (parent as? ViewGroup)?.removeView(this)
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (event.keyCode == KeyEvent.KEYCODE_BACK) {
      if (event.action == KeyEvent.ACTION_UP) {
        onSystemDismiss?.invoke()
      }
      return true
    }

    return super.dispatchKeyEvent(event)
  }

  private fun setBackdropDismissEnabled(enabled: Boolean) {
    backdropView.isEnabled = enabled
    backdropView.isClickable = enabled

    if (enabled) {
      backdropView.contentDescription = "Dismiss reactions"
      backdropView.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    } else {
      backdropView.contentDescription = null
      backdropView.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
  }

  private fun animateOverlayAlpha(
    targetAlpha: Float,
    durationMs: Long,
    generation: Int,
    onEnd: () -> Unit,
  ) {
    animate().cancel()

    if (durationMs <= 0L || !ValueAnimator.areAnimatorsEnabled()) {
      alpha = targetAlpha
      onEnd()
      return
    }

    var didEnd = false
    val finishOnce = {
      if (!didEnd && generation == animationGeneration) {
        didEnd = true
        alpha = targetAlpha
        onEnd()
      }
    }

    animate()
      .alpha(targetAlpha)
      .setDuration(durationMs)
      .withEndAction { finishOnce() }
      .start()

    postDelayed({ finishOnce() }, durationMs + ANIMATION_END_FALLBACK_MS)
  }

  companion object {
    private const val CLOSE_DURATION_MS = 150L
    private const val ANIMATION_END_FALLBACK_MS = 80L
  }
}
