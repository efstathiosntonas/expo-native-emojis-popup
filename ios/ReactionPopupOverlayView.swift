import UIKit

@MainActor
final class ReactionPopupOverlayView: UIView {
  let params: ReactionPopupShowParams
  private(set) weak var anchor: ReactionPopupAnchorView?
  let trayView: ReactionPopupContentView
  private let backdropButton = UIButton(type: .custom)
  private let onHostLost: () -> Void
  private(set) var isDragging = true
  private var hasOpened = false
  private var isClosing = false
  private let reduceMotionEnabled = UIAccessibility.isReduceMotionEnabled
  private var entranceWorkItem: DispatchWorkItem?
  private var hostObserver: CFRunLoopObserver?
  private(set) var hostCheckCount = 0
  private var lastAvailableBounds: CGRect?
  private var dismissalCompletion: (() -> Void)?

  init(
    params: ReactionPopupShowParams,
    anchor: ReactionPopupAnchorView,
    onAction: @escaping (ReactionPopupContentView.Action?) -> Void,
    onHostLost: @escaping () -> Void
  ) {
    self.params = params
    self.anchor = anchor
    self.onHostLost = onHostLost
    trayView = ReactionPopupContentView(params: params) { onAction($0) }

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
      guard let self, !self.isClosing else { return }
      self.hasOpened = true
      self.updateBackdrop()
    }

    let entranceWorkItem = DispatchWorkItem { [weak self] in
      guard let self, !self.isClosing else { return }
      self.trayView.animateEntrance(reduceMotion: self.reduceMotionEnabled)
    }
    self.entranceWorkItem = entranceWorkItem
    DispatchQueue.main.asyncAfter(deadline: .now() + openDuration * 0.35, execute: entranceWorkItem)
  }

  func enableTapMode() {
    isDragging = false
    trayView.isUserInteractionEnabled = true
    trayView.accessibilityElementsHidden = false
    updateBackdrop()
  }

  private func updateBackdrop() {
    guard hasOpened, !isDragging, !isClosing else { return }
    backdropButton.isUserInteractionEnabled = params.dismissOnBackdropPress
    backdropButton.isAccessibilityElement = params.dismissOnBackdropPress
    UIAccessibility.post(notification: .screenChanged, argument: trayView)
  }

  func dismiss(animated: Bool, completion: (() -> Void)? = nil) {
    isClosing = true
    dismissalCompletion = completion
    stopTrackingHost()
    entranceWorkItem?.cancel()
    entranceWorkItem = nil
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
