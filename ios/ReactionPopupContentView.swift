import UIKit

@MainActor
final class ReactionPopupContentView: UIView, UIScrollViewDelegate {
  enum Action {
    case select(String)
    case plus
  }

  // Hover replaces the entire entrance, including any pending fade, on this button only.
  private static let buttonAnimationKey = "reactionButton"

  private let params: ReactionPopupShowParams
  private let scrollClipView = UIView()
  private let scrollMask = CAShapeLayer()
  private let scrollView = UIScrollView()
  var actionHandler: (Action) -> Void
  private var orderedButtons: [ReactionPopupActionButton] = []
  private var hoveredButton: ReactionPopupActionButton?
  var hoveredItemId: String? { hoveredButton.flatMap { buttonIdMap[$0] } }
  private var buttonIdMap: [ReactionPopupActionButton: String] = [:]
  private var buttonNameMap: [ReactionPopupActionButton: String] = [:]
  private let hoverLabel = ReactionPopupHoverLabel()

  private var hoverOverhang: CGFloat {
    params.style.hoverTranslationY + params.style.emojiFontSize * params.style.hoverScale / 2
  }

  private let autoScrollMaxSpeed: CGFloat = 16
  private var autoScrollLink: CADisplayLink?
  private var autoScrollVelocity: CGFloat = 0
  private var lastHoverWindowPoint: CGPoint?

  init(
    params: ReactionPopupShowParams,
    actionHandler: @escaping (Action) -> Void
  ) {
    self.params = params
    self.actionHandler = actionHandler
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

    hoverLabel.alpha = 0
    addSubview(hoverLabel)

    buildButtons()
  }

  @available(*, unavailable)
  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override var intrinsicContentSize: CGSize {
    preferredContentSize(maxWidth: nil)
  }

  override func layoutSubviews() {
    super.layoutSubviews()

    scrollClipView.frame = bounds
    scrollView.frame = bounds

    // Clip sides/bottom to the popup; keep the top open far enough for the lift.
    let maskRect = CGRect(
      x: 0,
      y: -hoverOverhang,
      width: bounds.width,
      height: bounds.height + hoverOverhang
    )
    scrollMask.path = UIBezierPath(
      roundedRect: maskRect,
      byRoundingCorners: [.bottomLeft, .bottomRight],
      cornerRadii: CGSize(
        width: params.style.borderRadius,
        height: params.style.borderRadius
      )
    ).cgPath

    let totalWidth = fullContentWidth
    let contentWidth = max(totalWidth, bounds.width)
    scrollView.contentSize = CGSize(width: contentWidth, height: bounds.height)

    let centeredOriginX = max(0, (contentWidth - totalWidth) / 2)
    var nextX = centeredOriginX + params.style.paddingHorizontal
    let y = params.style.paddingVertical

    for button in orderedButtons {
      button.restingFrame = CGRect(x: nextX, y: y, width: params.style.itemSize, height: params.style.itemSize)
      nextX += params.style.itemSize + params.style.gap
    }
    positionHoverLabel()

    layer.shadowPath = UIBezierPath(
      roundedRect: bounds,
      cornerRadius: params.style.borderRadius
    ).cgPath
  }

  func scrollViewDidScroll(_ scrollView: UIScrollView) {
    if autoScrollLink != nil, let point = lastHoverWindowPoint {
      let previous = hoveredButton
      _ = updateHover(at: point)
      // Changing the hovered button already positions the new label.
      guard previous === hoveredButton else { return }
    }
    positionHoverLabel()
  }

  func preferredContentSize(maxWidth: CGFloat?) -> CGSize {
    let width = fullContentWidth
    let height = (params.style.paddingVertical * 2) + params.style.itemSize

    guard let maxWidth else {
      return CGSize(width: width, height: height)
    }

    return CGSize(width: min(width, maxWidth), height: height)
  }

  func prepareForPresentation(reduceMotion: Bool) {
    for button in orderedButtons {
      button.alpha = reduceMotion ? 1 : 0
      if !reduceMotion {
        button.layer.setValue(0.88, forKeyPath: "transform.scale")
        button.layer.setValue(8.0, forKeyPath: "transform.translation.y")
      }
    }
  }

  func animateEntrance(reduceMotion: Bool) {
    guard !reduceMotion else {
      return
    }

    let duration = max(0.18, params.animation.openDuration * 0.9)
    let popScale = params.animation.emojiPopScale

    // A drag may have already revealed several buttons before the deferred entrance.
    for (index, button) in orderedButtons.enumerated() where button.alpha == 0 {
      let delay = params.animation.itemStagger * Double(index)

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

      // The stagger lives inside the group and the group keeps beginTime 0, so Core Animation
      // starts it at the commit in the layer's own clock. An absolute CACurrentMediaTime() start
      // lands in the past or the future when an ancestor layer's clock is shifted or the commit is
      // late: the emoji then skips its entrance, or holds at its start offset and rises late.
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

  func updateHover(at windowPoint: CGPoint) -> String? {
    guard let window = self.window else {
      stopAutoScroll()
      setHoveredButton(nil)
      return nil
    }

    lastHoverWindowPoint = windowPoint
    updateAutoScroll(for: windowPoint)

    let localPoint = scrollView.convert(windowPoint, from: window)

    let hitButton = orderedButtons.first { button in
      button.restingFrame.insetBy(dx: -4, dy: -4).contains(localPoint)
    }
    if let hitButton {
      setHoveredButton(hitButton)
    } else {
      let selfPoint = convert(windowPoint, from: window)
      let trayArea = bounds.insetBy(dx: -12, dy: -12)
      if !trayArea.contains(selfPoint) {
        setHoveredButton(nil)
      }
    }

    return hoveredItemId
  }

  func clearHover() {
    stopAutoScroll()
    lastHoverWindowPoint = nil
    setHoveredButton(nil)
  }

  private func updateAutoScroll(for windowPoint: CGPoint) {
    guard let window = self.window else {
      stopAutoScroll()
      return
    }

    let maxOffsetX = max(0, scrollView.contentSize.width - scrollView.bounds.width)
    guard maxOffsetX > 0 else {
      stopAutoScroll()
      return
    }

    let viewportWidth = bounds.width
    let edgeZone = min(params.style.itemSize, viewportWidth / 3)
    guard edgeZone > 0 else {
      stopAutoScroll()
      return
    }

    let pointX = convert(windowPoint, from: window).x
    let offsetX = scrollView.contentOffset.x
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
    guard autoScrollVelocity != 0 else {
      stopAutoScroll()
      return
    }

    let maxOffsetX = max(0, scrollView.contentSize.width - scrollView.bounds.width)
    let frameScale = link.duration > 0 ? CGFloat(link.duration) * 60 : 1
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
      animateHover(button, hovered: true)
      hoverHaptic.selectionChanged()
      hoverHaptic.prepare()

      if params.showLabels, let name = buttonNameMap[button] {
        hoverLabel.configure(text: name, style: params.style)
        hoverLabel.sizeToFit()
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

    // Keep the shrinking button between its neighbors and the active hover.
    // A new hover replaces both animations without a stale completion callback.
    let depth = CABasicAnimation(keyPath: "zPosition")
    depth.fromValue = 0.5
    depth.toValue = 0.5
    depth.duration = spring.duration
    let returning = CAAnimationGroup()
    returning.animations = [spring, depth]
    returning.duration = spring.duration
    layer.add(returning, forKey: Self.buttonAnimationKey)
  }

  private func positionHoverLabel() {
    guard params.showLabels, let button = hoveredButton, hoveredItemId != "__plus__" else {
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

    hoverLabel.center = CGPoint(x: buttonCenter.x, y: labelCenterY)
    setHoverLabelVisible(true)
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
        normalBackgroundColor: item.id == params.selectedId
          ? params.style.itemSelectedBackgroundColor
          : params.style.itemBackgroundColor,
        pressedBackgroundColor: params.style.itemPressedBackgroundColor,
        selectedBackgroundColor: params.style.itemSelectedBackgroundColor,
        borderColor: params.style.itemBorderColor,
        borderWidth: params.style.itemBorderWidth,
        cornerRadius: params.style.itemBorderRadius
      )
      button.setTitle(item.emoji, for: .normal)
      button.titleLabel?.font = .systemFont(ofSize: params.style.emojiFontSize)
      button.setTitleColor(.label, for: .normal)
      button.isSelected = item.id == params.selectedId
      button.accessibilityLabel = item.emojiName
      button.accessibilityIdentifier = item.emojiName
      button.accessibilityTraits = button.isSelected ? [.button, .selected] : [.button]
      button.addAction(UIAction { [weak self] _ in
        self?.actionHandler(.select(item.id))
      }, for: .touchUpInside)
      scrollView.addSubview(button)
      orderedButtons.append(button)
      buttonIdMap[button] = item.id
      buttonNameMap[button] = item.emojiName
    }

    guard params.plusEnabled else {
      return
    }

    let plusButton = ReactionPopupActionButton(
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
    plusButton.accessibilityLabel = params.plusAccessibilityLabel
    plusButton.accessibilityIdentifier = params.plusAccessibilityLabel
    plusButton.accessibilityTraits = [.button]
    plusButton.addAction(UIAction { [weak self] _ in
      self?.actionHandler(.plus)
    }, for: .touchUpInside)
    scrollView.addSubview(plusButton)
    orderedButtons.append(plusButton)
    buttonIdMap[plusButton] = "__plus__"
  }
}

private final class ReactionPopupHoverLabel: UIView {
  private let label = UILabel()
  private var paddingH: CGFloat = 8
  private var paddingV: CGFloat = 4

  override init(frame: CGRect) {
    super.init(frame: frame)
    isUserInteractionEnabled = false
    label.textAlignment = .center
    addSubview(label)
  }

  @available(*, unavailable)
  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func configure(text: String, style: ReactionPopupStyle) {
    label.text = text
    label.textColor = style.hoverLabelColor
    label.font = .systemFont(ofSize: style.hoverLabelFontSize, weight: .semibold)
    backgroundColor = style.hoverLabelBackgroundColor
    layer.cornerRadius = style.hoverLabelBorderRadius
    clipsToBounds = true
    paddingH = style.hoverLabelPaddingHorizontal
    paddingV = style.hoverLabelPaddingVertical
  }

  override func sizeToFit() {
    label.sizeToFit()
    let height: CGFloat = label.intrinsicContentSize.height + paddingV * 2
    let width: CGFloat = label.intrinsicContentSize.width + paddingH * 2
    frame.size = CGSize(width: width, height: height)
    label.frame = bounds
  }
}

private final class ReactionPopupActionButton: UIButton {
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
    normalBackgroundColor: UIColor,
    pressedBackgroundColor: UIColor,
    selectedBackgroundColor: UIColor,
    borderColor: UIColor,
    borderWidth: CGFloat,
    cornerRadius: CGFloat
  ) {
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
