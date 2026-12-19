package expo.modules.nativeemojispopup

import android.graphics.Rect
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Coordinates are relative to the anchor's window, including when hosted in a dialog. */
internal class ReactionPopupPositioner(
  private val host: ViewGroup,
  private val anchor: EmojisPopupWrapper,
  private val params: ReactionPopupShowParams,
  private val overlay: ReactionPopupOverlayView,
) : ViewTreeObserver.OnPreDrawListener {
  private val frame = Rect()
  private val bounds = Rect()
  private val lastFrame = Rect()
  private val lastBounds = Rect()

  // Pre-draw also observes scrolling and translations without requiring a layout change.
  override fun onPreDraw(): Boolean {
    try {
      update()
    } catch (_: EmojisPopupException) {
      overlay.dispose()
    }
    // Cancelling the host's draw on every change would freeze a moving anchor.
    return true
  }

  fun update() {
    if (!anchor.isAttachedToWindow || anchor.rootView !== host || anchor.anchorId != params.anchorId ||
      !anchor.isShown || !anchor.getGlobalVisibleRect(frame) || frame.isEmpty
    ) {
      throw EmojisPopupException(
        EmojisPopupErrorCode.ANCHOR_NOT_MEASURABLE,
        "Emojis popup anchor could not be measured.",
      )
    }

    val insets = ViewCompat.getRootWindowInsets(host)?.getInsets(
      WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
    )
    bounds.set(
      maxOf(host.paddingLeft, insets?.left ?: 0),
      maxOf(host.paddingTop, insets?.top ?: 0),
      host.width - maxOf(host.paddingRight, insets?.right ?: 0),
      host.height - maxOf(host.paddingBottom, insets?.bottom ?: 0),
    )
    val padding = host.dp(params.edgePadding)
    if (padding < 0 || padding > minOf(bounds.width(), bounds.height()) / 2) invalidSize()
    bounds.inset(padding, padding)
    // A MATCH_PARENT child of the decor starts inside the decor's padding.
    bounds.offset(-host.paddingLeft, -host.paddingTop)
    frame.offset(-host.paddingLeft, -host.paddingTop)
    if (frame == lastFrame && bounds == lastBounds) return

    val content = overlay.contentView
    val size = content.preferredSize(bounds.width(), bounds.height()) ?: invalidSize()
    val left = if (params.centerOnScreen) {
      bounds.left + (bounds.width() - size.width) / 2
    } else {
      (frame.centerX() - size.width / 2).coerceIn(bounds.left, bounds.right - size.width)
    }
    val top = if (params.centerOnScreen) {
      bounds.top + (bounds.height() - size.height) / 2
    } else {
      anchoredTop(size.height)
    }

    lastFrame.set(frame)
    lastBounds.set(bounds)
    val existing = content.layoutParams as? FrameLayout.LayoutParams
    if (existing != null && existing.width == size.width && existing.height == size.height &&
      existing.gravity == TRAY_GRAVITY
    ) {
      // Move without forcing another host layout. Keep the margins for the next resize.
      existing.leftMargin = left
      existing.topMargin = top
      content.offsetLeftAndRight(left - content.left)
      content.offsetTopAndBottom(top - content.top)
    } else {
      content.layoutParams = FrameLayout.LayoutParams(size.width, size.height, TRAY_GRAVITY).apply {
        leftMargin = left
        topMargin = top
      }
    }
  }

  private fun anchoredTop(height: Int): Int {
    val gap = host.dp(8f)
    val above = frame.top - gap - bounds.top
    val below = bounds.bottom - frame.bottom - gap
    val placeAbove = when {
      params.preferredPlacement == ReactionPopupPlacement.BELOW && below >= height -> false
      above >= height -> true
      else -> above >= below
    }
    val top = if (placeAbove) frame.top - gap - height else frame.bottom + gap
    return top.coerceIn(bounds.top, bounds.bottom - height)
  }

  private fun invalidSize(): Nothing =
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "Emojis popup must fit at least one reaction inside the window's safe area.",
    )

  companion object {
    private const val TRAY_GRAVITY = Gravity.LEFT or Gravity.TOP
  }
}
