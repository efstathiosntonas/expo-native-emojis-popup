import UIKit

@MainActor
final class ReactionPopupContentView: UIView, UIScrollViewDelegate {
  enum Action: Equatable {
    case select(String)
    case plus
  }

  // Hover replaces the entire entrance, including any pending fade, on this button only.
  private static let buttonAnimationKey = "reactionButton"
  private static let maxAnimatedButtons = 16
  private static let maxStaggerDelay: TimeInterval = 0.18
  private static let dragVerticalTolerance: CGFloat = 12

  private let params: ReactionPopupShowParams
  private let scrollClipView = UIView()
  private let scrollMask = CAShapeLayer()
  private let scrollView = UIScrollView()
  private let liftedView = ReactionPopupLiftedView()
  private let actionHandler: (Action) -> Void
  private var orderedButtons: [ReactionPopupActionButton] = []
  private var hoveredButton: ReactionPopupActionButton?
  var hoveredAction: Action? { hoveredButton?.popupAction }
  private let hoverLabel: ReactionPopupHoverLabel
  private let isRightToLeft: Bool
  private lazy var buttonsLeftToRight = isRightToLeft ? Array(orderedButtons.reversed()) : orderedButtons
  private var laidOutSize: CGSize?

  private var hoverOverhang: CGFloat {
    params.style.hoverTranslationY + params.style.emojiFontSize * params.style.hoverScale / 2
  }

  private let autoScrollMaxSpeed: CGFloat = 16
  private var autoScrollLink: CADisplayLink?
  private var autoScrollVelocity: CGFloat = 0
  private var lastHoverWindowPoint: CGPoint?

  static let plusAccessibilityIdentifier = "emojis-popup-plus"

  init(
    params: ReactionPopupShowParams,
    layoutDirection: UIUserInterfaceLayoutDirection = .leftToRight,
    actionHandler: @escaping (Action) -> Void
  ) {
    self.params = params
    self.actionHandler = actionHandler
    isRightToLeft = layoutDirection == .rightToLeft
    hoverLabel = ReactionPopupHoverLabel(style: params.style)
    super.init(frame: .zero)

    isOpaque = false
    backgroundColor = params.style.backgroundColor
    layer.cornerRadius = params.style.borderRadius
    layer.borderColor = params.style.borderColor.cgColor
    layer.borderWidth = params.style.borderWidth
    layer.shadowColor = params.style.shadowColor.cgColor
    layer.shadowOpacity = params.style.shadowOpacity
    layer.shadowRadius = params.style.shadowRadius
    layer.shadowOffset = CGSize(
      width: params.style.shadowOffsetX,
      height: params.style.shadowOffsetY
    )
    if params.style.elevation > 0 {
      layer.zPosition = params.style.elevation
    }

    clipsToBounds = false

    scrollView.delegate = self
    scrollView.showsHorizontalScrollIndicator = false
    scrollView.showsVerticalScrollIndicator = false
    scrollView.alwaysBounceHorizontal = false
    scrollView.alwaysBounceVertical = false
    scrollView.bounces = false
    scrollView.clipsToBounds = false
    scrollView.backgroundColor = .clear

    scrollClipView.clipsToBounds = false
    scrollClipView.layer.mask = scrollMask
    scrollClipView.addSubview(scrollView)
    addSubview(scrollClipView)
    // Hovered and returning buttons draw here, outside the side clip, in content coordinates.
    liftedView.clipsToBounds = false
    addSubview(liftedView)

    hoverLabel.alpha = 0
    addSubview(hoverLabel)

    buildButtons()
  }

  @available(*, unavailable)
  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  // The nearest explicit semanticContentAttribute wins, as React sets it on its own views.
  static func layoutDirection(following view: UIView) -> UIUserInterfaceLayoutDirection {
    var current: UIView? = view
    while let candidate = current {
      if candidate.semanticContentAttribute != .unspecified {
        return candidate.effectiveUserInterfaceLayoutDirection
      }
      current = candidate.superview
    }
    return view.effectiveUserInterfaceLayoutDirection
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    guard bounds.size != laidOutSize else { return }
    let isFirstLayout = laidOutSize == nil
    laidOutSize = bounds.size
    let distanceFromEnd = max(0, scrollView.contentSize.width - scrollView.bounds.width - scrollView.contentOffset.x)

    scrollClipView.frame = bounds
    scrollView.frame = bounds
    liftedView.frame = bounds

    // Clip sides/bottom to the popup; keep the top open far enough for the lift.
    let maskRect = CGRect(
      x: 0,
      y: -hoverOverhang,
      width: bounds.width,
      height: bounds.height + hoverOverhang
    )
    CATransaction.begin()
    CATransaction.setDisableActions(true)
    scrollMask.path = UIBezierPath(
      roundedRect: maskRect,
      byRoundingCorners: [.bottomLeft, .bottomRight],
      cornerRadii: CGSize(
        width: params.style.borderRadius,
        height: params.style.borderRadius
      )
    ).cgPath
    layer.shadowPath = UIBezierPath(
      roundedRect: bounds,
      cornerRadius: params.style.borderRadius
    ).cgPath
    CATransaction.commit()

    let totalWidth = fullContentWidth
    let contentWidth = max(totalWidth, bounds.width)
    scrollView.contentSize = CGSize(width: contentWidth, height: bounds.height)

    let centeredOriginX = max(0, (contentWidth - totalWidth) / 2)
    var nextX = centeredOriginX + params.style.paddingHorizontal
    let y = params.style.paddingVertical
    let size = params.style.itemSize

    for button in orderedButtons {
      let x = isRightToLeft ? contentWidth - nextX - size : nextX
      button.restingFrame = CGRect(x: x, y: y, width: size, height: size)
      nextX += size + params.style.gap
    }
    if isRightToLeft {
      // Keep the first items, at the right edge, in view across resizes.
      let maxOffsetX = contentWidth - bounds.width
      scrollView.contentOffset.x = max(0, maxOffsetX - (isFirstLayout ? 0 : distanceFromEnd))
    }
    liftedView.bounds.origin = scrollView.contentOffset
    positionHoverLabel()
  }

  func scrollViewDidScroll(_ scrollView: UIScrollView) {
    liftedView.bounds.origin = scrollView.contentOffset
    if autoScrollLink != nil {
      refreshHover()
    } else {
      positionHoverLabel()
    }
  }

  func refreshHover() {
    guard let point = lastHoverWindowPoint else { return }
    let previous = hoveredButton
    _ = updateHover(at: point)
    // An unchanged target may have crossed the safe area while the finger stayed still.
    if previous === hoveredButton { positionHoverLabel() }
  }

  func preferredContentSize(maxWidth: CGFloat) -> CGSize {
    let height = (params.style.paddingVertical * 2) + params.style.itemSize
    return CGSize(width: min(fullContentWidth, maxWidth), height: height)
  }

  func prepareForPresentation(reduceMotion: Bool) {
    guard !reduceMotion else { return }
    // Buttons outside the initial viewport start opaque and at rest for fast scrolling.
    for button in orderedButtons.prefix(Self.maxAnimatedButtons) {
      guard !button.restingFrame.intersection(scrollView.bounds).isEmpty else { continue }
      button.alpha = 0
      button.layer.setValue(0.88, forKeyPath: "transform.scale")
      button.layer.setValue(8.0, forKeyPath: "transform.translation.y")
    }
  }

  func animateEntrance(reduceMotion: Bool, delay startDelay: TimeInterval = 0) {
    guard !reduceMotion else {
      return
    }

    let duration = max(0.18, params.animation.openDuration * 0.9)
    let popScale = params.animation.emojiPopScale

    // A drag may have already revealed several buttons before the deferred entrance.
    for (index, button) in orderedButtons.prefix(Self.maxAnimatedButtons).enumerated() where button.alpha == 0 {
      let delay = startDelay + min(Self.maxStaggerDelay, params.animation.itemStagger * Double(index))

      // One keyframe animation, so the 0.88 start is not hidden behind a second scale animation.
      let scale = CAKeyframeAnimation(keyPath: "transform.scale")
      scale.values = [0.88, popScale, 1.0]
      scale.keyTimes = [0, 0.68, 1]
      scale.timingFunctions = [
        CAMediaTimingFunction(name: .easeOut),
        CAMediaTimingFunction(name: .easeInEaseOut)
      ]
      scale.duration = duration

      let lift = CABasicAnimation(keyPath: "transform.translation.y")
      lift.fromValue = 8.0
      lift.toValue = 0.0

      let fade = CABasicAnimation(keyPath: "opacity")
      fade.fromValue = 0.0
      fade.toValue = 1.0
      for animation in [lift, fade] {
        animation.duration = duration * 0.68
        animation.timingFunction = CAMediaTimingFunction(name: .easeOut)
      }

      // Offsets live inside a group with beginTime 0, so they run in the layer's clock from the commit.
      let animations: [CAAnimation] = [scale, lift, fade]
      for animation in animations {
        animation.beginTime = delay
        animation.fillMode = .backwards
      }
      let entrance = CAAnimationGroup()
      entrance.animations = animations
      entrance.duration = delay + duration

      button.alpha = 1
      button.layer.transform = CATransform3DIdentity
      button.layer.add(entrance, forKey: Self.buttonAnimationKey)
    }
  }

  func updateHover(at windowPoint: CGPoint) -> Action? {
    guard let window = self.window else {
      clearHover()
      return nil
    }

    lastHoverWindowPoint = windowPoint
    let localPoint = scrollView.convert(windowPoint, from: window)
    let viewport = scrollView.bounds
    // A horizontal overshoot can scroll the row without selecting a clipped button.
    updateAutoScroll(at: localPoint, in: viewport)
    setHoveredButton(hitButton(at: localPoint, in: viewport))
    return hoveredAction
  }

  private func hitButton(at point: CGPoint, in viewport: CGRect) -> ReactionPopupActionButton? {
    guard viewport.insetBy(dx: 0, dy: -Self.dragVerticalTolerance).contains(point) else {
      return nil
    }

    let tolerance: CGFloat = 4
    var closest: ReactionPopupActionButton?
    var closestDistance = CGFloat.infinity
    for button in buttonsLeftToRight {
      let frame = button.restingFrame
      if frame.minX > point.x + tolerance { break }
      let visible = frame.intersection(viewport)
      guard !visible.isEmpty else { continue }
      if visible.contains(point) { return button }
      guard visible.insetBy(dx: -tolerance, dy: -tolerance).contains(point) else { continue }
      let distance = abs(button.center.x - point.x)
      if distance < closestDistance {
        closest = button
        closestDistance = distance
      }
    }
    if let closest { return closest }
    // Keep an existing preview across padding or gaps only while it is visible.
    guard let hoveredButton, !hoveredButton.restingFrame.intersection(viewport).isEmpty else { return nil }
    return hoveredButton
  }

  func disableActions() {
    clearHover()
    for button in orderedButtons {
      button.isEnabled = false
    }
  }

  override func didMoveToWindow() {
    super.didMoveToWindow()
    if window == nil { clearHover() }
  }

  func clearHover() {
    stopAutoScroll()
    lastHoverWindowPoint = nil
    setHoveredButton(nil)
  }

  private func updateAutoScroll(at point: CGPoint, in viewport: CGRect) {
    let viewportWidth = viewport.width
    let maxOffsetX = scrollView.contentSize.width - viewportWidth
    let edgeZone = min(params.style.itemSize, viewportWidth / 3)
    guard maxOffsetX > 0, edgeZone > 0,
          point.y >= viewport.minY - Self.dragVerticalTolerance,
          point.y < viewport.maxY + Self.dragVerticalTolerance else {
      stopAutoScroll()
      return
    }

    let pointX = point.x - viewport.minX
    let offsetX = viewport.minX
    var velocity: CGFloat = 0

    if pointX < edgeZone, offsetX > 0 {
      let penetration = min(1, (edgeZone - pointX) / edgeZone)
      velocity = -autoScrollMaxSpeed * penetration
    } else if pointX > viewportWidth - edgeZone, offsetX < maxOffsetX {
      let penetration = min(1, (pointX - (viewportWidth - edgeZone)) / edgeZone)
      velocity = autoScrollMaxSpeed * penetration
    }

    autoScrollVelocity = velocity
    if velocity == 0 {
      stopAutoScroll()
    } else {
      startAutoScroll()
    }
  }

  private func startAutoScroll() {
    guard autoScrollLink == nil else {
      return
    }
    let link = CADisplayLink(target: self, selector: #selector(stepAutoScroll(_:)))
    link.add(to: .main, forMode: .common)
    autoScrollLink = link
  }

  private func stopAutoScroll() {
    autoScrollLink?.invalidate()
    autoScrollLink = nil
    autoScrollVelocity = 0
  }

  @objc private func stepAutoScroll(_ link: CADisplayLink) {
    guard link === autoScrollLink else { return }
    advanceAutoScroll(by: link.duration)
  }

  func advanceAutoScroll(by duration: TimeInterval) {
    guard autoScrollLink != nil, autoScrollVelocity != 0 else {
      stopAutoScroll()
      return
    }

    let maxOffsetX = max(0, scrollView.contentSize.width - scrollView.bounds.width)
    let frameScale = duration > 0 ? CGFloat(duration) * 60 : 1
    let proposedX = scrollView.contentOffset.x + autoScrollVelocity * frameScale
    let clampedX = min(max(0, proposedX), maxOffsetX)

    guard clampedX != scrollView.contentOffset.x else {
      stopAutoScroll()
      return
    }

    scrollView.contentOffset.x = clampedX
  }

  private lazy var hoverHaptic: UISelectionFeedbackGenerator = {
    let generator = UISelectionFeedbackGenerator()
    generator.prepare()
    return generator
  }()

  private func setHoveredButton(_ button: ReactionPopupActionButton?) {
    guard hoveredButton !== button else {
      return
    }

    let previous = hoveredButton
    hoveredButton = button

    if let previous {
      animateHover(previous, hovered: false)
    }

    if let button {
      button.alpha = 1
      button.returnToken += 1
      if button.superview !== liftedView { liftedView.addSubview(button) }
      animateHover(button, hovered: true)
      if params.haptics.onHover {
        hoverHaptic.selectionChanged()
        hoverHaptic.prepare()
      }

      if params.showLabels, case .select = button.popupAction, let name = button.accessibilityLabel {
        hoverLabel.text = name
        hoverLabel.fit(maxWidth: hoverLabelArea()?.width ?? .greatestFiniteMagnitude)
      }
    }

    positionHoverLabel()
  }

  private func animateHover(_ button: ReactionPopupActionButton, hovered: Bool) {
    let layer = button.layer
    layer.zPosition = hovered ? 1 : 0
    let scale = hovered ? params.style.hoverScale : 1
    let translationY = hovered ? -params.style.hoverTranslationY : 0
    let target = CATransform3DScale(CATransform3DMakeTranslation(0, translationY, 0), scale, scale, 1)

    if UIAccessibility.isReduceMotionEnabled {
      layer.transform = target
      layer.removeAnimation(forKey: Self.buttonAnimationKey)
      if !hovered { settle(button) }
      return
    }

    let from = (layer.presentation() ?? layer).transform
    layer.transform = target

    let spring = CASpringAnimation(keyPath: "transform")
    spring.fromValue = NSValue(caTransform3D: from)
    spring.toValue = NSValue(caTransform3D: target)
    spring.stiffness = hovered ? 600 : 800
    spring.damping = hovered ? 28 : 40
    spring.duration = spring.settlingDuration
    if hovered {
      layer.add(spring, forKey: Self.buttonAnimationKey)
      return
    }

    // Keep the shrinking button between its neighbors and the hover, with no completion callback.
    let depth = CABasicAnimation(keyPath: "zPosition")
    depth.fromValue = 0.5
    depth.toValue = 0.5
    depth.duration = spring.duration
    let returning = CAAnimationGroup()
    returning.animations = [spring, depth]
    returning.duration = spring.duration
    button.returnToken += 1
    let token = button.returnToken
    CATransaction.begin()
    CATransaction.setCompletionBlock { [weak self, weak button] in
      guard let self, let button, button.returnToken == token else { return }
      self.settle(button)
    }
    layer.add(returning, forKey: Self.buttonAnimationKey)
    CATransaction.commit()
  }

  // Returns a lifted button to the clipped row, in its original order.
  private func settle(_ button: ReactionPopupActionButton) {
    guard button !== hoveredButton, button.superview === liftedView,
          let index = orderedButtons.firstIndex(where: { $0 === button }) else { return }
    if let previous = orderedButtons[..<index].last(where: { $0.superview === scrollView }) {
      scrollView.insertSubview(button, aboveSubview: previous)
    } else if let next = orderedButtons[(index + 1)...].first(where: { $0.superview === scrollView }) {
      scrollView.insertSubview(button, belowSubview: next)
    } else {
      scrollView.addSubview(button)
    }
  }

  private func positionHoverLabel() {
    guard params.showLabels, let button = hoveredButton, case .select = button.popupAction else {
      setHoverLabelVisible(false)
      return
    }

    let buttonCenter = scrollView.convert(button.center, to: self)
    // Hide immediately at the edge instead of fading over unrelated content.
    hoverLabel.isHidden = !bounds.contains(buttonCenter)
    if hoverLabel.isHidden {
      hoverLabel.alpha = 0
      return
    }

    let labelCenterY = buttonCenter.y - hoverOverhang - 4 - hoverLabel.bounds.height / 2

    // Hide the label if it would clip into the safe area (notch/status bar)
    if params.hideLabelsInSafeArea, let window = self.window {
      let labelTopInWindow = convert(CGPoint(x: 0, y: labelCenterY - hoverLabel.bounds.height / 2), to: window).y
      if labelTopInWindow < window.safeAreaInsets.top {
        setHoverLabelVisible(false)
        return
      }
    }

    var labelCenterX = buttonCenter.x
    if let area = hoverLabelArea() {
      let halfWidth = hoverLabel.bounds.width / 2
      labelCenterX = max(area.minX + halfWidth, min(labelCenterX, area.maxX - halfWidth))
    }
    hoverLabel.center = CGPoint(x: labelCenterX, y: labelCenterY)
    setHoverLabelVisible(true)
  }

  // The padded horizontal safe area, in this view's coordinates.
  private func hoverLabelArea() -> CGRect? {
    guard let window else { return nil }
    let safe = window.bounds.inset(by: window.safeAreaInsets).insetBy(dx: params.edgePadding, dy: 0)
    guard safe.width > 0 else { return nil }
    return convert(safe, from: window)
  }

  private func setHoverLabelVisible(_ visible: Bool) {
    let alpha: CGFloat = visible ? 1 : 0
    guard hoverLabel.alpha != alpha else { return }
    UIView.animate(withDuration: 0.12) {
      self.hoverLabel.alpha = alpha
    }
  }

  private var fullContentWidth: CGFloat {
    let buttonCount = CGFloat(orderedButtons.count)
    let gaps = max(0, buttonCount - 1)
    return (params.style.paddingHorizontal * 2)
      + (buttonCount * params.style.itemSize)
      + (gaps * params.style.gap)
  }

  private func buildButtons() {
    for item in params.items {
      let button = ReactionPopupActionButton(
        popupAction: .select(item.id),
        normalBackgroundColor: params.style.itemBackgroundColor,
        pressedBackgroundColor: params.style.itemPressedBackgroundColor,
        selectedBackgroundColor: params.style.itemSelectedBackgroundColor,
        borderColor: params.style.itemBorderColor,
        borderWidth: params.style.itemBorderWidth,
        cornerRadius: params.style.itemBorderRadius
      )
      button.setTitle(item.emoji, for: .normal)
      button.titleLabel?.font = .systemFont(ofSize: params.style.emojiFontSize)
      button.setTitleColor(params.style.emojiTextColor, for: .normal)
      button.isSelected = item.id == params.selectedId
      addButton(button, label: item.emojiName, identifier: item.id)
    }

    guard params.plusEnabled else {
      return
    }

    let plusButton = ReactionPopupActionButton(
      popupAction: .plus,
      normalBackgroundColor: params.style.plusBackgroundColor,
      pressedBackgroundColor: params.style.plusPressedBackgroundColor,
      selectedBackgroundColor: params.style.plusBackgroundColor,
      borderColor: params.style.itemBorderColor,
      borderWidth: params.style.itemBorderWidth,
      cornerRadius: params.style.itemBorderRadius
    )
    let plusImage = UIImage(
      systemName: "plus",
      withConfiguration: UIImage.SymbolConfiguration(
        pointSize: max(16, params.style.emojiFontSize - 4),
        weight: .semibold
      )
    )
    plusButton.setImage(plusImage, for: .normal)
    plusButton.tintColor = params.style.plusIconColor
    addButton(plusButton, label: params.plusAccessibilityLabel, identifier: Self.plusAccessibilityIdentifier)
  }

  private func addButton(_ button: ReactionPopupActionButton, label: String, identifier: String) {
    button.accessibilityLabel = label
    button.accessibilityIdentifier = identifier
    button.accessibilityTraits = button.isSelected ? [.button, .selected] : [.button]
    button.addAction(UIAction { [weak self, weak button] _ in
      guard let button, button.isEnabled else { return }
      self?.actionHandler(button.popupAction)
    }, for: .touchUpInside)
    scrollView.addSubview(button)
    orderedButtons.append(button)
  }
}

private final class ReactionPopupLiftedView: UIView {
  override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
    let hit = super.hitTest(point, with: event)
    return hit === self ? nil : hit
  }
}

private final class ReactionPopupHoverLabel: UIView {
  private let label = UILabel()
  private let paddingH: CGFloat
  private let paddingV: CGFloat

  var text: String? {
    get { label.text }
    set { label.text = newValue }
  }

  init(style: ReactionPopupStyle) {
    paddingH = style.hoverLabelPaddingHorizontal
    paddingV = style.hoverLabelPaddingVertical
    super.init(frame: .zero)
    isUserInteractionEnabled = false
    label.textAlignment = .center
    label.lineBreakMode = .byTruncatingTail
    label.textColor = style.hoverLabelColor
    label.font = .systemFont(ofSize: style.hoverLabelFontSize, weight: .semibold)
    backgroundColor = style.hoverLabelBackgroundColor
    layer.cornerRadius = style.hoverLabelBorderRadius
    clipsToBounds = true
    addSubview(label)
  }

  @available(*, unavailable)
  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func fit(maxWidth: CGFloat) {
    let textSize = label.intrinsicContentSize
    let width = max(0, min(textSize.width + paddingH * 2, maxWidth))
    frame.size = CGSize(width: width, height: textSize.height + paddingV * 2)
    label.frame = bounds.insetBy(dx: paddingH, dy: 0)
  }
}

private final class ReactionPopupActionButton: UIButton {
  let popupAction: ReactionPopupContentView.Action
  var returnToken = 0

  // UIView.frame is undefined during a nonidentity transform. Drag targets stay at rest.
  var restingFrame: CGRect {
    get {
      let size = bounds.size
      let midpoint = center
      let origin = CGPoint(x: midpoint.x - size.width / 2, y: midpoint.y - size.height / 2)
      return CGRect(origin: origin, size: size)
    }
    set {
      bounds.size = newValue.size
      center = CGPoint(x: newValue.midX, y: newValue.midY)
    }
  }

  private let normalBackgroundColor: UIColor
  private let pressedBackgroundColor: UIColor
  private let selectedBackgroundColor: UIColor

  init(
    popupAction: ReactionPopupContentView.Action,
    normalBackgroundColor: UIColor,
    pressedBackgroundColor: UIColor,
    selectedBackgroundColor: UIColor,
    borderColor: UIColor,
    borderWidth: CGFloat,
    cornerRadius: CGFloat
  ) {
    self.popupAction = popupAction
    self.normalBackgroundColor = normalBackgroundColor
    self.pressedBackgroundColor = pressedBackgroundColor
    self.selectedBackgroundColor = selectedBackgroundColor
    super.init(frame: .zero)

    clipsToBounds = true
    layer.cornerRadius = cornerRadius
    layer.borderColor = borderColor.cgColor
    layer.borderWidth = borderWidth
    titleLabel?.textAlignment = .center
    isAccessibilityElement = true

    updateAppearance()
  }

  @available(*, unavailable)
  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override var isHighlighted: Bool {
    didSet {
      updateAppearance()
    }
  }

  override func point(inside point: CGPoint, with event: UIEvent?) -> Bool {
    guard super.point(inside: point, with: event) else { return false }
    // Drag can reveal a pending item, but a tap needs a visible target.
    return (layer.presentation()?.opacity ?? layer.opacity) > 0.01
  }

  override func accessibilityActivate() -> Bool {
    guard isEnabled, isUserInteractionEnabled, !isHidden, window != nil else { return false }
    sendActions(for: .touchUpInside)
    return true
  }

  override var isSelected: Bool {
    didSet {
      updateAppearance()
    }
  }

  private func updateAppearance() {
    if isHighlighted {
      backgroundColor = pressedBackgroundColor
      return
    }
    backgroundColor = isSelected ? selectedBackgroundColor : normalBackgroundColor
  }
}
