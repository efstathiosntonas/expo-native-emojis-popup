package expo.modules.nativeemojispopup

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.Size
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal fun View.px(value: Float): Float = value * resources.displayMetrics.density

internal fun View.dp(value: Float): Int = px(value).roundToInt()

internal fun View.strokePx(width: Float): Int = if (width > 0f) dp(width).coerceAtLeast(1) else 0

internal fun popupAnimationsEnabled(): Boolean =
  Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

sealed interface ReactionAction {
  data class Select(val id: String) : ReactionAction
  data object Plus : ReactionAction
}

class ReactionPopupLayout(
  context: Context,
  private val params: ReactionPopupShowParams,
) : FrameLayout(context) {
  var onActivate: ((ReactionAction) -> Unit)? = null
  val hoveredAction: ReactionAction?
    get() = hoveredTarget?.action

  private val targets = mutableListOf<ReactionButton>()
  private val entranceTargets = mutableSetOf<ReactionButton>()
  private var hoveredTarget: ReactionButton? = null
  private val previews = mutableMapOf<ReactionButton, PreviewSprings>()
  private val hoverLabelView: HoverLabelView
  private var labelVisible = false
  private val scrollView: HorizontalScrollView
  private val row: PreviewRow
  private val location = IntArray(2)

  private var trackingDrag = false
  private var lastDragRawX = 0f
  private var lastDragRawY = 0f
  private var autoScrollVelocity = 0f
  private var autoScrollActive = false
  private var autoScrollLastFrameNanos = 0L
  private var autoScrollRemainder = 0f
  private var autoScrolling = false
  private val autoScrollFrame = Choreographer.FrameCallback(::stepAutoScroll)

  init {
    clipChildren = false
    clipToPadding = false
    elevation = px(params.style.elevation)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      outlineAmbientShadowColor = params.style.shadowColor
      outlineSpotShadowColor = params.style.shadowColor
    }
    background = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(params.style.borderRadius).toFloat()
      setColor(params.style.backgroundColor)
      setStroke(strokePx(params.style.borderWidth), params.style.borderColor)
    }
    setPadding(
      dp(params.style.paddingHorizontal),
      dp(params.style.paddingVertical),
      dp(params.style.paddingHorizontal),
      dp(params.style.paddingVertical),
    )

    scrollView = LiftClippingScrollView(context, hoverLiftOverhang()).apply {
      isHorizontalScrollBarEnabled = false
      overScrollMode = View.OVER_SCROLL_NEVER
      clipChildren = false
      clipToPadding = false
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    row = PreviewRow(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      clipChildren = false
      clipToPadding = false
      layoutParams = LayoutParams(
        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT or Gravity.TOP,
      )
    }

    scrollView.addView(row)
    addView(scrollView)

    params.items.forEachIndexed { index, item ->
      val button = makeEmojiTarget(item)
      row.addView(button)
      if (index != params.items.lastIndex || params.plusEnabled) {
        (button.layoutParams as MarginLayoutParams).marginEnd = dp(params.style.gap)
      }
    }

    if (params.plusEnabled) {
      row.addView(makePlusTarget())
    }

    hoverLabelView = HoverLabelView(context).apply {
      setTextColor(params.style.hoverLabelColor)
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, params.style.hoverLabelFontSize)
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      gravity = Gravity.CENTER
      setPadding(
        dp(params.style.hoverLabelPaddingHorizontal),
        dp(params.style.hoverLabelPaddingVertical),
        dp(params.style.hoverLabelPaddingHorizontal),
        dp(params.style.hoverLabelPaddingVertical),
      )
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(params.style.hoverLabelBorderRadius).toFloat()
        setColor(params.style.hoverLabelBackgroundColor)
      }
      alpha = 0f
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
      // The label follows a physical X coordinate even when the row runs right to left.
      layoutParams = LayoutParams(
        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT or Gravity.TOP,
      )
    }
    addView(hoverLabelView)
    scrollView.setOnScrollChangeListener { _, _, _, _, _ ->
      if (!autoScrolling) updateHoverLabel(animated = false)
    }
  }

  // Fading through a layer crops to the tray's bounds and would cut off a raised item.
  private var fadeWithoutLayer = false

  override fun hasOverlappingRendering(): Boolean = !fadeWithoutLayer

  fun animateIn() {
    animate().cancel()
    if (fadeWithoutLayer) {
      fadeWithoutLayer = false
      invalidate()
    }
    val enabled = popupAnimationsEnabled()
    if (!enabled || params.animation.openDurationMs == 0L) {
      alpha = 1f
      scaleX = 1f
      scaleY = 1f
    } else {
      alpha = 0f
      scaleX = params.animation.trayInitialScale
      scaleY = params.animation.trayInitialScale
      animate()
        .alpha(1f)
        .scaleX(1f)
        .scaleY(1f)
        .setDuration(params.animation.openDurationMs)
        .withEndAction { refreshHover(recheckPosition = true) }
        .start()
    }

    entranceTargets.forEach { it.resetEntrance() }
    entranceTargets.clear()
    if (!enabled) return
    val popDuration = maxOf(MIN_POP_DURATION_MS, (params.animation.openDurationMs * 0.9f).roundToLong())
    val riseDuration = (popDuration * POP_RISE_FRACTION).roundToLong()
    for (index in 0 until minOf(targets.size, MAX_ANIMATED_TARGETS)) {
      val button = targets[index]
      if (button === hoveredTarget || previews[button]?.isRunning == true) continue

      entranceTargets.add(button)
      button.alpha = 0f
      button.translationY = dp(8f).toFloat()
      button.scaleX = 0.88f
      button.scaleY = 0.88f
      val delay = params.animation.itemStaggerMs * index
      button.animate()
        .alpha(1f)
        .translationY(0f)
        .scaleX(params.animation.emojiPopScale)
        .scaleY(params.animation.emojiPopScale)
        .setStartDelay(delay.coerceAtMost(MAX_ITEM_STAGGER_DELAY_MS))
        .setDuration(riseDuration)
        .withEndAction {
          button.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(0L)
            .setDuration(popDuration - riseDuration)
            .start()
        }
        .start()
    }
  }

  fun animateOut() {
    cancelAnimations()
    fadeWithoutLayer = row.hasRaised
    if (fadeWithoutLayer) invalidate()
    if (popupAnimationsEnabled()) {
      animate().alpha(0f).setDuration(150L).start()
    } else {
      alpha = 0f
    }
  }

  fun cancelAnimations() {
    trackingDrag = false
    stopAutoScroll()
    animate().cancel()
    hoverLabelView.animate().cancel()
    entranceTargets.forEach { it.animate().cancel() }
    entranceTargets.clear()
    previews.values.forEach { it.cancel() }
  }

  override fun onDetachedFromWindow() {
    cancelAnimations()
    super.onDetachedFromWindow()
  }

  fun preferredSize(maxWidth: Int, maxHeight: Int): Size? {
    val itemSize = dp(params.style.itemSize)
    val horizontalPadding = paddingLeft.toLong() + paddingRight
    val height = paddingTop.toLong() + paddingBottom + itemSize
    if (itemSize <= 0 || horizontalPadding + itemSize > maxWidth || height > maxHeight) return null

    val count = targets.size.toLong()
    val rowWidth = count * itemSize + (count - 1) * dp(params.style.gap)
    if (rowWidth !in 1..MEASURED_SIZE_MASK.toLong()) return null
    val width = (horizontalPadding + rowWidth).coerceAtMost(maxWidth.toLong())
    return Size(width.toInt(), height.toInt())
  }

  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    super.onLayout(changed, left, top, right, bottom)
    refreshHover(recheckPosition = changed)
  }

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    if (!isEnabled) {
      return false
    }

    return super.dispatchTouchEvent(event)
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean =
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN,
      MotionEvent.ACTION_MOVE,
      MotionEvent.ACTION_UP,
      MotionEvent.ACTION_CANCEL -> true

      else -> super.onTouchEvent(event)
    }

  private fun makeEmojiTarget(item: ReactionPopupItemPayload): ReactionButton {
    val selected = item.id == params.selectedId
    return makeTargetView(
      title = item.emoji,
      accessibilityLabel = item.emojiName,
      baseColor = if (selected) params.style.itemSelectedBackgroundColor else params.style.itemBackgroundColor,
      pressedColor = params.style.itemPressedBackgroundColor,
      textColor = contrastingTextColor(
        ColorUtils.compositeColors(params.style.itemBackgroundColor, params.style.backgroundColor),
      ),
      action = ReactionAction.Select(item.id),
    ).apply { isSelected = selected }
  }

  private fun makePlusTarget(): ReactionButton =
    makeTargetView(
      title = "+",
      accessibilityLabel = params.plusAccessibilityLabel,
      baseColor = params.style.plusBackgroundColor,
      pressedColor = params.style.plusPressedBackgroundColor,
      textColor = params.style.plusIconColor,
      action = ReactionAction.Plus,
    )

  private fun makeTargetView(
    title: String,
    accessibilityLabel: String,
    baseColor: Int,
    pressedColor: Int,
    textColor: Int,
    action: ReactionAction,
  ): ReactionButton =
    ReactionButton(context, action).apply {
      gravity = Gravity.CENTER
      text = title
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, params.style.emojiFontSize)
      typeface = Typeface.DEFAULT
      contentDescription = accessibilityLabel
      isFocusable = true
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
      setTextColor(textColor)
      background = targetBackground(baseColor, pressedColor)
      layoutParams = LinearLayout.LayoutParams(dp(params.style.itemSize), dp(params.style.itemSize))
      setOnClickListener { onActivate?.invoke(action) }
      targets.add(this)
    }

  fun updateHover(rawX: Float, rawY: Float): ReactionAction? {
    trackingDrag = true
    lastDragRawX = rawX
    lastDragRawY = rawY
    if (!row.isLaidOut || scaleX == 0f || scaleY == 0f) {
      stopAutoScroll()
      setHoveredTarget(null)
      return null
    }

    // Only the tray scales. Use the viewport's current origin and ignore each button's preview.
    scrollView.getLocationOnScreen(location)
    val x = (rawX - location[0]) / scaleX
    val y = (rawY - location[1]) / scaleY
    val verticalMargin = dp(12f)
    if (y < -scrollView.top - verticalMargin || y > height - scrollView.top + verticalMargin) {
      stopAutoScroll()
      setHoveredTarget(null)
      return null
    }

    updateAutoScroll(x)
    setHoveredTarget(targetAt(x, y))
    return hoveredAction
  }

  internal fun refreshHover(recheckPosition: Boolean) {
    if (trackingDrag && recheckPosition) updateHover(lastDragRawX, lastDragRawY)
    updateHoverLabel(animated = false)
  }

  private fun hoverLiftOverhang(): Int =
    dp(params.style.hoverTranslationY + params.style.emojiFontSize * params.style.hoverScale / 2f)

  private fun autoScrollMaxScroll(): Int =
    (row.width - scrollView.width).coerceAtLeast(0)

  private fun updateAutoScroll(pointX: Float) {
    val maxScroll = autoScrollMaxScroll()
    if (maxScroll <= 0) {
      stopAutoScroll()
      return
    }

    val width = scrollView.width
    val edgeZone = dp(params.style.itemSize).coerceAtMost(width / 3)
    if (edgeZone <= 0) {
      stopAutoScroll()
      return
    }

    val maxSpeed = px(AUTO_SCROLL_MAX_SPEED_DP_PER_S)
    var velocity = 0f

    if (pointX < edgeZone && scrollView.scrollX > 0) {
      val penetration = ((edgeZone - pointX) / edgeZone).coerceIn(0f, 1f)
      velocity = -maxSpeed * penetration
    } else if (pointX > width - edgeZone && scrollView.scrollX < maxScroll) {
      val penetration = ((pointX - (width - edgeZone)) / edgeZone).coerceIn(0f, 1f)
      velocity = maxSpeed * penetration
    }

    autoScrollVelocity = velocity
    if (velocity == 0f) {
      stopAutoScroll()
    } else {
      startAutoScroll()
    }
  }

  private fun startAutoScroll() {
    if (autoScrollActive) {
      return
    }
    autoScrollActive = true
    autoScrollLastFrameNanos = 0L
    autoScrollRemainder = 0f
    Choreographer.getInstance().postFrameCallback(autoScrollFrame)
  }

  private fun stopAutoScroll() {
    autoScrollVelocity = 0f
    autoScrollActive = false
    Choreographer.getInstance().removeFrameCallback(autoScrollFrame)
  }

  private fun stepAutoScroll(frameTimeNanos: Long) {
    if (!autoScrollActive) return
    val elapsed = if (autoScrollLastFrameNanos == 0L) {
      AUTO_SCROLL_NOMINAL_FRAME_S
    } else {
      ((frameTimeNanos - autoScrollLastFrameNanos) / 1e9f).coerceIn(0f, AUTO_SCROLL_MAX_FRAME_S)
    }
    autoScrollLastFrameNanos = frameTimeNanos
    val maxScroll = autoScrollMaxScroll()
    if (autoScrollVelocity == 0f || maxScroll <= 0) {
      stopAutoScroll()
      return
    }

    val delta = autoScrollVelocity * elapsed + autoScrollRemainder
    val step = delta.toInt()
    autoScrollRemainder = delta - step
    val newX = (scrollView.scrollX + step).coerceIn(0, maxScroll)
    if (step != 0 && newX == scrollView.scrollX) {
      stopAutoScroll()
      return
    }
    if (newX != scrollView.scrollX) {
      autoScrolling = true
      try {
        scrollView.scrollX = newX
      } finally {
        autoScrolling = false
      }
      // A changed target places the label itself, so position it at most once per frame.
      val previous = hoveredTarget
      updateHover(lastDragRawX, lastDragRawY)
      if (hoveredTarget === previous) updateHoverLabel(animated = false)
    }
    if (autoScrollActive) Choreographer.getInstance().postFrameCallback(autoScrollFrame)
  }

  fun clearHover() {
    trackingDrag = false
    stopAutoScroll()
    setHoveredTarget(null)
  }

  private fun setHoveredTarget(target: ReactionButton?) {
    if (hoveredTarget === target) return
    val previous = hoveredTarget
    hoveredTarget = target
    previous?.let { animatePreview(it, active = false) }
    if (target != null) {
      if (params.haptics.onHover) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
      // Cancel this button's stagger and settle before the springs take ownership.
      if (entranceTargets.remove(target)) target.animate().cancel()
      target.alpha = 1f
      animatePreview(target, active = true)
    }
    updateHoverLabel(animated = true)
  }

  private fun animatePreview(button: ReactionButton, active: Boolean) {
    val scale = if (active) params.style.hoverScale else 1f
    val lift = if (active) -dp(params.style.hoverTranslationY).toFloat() else 0f
    if (!popupAnimationsEnabled()) {
      previews[button]?.cancel()
      row.raise(button, if (active) 2f else 0f)
      button.scaleX = scale
      button.scaleY = scale
      button.translationY = lift
      return
    }

    // A returning button draws behind the current preview, above resting siblings.
    row.raise(button, if (active) 2f else 1f)
    previews.getOrPut(button) { PreviewSprings(button) }.animateTo(scale, lift, active)
  }

  private inner class PreviewSprings(private val button: ReactionButton) {
    private val springs = listOf(DynamicAnimation.SCALE_X, DynamicAnimation.SCALE_Y, DynamicAnimation.TRANSLATION_Y)
      .map { property ->
        SpringAnimation(button, property).apply {
          spring = SpringForce()
          addEndListener { _, cancelled, _, _ ->
            if (!cancelled && !isRunning && button !== hoveredTarget) row.raise(button, 0f)
          }
        }
      }

    val isRunning: Boolean
      get() = springs.any { it.isRunning }

    // Retargeting a running spring keeps its velocity.
    fun animateTo(scale: Float, lift: Float, active: Boolean) {
      springs.forEach {
        it.spring.stiffness = if (active) 600f else 800f
        it.spring.dampingRatio = if (active) 0.55f else 0.7f
      }
      springs[0].animateToFinalPosition(scale)
      springs[1].animateToFinalPosition(scale)
      springs[2].animateToFinalPosition(lift)
    }

    fun cancel() = springs.forEach { it.cancel() }
  }

  private fun updateHoverLabel(animated: Boolean) {
    val target = hoveredTarget
    val visible = params.showLabels && target != null &&
      target.action is ReactionAction.Select && positionHoverLabel(target)
    if (labelVisible == visible) return
    labelVisible = visible

    hoverLabelView.animate().cancel()
    val alpha = if (visible) 1f else 0f
    if (animated && popupAnimationsEnabled()) {
      hoverLabelView.animate().alpha(alpha).setDuration(if (visible) 150L else 100L).start()
    } else {
      hoverLabelView.alpha = alpha
    }
  }

  private fun positionHoverLabel(button: ReactionButton): Boolean {
    val centerX = row.left + button.left + button.width / 2f - scrollView.scrollX
    if (centerX < 0f || centerX >= scrollView.width) return false
    if (hoverLabelView.text != button.contentDescription) {
      hoverLabelView.text = button.contentDescription
      hoverLabelView.measure(
        MeasureSpec.makeMeasureSpec(scrollView.width, MeasureSpec.AT_MOST),
        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
      )
      hoverLabelView.layout(
        paddingLeft, paddingTop, paddingLeft + hoverLabelView.measuredWidth, paddingTop + hoverLabelView.measuredHeight,
      )
    }

    val centerY = scrollView.top + row.top + button.top + button.height / 2f - scrollView.scrollY
    val glyphTop = centerY - hoverLiftOverhang()
    val top = glyphTop - hoverLabelView.measuredHeight - dp(4f)
    if (params.hideLabelsInSafeArea) {
      getLocationInWindow(location)
      val safeTop = ViewCompat.getRootWindowInsets(this)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        ?.top ?: 0
      if (location[1] + top * scaleY < safeTop) return false
    }

    hoverLabelView.x = clampLabelX(scrollView.left + centerX - hoverLabelView.measuredWidth / 2f)
    hoverLabelView.y = top
    return true
  }

  private fun clampLabelX(x: Float): Float {
    val windowWidth = rootView.width
    if (windowWidth <= 0 || scaleX <= 0f) return x
    getLocationInWindow(location)
    val insets = ViewCompat.getRootWindowInsets(this)
      ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    val margin = px(params.edgePadding)
    val min = ((insets?.left ?: 0) + margin - location[0]) / scaleX
    val max = (windowWidth - (insets?.right ?: 0) - margin - location[0]) / scaleX - hoverLabelView.measuredWidth
    return if (max < min) (min + max) / 2f else x.coerceIn(min, max)
  }

  private fun targetAt(viewportX: Float, viewportY: Float): ReactionButton? {
    if (viewportX < 0f || viewportX >= scrollView.width) return null
    val viewportLeft = scrollView.scrollX - row.left
    val viewportTop = scrollView.scrollY - row.top
    val viewportRight = viewportLeft + scrollView.width
    val viewportBottom = viewportTop + scrollView.height
    val x = viewportX + viewportLeft
    val y = viewportY + viewportTop
    val margin = dp(4f)
    var previous: ReactionButton? = null
    var nearest: ReactionButton? = null
    var nearestDistance = Float.POSITIVE_INFINITY
    for (button in targets) {
      val left = maxOf(viewportLeft, button.left)
      val top = maxOf(viewportTop, button.top)
      val right = minOf(viewportRight, button.right)
      val bottom = minOf(viewportBottom, button.bottom)
      if (left >= right || top >= bottom) continue
      if (button === hoveredTarget) previous = button
      if (x >= left && x < right && y >= top && y < bottom) return button
      if (x < left - margin || x > right + margin || y < top - margin || y > bottom + margin) continue

      val dx = x - (button.left + button.width / 2f)
      val dy = y - (button.top + button.height / 2f)
      val distance = dx * dx + dy * dy
      if (distance < nearestDistance) {
        nearest = button
        nearestDistance = distance
      }
    }
    // Keep an existing preview across padding or a large gap only while it is visible.
    return nearest ?: previous
  }

  private fun targetBackground(baseColor: Int, pressedColor: Int) =
    StateListDrawable().apply {
      addState(intArrayOf(android.R.attr.state_pressed), itemDrawable(pressedColor))
      addState(intArrayOf(), itemDrawable(baseColor))
    }

  private fun itemDrawable(color: Int) =
    GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(params.style.itemBorderRadius).toFloat()
      setColor(color)
      setStroke(strokePx(params.style.itemBorderWidth), params.style.itemBorderColor)
    }

  companion object {
    private const val MAX_ANIMATED_TARGETS = 16
    private const val MAX_ITEM_STAGGER_DELAY_MS = 180L
    private const val MIN_POP_DURATION_MS = 180L
    private const val POP_RISE_FRACTION = 0.68f
    private const val AUTO_SCROLL_MAX_SPEED_DP_PER_S = 960f
    private const val AUTO_SCROLL_NOMINAL_FRAME_S = 1f / 60f
    private const val AUTO_SCROLL_MAX_FRAME_S = 0.05f
  }
}

// The tray places this label itself, so a text change needs no layout pass up to the host.
@SuppressLint("AppCompatCustomView")
private class HoverLabelView(context: Context) : TextView(context) {
  override fun requestLayout() = forceLayout()
}

// Match the tray's platform TextView glyph metrics without AppCompat's EmojiCompat substitutions.
@SuppressLint("AppCompatCustomView")
private class ReactionButton(context: Context, val action: ReactionAction) : TextView(context) {
  // Decline only pointer hits during the stagger. Keyboard and accessibility clicks still work.
  override fun dispatchTouchEvent(event: MotionEvent): Boolean =
    if (event.actionMasked == MotionEvent.ACTION_DOWN && alpha == 0f) false
    else super.dispatchTouchEvent(event)

  fun resetEntrance() {
    animate().cancel()
    alpha = 1f
    translationY = 0f
    scaleX = 1f
    scaleY = 1f
  }
}

// Draws resting items; raised ones (hovered or springing back) are drawn past the clip by the scroll view.
private class PreviewRow(context: Context) : LinearLayout(context) {
  val hasRaised: Boolean
    get() = (0 until childCount).any { getChildAt(it).translationZ > 0f }

  // A Z change alone doesn't re-record either display list, so redraw both.
  fun raise(child: View, z: Float) {
    if (child.translationZ == z) return
    child.translationZ = z
    invalidate()
    (parent as? View)?.invalidate()
  }

  override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean =
    if (child.translationZ > 0f) false else super.drawChild(canvas, child, drawingTime)

  fun drawRaised(canvas: Canvas, drawingTime: Long) {
    (0 until childCount).map(::getChildAt)
      .filter { it.translationZ > 0f && it.visibility == VISIBLE }
      .sortedBy { it.translationZ }
      .forEach { super.drawChild(canvas, it, drawingTime) }
  }
}

private class LiftClippingScrollView(
  context: Context,
  private val verticalOverhang: Int,
) : HorizontalScrollView(context) {
  override fun dispatchDraw(canvas: Canvas) {
    val top = (scrollY - verticalOverhang).toFloat()
    val bottom = (scrollY + height).toFloat()
    val save = canvas.save()
    canvas.clipRect(scrollX.toFloat(), top, (scrollX + width).toFloat(), bottom)
    super.dispatchDraw(canvas)
    canvas.restoreToCount(save)

    // Only raised items may extend past the tray's sides while they are scaled and lifted.
    val row = getChildAt(0) as? PreviewRow ?: return
    if (!row.hasRaised || row.visibility != VISIBLE) return
    val lifted = canvas.save()
    canvas.clipRect(-Float.MAX_VALUE / 2f, top, Float.MAX_VALUE / 2f, bottom)
    canvas.translate(row.left.toFloat() - row.scrollX, row.top.toFloat() - row.scrollY)
    row.drawRaised(canvas, drawingTime)
    canvas.restoreToCount(lifted)
  }
}
