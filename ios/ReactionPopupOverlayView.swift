import UIKit

@MainActor
final class ReactionPopupOverlayView: UIView {
  let params: ReactionPopupShowParams
  private(set) weak var anchor: ReactionPopupAnchorView?
  let trayView: ReactionPopupContentView
  private let backdropButton = UIButton(type: .custom)
  private let onHostLost: () -> Void
  private let onEscape: () -> Void
  private(set) var isDragging = true
  private(set) var hasOpened = false
  private(set) var isClosing = false
  private let reduceMotionEnabled = UIAccessibility.isReduceMotionEnabled
  private var hostObserver: CFRunLoopObserver?
  private(set) var hostCheckCount = 0
  private var lastAvailableBounds: CGRect?
  private var dismissalCompletion: (() -> Void)?

  init(
    params: ReactionPopupShowParams,
    anchor: ReactionPopupAnchorView,
    onAction: @escaping (ReactionPopupContentView.Action?) -> Void,
    onHostLost: @escaping () -> Void,
    onEscape: @escaping () -> Void
  ) {
    self.params = params
    self.anchor = anchor
    self.onHostLost = onHostLost
    self.onEscape = onEscape
    trayView = ReactionPopupContentView(
      params: params,
      layoutDirection: ReactionPopupContentView.layoutDirection(following: anchor)
    ) { onAction($0) }

    super.init(frame: .zero)

    backgroundColor = .clear
    isOpaque = false
    accessibilityViewIsModal = true
    trayView.isUserInteractionEnabled = false
    trayView.accessibilityElementsHidden = true

    backdropButton.backgroundColor = params.style.backdropColor
    backdropButton.isUserInteractionEnabled = false
    backdropButton.isAccessibilityElement = false
    backdropButton.accessibilityLabel = "Dismiss reactions"
    backdropButton.accessibilityHint = "Dismisses the reaction popup"
    backdropButton.addAction(UIAction { [weak self] _ in
      guard self?.backdropButton.isUserInteractionEnabled == true else { return }
      onAction(nil)
    }, for: .touchUpInside)

    addSubview(backdropButton)
    addSubview(trayView)
  }

  @available(*, unavailable)
  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func willMove(toWindow newWindow: UIWindow?) {
    super.willMove(toWindow: newWindow)
    guard newWindow == nil, let window else { return }
    let replaced = window.subviews.contains { $0 !== self && ($0 as? ReactionPopupOverlayView)?.isClosing == false }
    if !replaced {
      Self.announce(.screenChanged, anchor?.window === window ? anchor : nil)
    }
  }

  override func didMoveToWindow() {
    super.didMoveToWindow()
    guard window == nil else { return }
    stopTrackingHost()
    if !isClosing {
      onHostLost()
    }
    completeDismissal()
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    backdropButton.frame = bounds
    if !isClosing {
      updateGeometry()
    }
  }

  func present() {
    setNeedsLayout()
    layoutIfNeeded()

    // Re-check the anchor after each main run loop pass, before Core Animation commits.
    let observer = CFRunLoopObserverCreateWithHandler(
      nil, CFRunLoopActivity.beforeWaiting.rawValue, true, 1_999_000
    ) { [weak self] _, _ in
      MainActor.assumeIsolated { self?.checkHost(nil) }
    }
    CFRunLoopAddObserver(CFRunLoopGetMain(), observer, .commonModes)
    hostObserver = observer
    if let window, Self.focusedResponder(in: window) == nil {
      becomeFirstResponder()
    }
    NotificationCenter.default.addObserver(
      self, selector: #selector(checkHost(_:)), name: UIWindow.didBecomeHiddenNotification, object: window
    )

    backdropButton.alpha = 0
    trayView.alpha = 0
    trayView.transform = reduceMotionEnabled
      ? .identity
      : CGAffineTransform(
        scaleX: params.animation.trayInitialScale,
        y: params.animation.trayInitialScale
      )
    trayView.prepareForPresentation(reduceMotion: reduceMotionEnabled)

    let openDuration = reduceMotionEnabled ? min(params.animation.openDuration, 0.14) : params.animation.openDuration

    UIView.animate(
      withDuration: openDuration,
      delay: 0,
      options: [.curveEaseOut, .beginFromCurrentState]
    ) { [self] in
      backdropButton.alpha = 1
      trayView.alpha = 1
      trayView.transform = .identity
    } completion: { [weak self] _ in
      self?.finishOpening()
    }
    // The completion can arrive late on a loaded render server; taps must not wait for it.
    DispatchQueue.main.asyncAfter(deadline: .now() + openDuration) { [weak self] in
      self?.finishOpening()
    }
    trayView.animateEntrance(reduceMotion: reduceMotionEnabled, delay: openDuration * 0.35)
  }

  private func finishOpening() {
    guard !hasOpened, !isClosing else { return }
    hasOpened = true
    updateBackdrop()
  }

  func enableTapMode() {
    isDragging = false
    trayView.accessibilityElementsHidden = false
    updateBackdrop()
  }

  // Tap mode that is live now or turns on when the open animation completes.
  var acceptsTaps: Bool { !isDragging && !isClosing }

  // Taps wait for the open animation, as on Android; a drag hovers by window point instead.
  private func updateBackdrop() {
    guard hasOpened, acceptsTaps else { return }
    trayView.isUserInteractionEnabled = true
    backdropButton.isUserInteractionEnabled = params.dismissOnBackdropPress
    backdropButton.isAccessibilityElement = params.dismissOnBackdropPress
    Self.announce(.screenChanged, trayView)
  }

  func dismiss(animated: Bool, completion: (() -> Void)? = nil) {
    isClosing = true
    dismissalCompletion = completion
    stopTrackingHost()
    if isFirstResponder {
      resignFirstResponder()
    }
    accessibilityElementsHidden = true
    backdropButton.isUserInteractionEnabled = false
    backdropButton.isAccessibilityElement = false
    trayView.isUserInteractionEnabled = false
    trayView.disableActions()

    guard window != nil else {
      completeDismissal()
      return
    }
    guard animated else {
      removeFromSuperview()
      return
    }

    UIView.animate(
      withDuration: 0.15,
      delay: 0,
      options: [.curveEaseIn]
    ) { [self] in
      backdropButton.alpha = 0
      trayView.alpha = 0
    } completion: { [weak self] _ in
      self?.removeFromSuperview()
    }
  }

  private func completeDismissal() {
    let completion = dismissalCompletion
    dismissalCompletion = nil
    completion?()
  }

  static var announce: (UIAccessibility.Notification, Any?) -> Void = {
    UIAccessibility.post(notification: $0, argument: $1)
  }

  override var canBecomeFirstResponder: Bool { !isClosing }

  override var keyCommands: [UIKeyCommand]? {
    let escape = UIKeyCommand(input: UIKeyCommand.inputEscape, modifierFlags: [], action: #selector(escapePressed))
    escape.wantsPriorityOverSystemBehavior = true
    return [escape]
  }

  @objc private func escapePressed() {
    _ = accessibilityPerformEscape()
  }

  // Escape always closes, like Android Back, even when the backdrop does not.
  override func accessibilityPerformEscape() -> Bool {
    guard !isClosing else { return false }
    onEscape()
    return true
  }

  private static func focusedResponder(in view: UIView) -> UIView? {
    if view.isFirstResponder { return view }
    for child in view.subviews {
      if let found = focusedResponder(in: child) { return found }
    }
    return nil
  }

  private func stopTrackingHost() {
    if let hostObserver {
      CFRunLoopObserverInvalidate(hostObserver)
    }
    hostObserver = nil
    NotificationCenter.default.removeObserver(self, name: UIWindow.didBecomeHiddenNotification, object: nil)
  }

  static func availableBounds(in window: UIWindow, params: ReactionPopupShowParams) -> CGRect? {
    let safe = window.bounds.inset(by: window.safeAreaInsets)
    if let keyboard = ReactionPopupKeyboard.shared.frame(in: window) {
      var above = safe
      above.size.height = max(0, min(safe.maxY, keyboard.minY) - safe.minY)
      // Too little room above the keyboard: fall back to the safe area.
      if let area = paddedArea(above, params: params) { return area }
    }
    return paddedArea(safe, params: params)
  }

  private static func paddedArea(_ safe: CGRect, params: ReactionPopupShowParams) -> CGRect? {
    let style = params.style
    guard safe.size.width - 2 * params.edgePadding >= style.itemSize + 2 * style.paddingHorizontal,
          safe.size.height - 2 * params.edgePadding >= style.itemSize + 2 * style.paddingVertical else {
      return nil
    }
    return safe.insetBy(dx: params.edgePadding, dy: params.edgePadding)
  }

  @objc func checkHost(_ sender: Any?) {
    guard !isClosing else { return }
    hostCheckCount += 1
    window?.layoutIfNeeded()
    if !isClosing && !updateGeometry() {
      onHostLost()
    }
  }

  @discardableResult
  private func updateGeometry() -> Bool {
    guard let window, !window.isHidden,
          let anchor, anchor.anchorId == params.anchorId,
          let anchorFrame = anchor.measurableFrame(in: window, checkingAlpha: false),
          let area = Self.availableBounds(in: window, params: params) else { return false }
    let frame = resolvedTrayFrame(anchorFrame: anchorFrame, area: area)
    let center = convert(CGPoint(x: frame.midX, y: frame.midY), from: window)
    guard trayView.bounds.size != frame.size || trayView.center != center || lastAvailableBounds != area else {
      return true
    }
    lastAvailableBounds = area
    if trayView.bounds.size != frame.size {
      trayView.bounds.size = frame.size
    }
    if trayView.center != center {
      trayView.center = center
    }
    if isDragging {
      trayView.layoutIfNeeded()
      trayView.refreshHover()
    }
    return true
  }

  private func resolvedTrayFrame(anchorFrame: CGRect, area: CGRect) -> CGRect {
    let size = trayView.preferredContentSize(maxWidth: area.width)
    if params.centerOnScreen {
      return CGRect(
        x: area.midX - size.width / 2, y: area.midY - size.height / 2,
        width: size.width, height: size.height
      )
    }

    let spacing: CGFloat = 8
    let above = anchorFrame.minY - area.minY
    let below = area.maxY - anchorFrame.maxY
    let fitsAbove = above >= size.height + spacing
    let fitsBelow = below >= size.height + spacing
    let placeAbove: Bool
    if fitsAbove && fitsBelow {
      placeAbove = params.preferredPlacement != .below
    } else {
      placeAbove = above >= below
    }
    let x = anchorFrame.midX - size.width / 2
    let y = placeAbove ? anchorFrame.minY - spacing - size.height : anchorFrame.maxY + spacing
    return CGRect(
      x: min(max(x, area.minX), area.maxX - size.width),
      y: min(max(y, area.minY), area.maxY - size.height),
      width: size.width, height: size.height
    )
  }
}
