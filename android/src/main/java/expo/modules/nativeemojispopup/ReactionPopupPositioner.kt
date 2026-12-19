package expo.modules.nativeemojispopup

import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

private const val MIN_VISIBLE_ALPHA = 0.01f

/** The area the tray and its labels must stay inside: bars, cutout and keyboard. */
internal fun WindowInsetsCompat.popupSafeArea(): Insets =
  getInsets(
    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
      WindowInsetsCompat.Type.ime(),
  )

private fun View.isTransparent(): Boolean =
  generateSequence(this) { it.parent as? View }.any { it.alpha < MIN_VISIBLE_ALPHA }

// A zero-size React wrapper is measured by the union of its visible children, as on iOS.
private fun View.visibleFrame(frame: Rect, opening: Boolean): Boolean {
  if (visibility != View.VISIBLE || (opening && alpha < MIN_VISIBLE_ALPHA)) return false
  if (width > 0 && height > 0) return getGlobalVisibleRect(frame) && !frame.isEmpty
  if (this !is ViewGroup) return false
  val union = Rect()
  val child = Rect()
  for (index in 0 until childCount) {
    if (getChildAt(index).visibleFrame(child, opening)) union.union(child)
  }
  frame.set(union)
  return !frame.isEmpty
}

/** Alpha is checked only when opening, so an open tray survives its row fading out. */
internal fun EmojisPopupWrapper.canPresent(frame: Rect = Rect(), opening: Boolean = true): Boolean =
  isAttachedToWindow && isShown && !(opening && isTransparent()) && visibleFrame(frame, opening)

internal fun EmojisPopupWrapper.requireVisibleFrame(
  host: ViewGroup,
  expectedId: String,
  frame: Rect = Rect(),
  opening: Boolean = false,
): Rect {
  if (rootView !== host || anchorId != expectedId || !canPresent(frame, opening)) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.ANCHOR_NOT_MEASURABLE,
      "Emojis popup anchor could not be measured.",
    )
  }
  return frame
}

/** Coordinates are relative to the anchor's window, including when hosted in a dialog. */
internal class ReactionPopupPositioner(
  private val host: ViewGroup,
  private val anchor: EmojisPopupWrapper,
  private val params: ReactionPopupShowParams,
  private val overlay: ReactionPopupOverlayView,
  private val frame: Rect,
) : ViewTreeObserver.OnPreDrawListener {
  private val bounds = Rect()
  private val lastFrame = Rect()
  private val lastBounds = Rect()
  private var lastSafeTop = 0
  private var rootInsets: WindowInsets? = null
  private var safeArea = Insets.NONE

  init {
    update()
  }

  // Pre-draw also observes scrolling and translations without requiring a layout change.
  override fun onPreDraw(): Boolean {
    try {
      anchor.requireVisibleFrame(host, params.anchorId, frame)
      update()
    } catch (_: EmojisPopupException) {
      overlay.dispose()
    }
    // Cancelling the host's draw on every change would freeze a moving anchor.
    return true
  }

  // The window reuses its insets object until they change, so compare by identity.
  private fun currentSafeArea(): Insets {
    val raw = host.rootWindowInsets
    if (raw == null || raw !== rootInsets) {
      rootInsets = raw
      safeArea = ViewCompat.getRootWindowInsets(host)?.popupSafeArea() ?: Insets.NONE
    }
    return safeArea
  }

  private fun update() {
    val insets = currentSafeArea()
    val safeTop = insets.top
    val safeTopChanged = safeTop != lastSafeTop
    lastSafeTop = safeTop
    bounds.set(
      maxOf(host.paddingLeft, insets.left),
      maxOf(host.paddingTop, safeTop),
      host.width - maxOf(host.paddingRight, insets.right),
      host.height - maxOf(host.paddingBottom, insets.bottom),
    )
    val padding = host.dp(params.edgePadding)
    if (padding < 0 || padding > minOf(bounds.width(), bounds.height()) / 2) invalidSize()
    bounds.inset(padding, padding)
    // A MATCH_PARENT child of the decor starts inside the decor's padding.
    bounds.offset(-host.paddingLeft, -host.paddingTop)
    frame.offset(-host.paddingLeft, -host.paddingTop)
    if (frame == lastFrame && bounds == lastBounds && !safeTopChanged) return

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
      val dx = left - content.left
      val dy = top - content.top
      if (dx != 0 || dy != 0) {
        content.offsetLeftAndRight(dx)
        content.offsetTopAndBottom(dy)
        content.refreshHover(recheckPosition = true)
      } else if (safeTopChanged) {
        content.refreshHover(recheckPosition = false)
      }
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
