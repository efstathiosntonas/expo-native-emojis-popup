import UIKit

@MainActor
final class ReactionPopupContentView: UIView {
  enum Action {
    case select(String)
    case plus
  }

  // Entrance and hover replace each other on each button, independently of its fade.
  private static let buttonTransformKey = "reactionTransform"

  private let params: ReactionPopupShowParams
  private let scrollClipView = UIView()
  private let scrollMask = CAShapeLayer()
  private let scrollView = UIScrollView()
  var actionHandler: (Action) -> Void
  private var orderedButtons: [ReactionPopupActionButton] = []
  private var hoveredButton: ReactionPopupActionButton?
  private(set) var hoveredItemId: String?
  private var buttonIdMap: [ReactionPopupActionButton: String] = [:]
  private var buttonNameMap: [ReactionPopupActionButton: String] = [:]
  private var buttonHitRects: [CGRect] = []
  private let hoverLabel = ReactionPopupHoverLabel()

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
    let hoverOverhang = params.style.hoverTranslationY
      + (params.style.emojiFontSize * params.style.hoverScale) / 2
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
      button.frame = CGRect(
        x: nextX,
        y: y,
        width: params.style.itemSize,
        height: params.style.itemSize
      )
      nextX += params.style.itemSize + params.style.gap
    }

    layer.shadowPath = UIBezierPath(
      roundedRect: bounds,
      cornerRadius: params.style.borderRadius
    ).cgPath

    rebuildHitRects()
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
    for (index, button) in orderedButtons.enumerated() {
      let delay = params.animation.itemStagger * Double(index)

      UIView.animate(
        withDuration: duration * 0.68,
        delay: delay,
        options: [.curveEaseOut]
      ) {
        button.alpha = 1
      }

      // A drag can start or move on to another button before the deferred entrance runs.
      guard button !== hoveredButton, button.layer.animation(forKey: Self.buttonTransformKey) == nil else {
        continue
      }

      // One keyframe animation, so the 0.88 start is not hidden behind a second scale animation.
      let scale = CAKeyframeAnimation(keyPath: "transform.scale")
      scale.values = [0.88, popScale, 1.0]
      scale.keyTimes = [0, 0.68, 1]
      scale.timingFunctions = [
        CAMediaTimingFunction(name: .easeOut),
        CAMediaTimingFunction(name: .easeInEaseOut)
      ]
      scale.beginTime = delay
      scale.duration = duration
      scale.fillMode = .backwards

      let lift = CABasicAnimation(keyPath: "transform.translation.y")
      lift.fromValue = 8.0
      lift.toValue = 0.0
      lift.beginTime = delay
      lift.duration = duration * 0.68
      lift.fillMode = .backwards
      lift.timingFunction = CAMediaTimingFunction(name: .easeOut)

      // The stagger lives inside the group and the group keeps beginTime 0, so Core Animation
      // starts it at the commit in the layer's own clock. An absolute CACurrentMediaTime() start
      // lands in the past or the future when an ancestor layer's clock is shifted or the commit is
      // late: the emoji then skips its entrance, or holds at its start offset and rises late.
      let entrance = CAAnimationGroup()
      entrance.animations = [scale, lift]
      entrance.duration = delay + duration

      button.layer.setValue(1.0, forKeyPath: "transform.scale")
      button.layer.setValue(0.0, forKeyPath: "transform.translation.y")

      button.layer.add(entrance, forKey: Self.buttonTransformKey)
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

    var hitButton: ReactionPopupActionButton?
    for (index, rect) in buttonHitRects.enumerated() where index < orderedButtons.count {
      if rect.contains(localPoint) {
        hitButton = orderedButtons[index]
        break
      }
    }

    if hitButton != nil {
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

    if let point = lastHoverWindowPoint {
      _ = updateHover(at: point)
    }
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
    hoveredItemId = button.flatMap { buttonIdMap[$0] }

    if button != nil {
      hoverHaptic.selectionChanged()
      hoverHaptic.prepare()
    }

    if let previous {
      animateHover(previous, hovered: false)
    }

    if let button {
      animateHover(button, hovered: true)
    }

    updateHoverLabel(for: button)
  }

  private func animateHover(_ button: ReactionPopupActionButton, hovered: Bool) {
    let layer = button.layer
    let from = (layer.presentation() ?? layer).transform
    let scale = hovered ? params.style.hoverScale : 1
    let translationY = hovered ? -params.style.hoverTranslationY : 0
    let target = CATransform3DScale(CATransform3DMakeTranslation(0, translationY, 0), scale, scale, 1)
    layer.transform = target

    if UIAccessibility.isReduceMotionEnabled {
      layer.removeAnimation(forKey: Self.buttonTransformKey)
      return
    }

    let spring = CASpringAnimation(keyPath: "transform")
    spring.fromValue = NSValue(caTransform3D: from)
    spring.toValue = NSValue(caTransform3D: target)
    spring.stiffness = hovered ? 600 : 800
    spring.damping = hovered ? 28 : 40
    spring.duration = spring.settlingDuration
    layer.add(spring, forKey: Self.buttonTransformKey)
  }

  private func updateHoverLabel(for button: ReactionPopupActionButton?) {
    guard let button, let name = buttonNameMap[button], buttonIdMap[button] != "__plus__" else {
      UIView.animate(withDuration: 0.12) {
        self.hoverLabel.alpha = 0
      }
      return
    }

    guard params.showLabels else {
      UIView.animate(withDuration: 0.12) {
        self.hoverLabel.alpha = 0
      }
      return
    }

    hoverLabel.configure(text: name, style: params.style)
    hoverLabel.sizeToFit()

    guard let buttonIndex = orderedButtons.firstIndex(of: button),
          buttonIndex < buttonHitRects.count else { return }

    let hitRect = buttonHitRects[buttonIndex]
    let buttonCenterX = hitRect.midX
    let buttonCenterY = params.style.paddingVertical + params.style.itemSize / 2

    let animatedCenterY = buttonCenterY - params.style.hoverTranslationY
    // Use emoji font size (not itemSize) for tighter label-to-glyph spacing
    let scaledHalfGlyph = (params.style.emojiFontSize * params.style.hoverScale) / 2
    let visualTop = animatedCenterY - scaledHalfGlyph

    let labelCenterY = visualTop - 4 - hoverLabel.bounds.height / 2

    // Hide the label if it would clip into the safe area (notch/status bar)
    if params.hideLabelsInSafeArea, let window = self.window {
      let labelTopInWindow = convert(CGPoint(x: 0, y: labelCenterY - hoverLabel.bounds.height / 2), to: window).y
      if labelTopInWindow < window.safeAreaInsets.top {
        UIView.animate(withDuration: 0.12) {
          self.hoverLabel.alpha = 0
        }
        return
      }
    }

    hoverLabel.center = CGPoint(x: buttonCenterX, y: labelCenterY)

    UIView.animate(withDuration: 0.12) {
      self.hoverLabel.alpha = 1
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

    rebuildHitRects()
  }

  private func rebuildHitRects() {
    let totalWidth = fullContentWidth
    let contentWidth = max(totalWidth, bounds.width > 0 ? bounds.width : totalWidth)
    let centeredOriginX = max(0, (contentWidth - totalWidth) / 2)
    var nextX = centeredOriginX + params.style.paddingHorizontal
    let y = params.style.paddingVertical

    buttonHitRects = orderedButtons.map { _ in
      let rect = CGRect(x: nextX, y: y, width: params.style.itemSize, height: params.style.itemSize)
        .insetBy(dx: -4, dy: -4)
      nextX += params.style.itemSize + params.style.gap
      return rect
    }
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
