package expo.modules.nativeemojispopup

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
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
import androidx.core.view.children
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

class ReactionPopupLayout(
  context: Context,
  private val params: ReactionPopupShowParams,
) : FrameLayout(context) {
  var onSelect: ((String) -> Unit)? = null
  var onPlus: (() -> Unit)? = null

  private data class TargetSpec(
    val view: TextView,
    val onActivate: () -> Unit,
  )

  private val targets = mutableListOf<TargetSpec>()
  private val targetNames = mutableMapOf<TargetSpec, String>()
  private var hoveredTarget: TargetSpec? = null
  private val runningAnimations = mutableMapOf<Pair<View, DynamicAnimation.ViewProperty>, SpringAnimation>()
  private var originalScreenLocations: List<IntArray>? = null
  private lateinit var hoverLabelView: TextView
  private lateinit var scrollView: HorizontalScrollView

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
  val hoveredItemId: String?
    get() = hoveredTarget?.let { target ->
      targets.indexOfFirst { it === target }.let { index ->
        if (index < 0) null
        else if (index < params.items.size) params.items[index].id
        else if (params.plusEnabled && index == targets.lastIndex) "__plus__"
        else null
      }
    }

  init {
    layoutParams = LayoutParams(preferredWidth(), preferredHeight())
    clipChildren = false
    clipToPadding = false
    elevation = params.style.elevation
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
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

    val row = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      clipChildren = false
      clipToPadding = false
      showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
      dividerDrawable = null
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }

    scrollView.addView(row)
    addView(scrollView)
    scrollView.setOnScrollChangeListener { _, _, _, _, _ -> originalScreenLocations = null }

    params.items.forEachIndexed { index, item ->
      row.addView(makeEmojiTarget(item))
      if (index != params.items.lastIndex || params.plusEnabled) {
        (row.getChildAt(row.childCount - 1).layoutParams as MarginLayoutParams).marginEnd =
          dp(params.style.gap)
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
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }
    addView(hoverLabelView)

    setupAccessibility()
  }

  fun animateIn() {
    animate().cancel()

    if (!ValueAnimator.areAnimatorsEnabled()) {
      alpha = 1f
      scaleX = 1f
      scaleY = 1f
      targets.forEach { target ->
        target.view.animate().cancel()
        target.view.alpha = 1f
        target.view.translationY = 0f
        target.view.scaleX = 1f
        target.view.scaleY = 1f
      }
      return
    }

    val startScale = params.animation.trayInitialScale
    alpha = 0f
    scaleX = startScale
    scaleY = startScale
    animate()
      .alpha(1f)
      .scaleX(1f)
      .scaleY(1f)
      .setDuration(params.animation.openDurationMs)
      .start()

    val popScale = params.animation.emojiPopScale
    targets.forEachIndexed { index, target ->
      target.view.alpha = 0f
      target.view.translationY = dp(8f).toFloat()
      target.view.scaleX = 0.88f
      target.view.scaleY = 0.88f

      if (index >= MAX_ANIMATED_TARGETS) {
        target.view.alpha = 1f
        target.view.translationY = 0f
        target.view.scaleX = 1f
        target.view.scaleY = 1f
        return@forEachIndexed
      }

      val delay = index * params.animation.itemStaggerMs
      val duration = 160L

      // Phase 1: fade in + scale up to popScale + translate
      target.view.animate()
        .alpha(1f)
        .translationY(0f)
        .scaleX(popScale)
        .scaleY(popScale)
        .setStartDelay(delay.coerceAtMost(MAX_ITEM_STAGGER_DELAY_MS))
        .setDuration((duration * 0.68).toLong())
        .withEndAction {
          // Phase 2: settle back to 1.0
          target.view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration((duration * 0.32).toLong())
            .start()
        }
        .start()
    }
  }

  fun animateOut(onEnd: () -> Unit) {
    animate().cancel()
    targets.forEach { target -> target.view.animate().cancel() }

    if (!ValueAnimator.areAnimatorsEnabled()) {
      alpha = 0f
      onEnd()
      return
    }

    animate()
      .alpha(0f)
      .setDuration(150L)
      .withEndAction(onEnd)
      .start()
  }

  fun cancelAnimations() {
    stopAutoScroll()
    animate().cancel()
    hoverLabelView.animate().cancel()
    targets.forEach { target -> target.view.animate().cancel() }
    runningAnimations.values.toList().forEach { it.cancel() }
    runningAnimations.clear()
  }

  override fun onDetachedFromWindow() {
    cancelAnimations()
    super.onDetachedFromWindow()
  }

  fun preferredWidth(): Int {
    val itemCount = params.items.size + if (params.plusEnabled) 1 else 0
    val fullWidth = dp(params.style.paddingHorizontal) * 2 +
      itemCount * dp(params.style.itemSize) +
      (itemCount - 1).coerceAtLeast(0) * dp(params.style.gap)
    val screenWidth = resources.displayMetrics.widthPixels
    val maxWidth = screenWidth - dp(params.edgePadding) * 2
    return fullWidth.coerceAtMost(maxWidth)
  }

  fun preferredHeight(): Int =
    dp(params.style.paddingVertical) * 2 + dp(params.style.itemSize)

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

  private fun makeEmojiTarget(item: ReactionPopupItemPayload): TextView {
    val baseColor =
      if (item.id == params.selectedId) {
        params.style.itemSelectedBackgroundColor
      } else {
        params.style.itemBackgroundColor
      }

    return makeTargetView(
      title = item.emoji,
      accessibilityLabel = item.emojiName,
      baseColor = baseColor,
      pressedColor = params.style.itemPressedBackgroundColor,
      textColor = 0xFF000000.toInt(),
      onActivate = { onSelect?.invoke(item.id) },
    )
  }

  private fun makePlusTarget(): TextView =
    makeTargetView(
      title = "+",
      accessibilityLabel = params.plusAccessibilityLabel,
      baseColor = params.style.plusBackgroundColor,
      pressedColor = params.style.plusPressedBackgroundColor,
      textColor = params.style.plusIconColor,
      onActivate = { onPlus?.invoke() },
    )

  private fun makeTargetView(
    title: String,
    accessibilityLabel: String,
    baseColor: Int,
    pressedColor: Int,
    textColor: Int,
    onActivate: () -> Unit,
  ): TextView {
    val view = TextView(context).apply {
      gravity = Gravity.CENTER
      text = title
      textSize = params.style.emojiFontSize
      typeface = Typeface.DEFAULT
      contentDescription = accessibilityLabel
      isFocusable = true
      isClickable = true
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
      setTextColor(textColor)
      background = targetBackground(baseColor, pressedColor)
      layoutParams = MarginLayoutParams(dp(params.style.itemSize), dp(params.style.itemSize))
      setOnClickListener { onActivate() }
    }

    val spec = TargetSpec(
      view = view,
      onActivate = onActivate,
    )
    targets.add(spec)
    targetNames[spec] = accessibilityLabel

    return view
  }

  fun updateHover(rawX: Float, rawY: Float): String? {
    lastDragRawX = rawX
    lastDragRawY = rawY
    updateAutoScroll(rawX)

    val target = targetAt(rawX, rawY)
    if (target != null || !isWithinTrayBounds(rawX, rawY)) {
      setHoveredTarget(target)
    }
    return hoveredItemId
  }

  private fun hoverLiftOverhang(): Int =
    dp(params.style.hoverTranslationY + params.style.emojiFontSize * params.style.hoverScale / 2f)

  private fun autoScrollMaxScroll(): Int =
    ((scrollView.getChildAt(0)?.width ?: 0) - scrollView.width).coerceAtLeast(0)

  private fun updateAutoScroll(rawX: Float) {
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

    val location = IntArray(2)
    scrollView.getLocationOnScreen(location)
    val pointX = rawX - location[0]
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

  private fun isWithinTrayBounds(rawX: Float, rawY: Float): Boolean {
    val location = IntArray(2)
    getLocationOnScreen(location)
    val margin = dp(12f)
    return rawX >= location[0] - margin &&
      rawX <= location[0] + width + margin &&
      rawY >= location[1] - margin &&
      rawY <= location[1] + height + margin
  }

  fun clearHover() {
    stopAutoScroll()
    setHoveredTarget(null)
    originalScreenLocations = null
  }

  private fun setHoveredTarget(target: TargetSpec?) {
    if (hoveredTarget === target) return

    val previous = hoveredTarget
    hoveredTarget = target

    if (target != null) {
      performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    val scale = params.style.hoverScale
    val transY = -dp(params.style.hoverTranslationY).toFloat()

    if (previous != null) {
      animateSpring(previous.view, DynamicAnimation.SCALE_X, 1f)
      animateSpring(previous.view, DynamicAnimation.SCALE_Y, 1f)
      animateSpring(previous.view, DynamicAnimation.TRANSLATION_Y, 0f)
    }

    if (target != null) {
      animateSpring(target.view, DynamicAnimation.SCALE_X, scale, stiffness = 600f, damping = 0.55f)
      animateSpring(target.view, DynamicAnimation.SCALE_Y, scale, stiffness = 600f, damping = 0.55f)
      animateSpring(target.view, DynamicAnimation.TRANSLATION_Y, transY, stiffness = 600f, damping = 0.55f)
    }

    updateHoverLabel(target)
  }

  private fun updateHoverLabel(target: TargetSpec?) {
    val name = target?.let { targetNames[it] }
    val isPlusButton = target != null && targets.indexOf(target) == targets.lastIndex && params.plusEnabled

    if (name == null || isPlusButton || !params.showLabels) {
      animateHoverLabelAlpha(0f, 100L)
      return
    }

    hoverLabelView.text = name
    hoverLabelView.measure(
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )

    val targetView = target.view
    val targetCenterX = targetView.left + targetView.width / 2f
    val targetCenterY = targetView.top + targetView.height / 2f

    val animatedCenterY = targetCenterY - dp(params.style.hoverTranslationY).toFloat()
    // Use emoji font size (not item size) for tighter label-to-glyph spacing
    val scaledHalfGlyph = (dp(params.style.emojiFontSize).toFloat() * params.style.hoverScale) / 2f
    val visualTop = animatedCenterY - scaledHalfGlyph

    val rawTranslationY = visualTop - hoverLabelView.measuredHeight - dp(4f).toFloat()

    // Hide the label if it would clip into the safe area (status bar/notch)
    if (params.hideLabelsInSafeArea) {
      val trayLoc = IntArray(2)
      getLocationOnScreen(trayLoc)
      val labelTopOnScreen = trayLoc[1] + rawTranslationY
      val topInset = ViewCompat.getRootWindowInsets(this)
        ?.getInsets(WindowInsetsCompat.Type.systemBars())?.top?.toFloat() ?: 0f
      if (labelTopOnScreen < topInset) {
        animateHoverLabelAlpha(0f, 100L)
        return
      }
    }

    hoverLabelView.translationX = targetCenterX - hoverLabelView.measuredWidth / 2f
    hoverLabelView.translationY = rawTranslationY
    animateHoverLabelAlpha(1f, 150L)
  }

  private fun animateHoverLabelAlpha(targetAlpha: Float, durationMs: Long) {
    hoverLabelView.animate().cancel()

    if (!ValueAnimator.areAnimatorsEnabled()) {
      hoverLabelView.alpha = targetAlpha
      return
    }

    hoverLabelView.animate().alpha(targetAlpha).setDuration(durationMs).start()
  }

  private fun animateSpring(
    view: View,
    property: DynamicAnimation.ViewProperty,
    targetValue: Float,
    stiffness: Float = 800f,
    damping: Float = 0.7f,
  ) {
    val key = view to property
    runningAnimations[key]?.cancel()

    if (!ValueAnimator.areAnimatorsEnabled()) {
      property.setValue(view, targetValue)
      runningAnimations.remove(key)
      return
    }

    val anim = SpringAnimation(view, property, targetValue).apply {
      spring = SpringForce(targetValue).apply {
        this.stiffness = stiffness
        this.dampingRatio = damping
      }
      addEndListener { _, _, _, _ -> runningAnimations.remove(key) }
      start()
    }
    runningAnimations[key] = anim
  }

  private fun captureOriginalLocations(): List<IntArray> {
    return targets.map { target ->
      val loc = IntArray(2)
      val parentLoc = IntArray(2)
      (target.view.parent as? View)?.getLocationOnScreen(parentLoc)
      loc[0] = parentLoc[0] + target.view.left
      loc[1] = parentLoc[1] + target.view.top
      loc
    }
  }

  private fun targetAt(rawX: Float, rawY: Float): TargetSpec? {
    val locations = originalScreenLocations ?: captureOriginalLocations().also {
      originalScreenLocations = it
    }

    val margin = dp(4f)
    return targets.indices.firstOrNull { index ->
      val loc = locations[index]
      val target = targets[index]
      rawX >= loc[0] - margin &&
        rawX <= loc[0] + target.view.width + margin &&
        rawY >= loc[1] - margin &&
        rawY <= loc[1] + target.view.height + margin
    }?.let { targets[it] }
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

  private fun setupAccessibility() {
    children.forEach { it.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
  }

  companion object {
    private const val MAX_ANIMATED_TARGETS = 16
    private const val MAX_ITEM_STAGGER_DELAY_MS = 180L
    private const val AUTO_SCROLL_FRAME_MS = 16L
    private const val AUTO_SCROLL_MAX_SPEED_DP = 7f
  }

  private fun dp(value: Float): Int =
    (value * resources.displayMetrics.density).toInt()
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
