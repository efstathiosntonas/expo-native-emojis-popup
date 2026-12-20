package expo.modules.nativeemojispopup

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation

internal fun View.dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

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
  private val runningAnimations = mutableMapOf<ReactionButton, List<SpringAnimation>>()
  private val hoverLabelView: TextView
  private var labelVisible = false
  private val scrollView: HorizontalScrollView
  private val row: LinearLayout
  private val location = IntArray(2)

  private var trackingDrag = false
  private var lastDragRawX = 0f
  private var lastDragRawY = 0f
  private var autoScrollVelocity = 0
  private var autoScrollActive = false
  private val autoScrollHandler = Handler(Looper.getMainLooper())
  private val autoScrollRunnable = object : Runnable {
    override fun run() {
      val maxScroll = autoScrollMaxScroll()
      if (autoScrollVelocity == 0 || maxScroll <= 0) {
        autoScrollActive = false
        return
      }
      val newX = (scrollView.scrollX + autoScrollVelocity).coerceIn(0, maxScroll)
      if (newX == scrollView.scrollX) {
        autoScrollActive = false
        return
      }
      scrollView.scrollX = newX
      updateHover(lastDragRawX, lastDragRawY)
      if (autoScrollVelocity != 0) {
        autoScrollHandler.postDelayed(this, AUTO_SCROLL_FRAME_MS)
      } else {
        autoScrollActive = false
      }
    }
  }

  init {
    clipChildren = false
    clipToPadding = false
    elevation = params.style.elevation
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      outlineAmbientShadowColor = params.style.shadowColor
      outlineSpotShadowColor = params.style.shadowColor
    }
    background = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(params.style.borderRadius).toFloat()
      setColor(params.style.backgroundColor)
      setStroke(dp(params.style.borderWidth), params.style.borderColor)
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

    row = LinearLayout(context).apply {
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

    hoverLabelView = TextView(context).apply {
      setTextColor(params.style.hoverLabelColor)
      textSize = params.style.hoverLabelFontSize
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
    scrollView.setOnScrollChangeListener { _, _, _, _, _ -> updateHoverLabel(animated = false) }
  }

  fun animateIn() {
    animate().cancel()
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
    for (index in 0 until minOf(targets.size, MAX_ANIMATED_TARGETS)) {
      val button = targets[index]
      if (button === hoveredTarget || runningAnimations.containsKey(button)) continue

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
        .setDuration(108L)
        .withEndAction {
          button.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(0L)
            .setDuration(51L)
            .start()
        }
        .start()
    }
  }

  fun animateOut() {
    cancelAnimations()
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
    runningAnimations.values.forEach { springs -> springs.forEach { it.cancel() } }
    runningAnimations.clear()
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
      textColor = 0xFF000000.toInt(),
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
      textSize = params.style.emojiFontSize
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

    val maxSpeed = dp(AUTO_SCROLL_MAX_SPEED_DP).toFloat()
    var velocity = 0

    if (pointX < edgeZone && scrollView.scrollX > 0) {
      val penetration = ((edgeZone - pointX) / edgeZone).coerceIn(0f, 1f)
      velocity = -(maxSpeed * penetration).toInt()
    } else if (pointX > width - edgeZone && scrollView.scrollX < maxScroll) {
      val penetration = ((pointX - (width - edgeZone)) / edgeZone).coerceIn(0f, 1f)
      velocity = (maxSpeed * penetration).toInt()
    }

    autoScrollVelocity = velocity
    if (velocity == 0) {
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
    autoScrollHandler.post(autoScrollRunnable)
  }

  private fun stopAutoScroll() {
    autoScrollVelocity = 0
    autoScrollActive = false
    autoScrollHandler.removeCallbacks(autoScrollRunnable)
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
    runningAnimations.remove(button)?.forEach { it.cancel() }
    val scale = if (active) params.style.hoverScale else 1f
    val lift = if (active) -dp(params.style.hoverTranslationY).toFloat() else 0f
    if (!popupAnimationsEnabled()) {
      button.translationZ = if (active) 2f else 0f
      button.scaleX = scale
      button.scaleY = scale
      button.translationY = lift
      return
    }

    // A returning button draws behind the current preview, above resting siblings.
    button.translationZ = if (active) 2f else 1f
    val springs = listOf(
      SpringAnimation(button, DynamicAnimation.SCALE_X, scale),
      SpringAnimation(button, DynamicAnimation.SCALE_Y, scale),
      SpringAnimation(button, DynamicAnimation.TRANSLATION_Y, lift),
    )
    runningAnimations[button] = springs
    var remaining = springs.size
    springs.forEach { animation ->
      animation.spring.stiffness = if (active) 600f else 800f
      animation.spring.dampingRatio = if (active) 0.55f else 0.7f
      animation.addEndListener { _, cancelled, _, _ ->
        if (!cancelled && --remaining == 0) {
          runningAnimations.remove(button)
          if (button !== hoveredTarget) button.translationZ = 0f
        }
      }
      animation.start()
    }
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
    }

    val centerY = scrollView.top + row.top + button.top + button.height / 2f - scrollView.scrollY
    val glyphTop = centerY - dp(params.style.hoverTranslationY) -
      dp(params.style.emojiFontSize) * params.style.hoverScale / 2f
    val top = glyphTop - hoverLabelView.measuredHeight - dp(4f)
    if (params.hideLabelsInSafeArea) {
      getLocationInWindow(location)
      val safeTop = ViewCompat.getRootWindowInsets(this)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        ?.top ?: 0
      if (location[1] + top * scaleY < safeTop) return false
    }

    hoverLabelView.x = scrollView.left + centerX - hoverLabelView.measuredWidth / 2f
    hoverLabelView.y = top
    return true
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
      setStroke(dp(params.style.itemBorderWidth), params.style.itemBorderColor)
    }

  companion object {
    private const val MAX_ANIMATED_TARGETS = 16
    private const val MAX_ITEM_STAGGER_DELAY_MS = 180L
    private const val AUTO_SCROLL_FRAME_MS = 16L
    private const val AUTO_SCROLL_MAX_SPEED_DP = 7f
  }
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

private class LiftClippingScrollView(
  context: Context,
  private val verticalOverhang: Int,
) : HorizontalScrollView(context) {
  override fun dispatchDraw(canvas: Canvas) {
    val save = canvas.save()
    canvas.clipRect(scrollX, scrollY - verticalOverhang, scrollX + width, scrollY + height)
    super.dispatchDraw(canvas)
    canvas.restoreToCount(save)
  }
}
