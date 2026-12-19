import ExpoModulesCore
import UIKit
import UIKit.UIGestureRecognizerSubclass

@MainActor
private enum ReactionPopupAnchorRegistry {
  private struct WeakAnchor {
    weak var view: ReactionPopupAnchorView?
  }

  private static var anchorsById: [String: [WeakAnchor]] = [:]

  static func anchorView(for id: String) -> ReactionPopupAnchorView? {
    prune(id)
    let views = anchorsById[id]?.compactMap(\.view) ?? []
    // Prefer the newest copy that can be shown, so a hidden duplicate is skipped.
    let shown = views.last { view in
      guard let window = view.window, !window.isHidden else { return false }
      return view.measurableFrame(in: window) != nil
    }
    return shown ?? views.last
  }

  static func register(_ view: ReactionPopupAnchorView, for id: String) {
    prune(id, removing: view)
    anchorsById[id, default: []].append(WeakAnchor(view: view))
  }

  static func prune(_ id: String, removing view: ReactionPopupAnchorView? = nil) {
    anchorsById[id]?.removeAll { $0.view == nil || $0.view === view }
    if anchorsById[id]?.isEmpty == true {
      anchorsById[id] = nil
    }
  }
}

class ReactionPopupAnchorView: ExpoView {
  private final class DragPress: UILongPressGestureRecognizer {
    private(set) weak var touch: UITouch?
    private(set) var params: ReactionPopupShowParams?

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
      if touch == nil {
        touch = touches.first
        params = (view as? ReactionPopupAnchorView)?.parsedDragParams
      }
      super.touchesBegan(touches, with: event)
    }

    override func reset() {
      super.reset()
      touch = nil
      params = nil
    }
  }

  var anchorId: String = "" {
    willSet {
      guard anchorId != newValue else { return }
      // Retire the token first: Fabric may already route events to the new row.
      dragSession = nil
      ReactionPopupOverlayPresenter.shared.anchorWillRebind(self)
      resetRecognizers()
    }
    didSet {
      refreshRegistration()
    }
  }

  var gestureMode: String = "none" {
    didSet {
      guard oldValue != gestureMode else { return }
      updateRecognizers()
    }
  }

  let onDragSelect = EventDispatcher()
  let onDragPlus = EventDispatcher()
  let onDragDismiss = EventDispatcher()
  let onTap = EventDispatcher()
  let onDragParamsError = EventDispatcher()

  private var parsedDragParams: ReactionPopupShowParams?
  private var dragParamsSource: NSDictionary?
  private var longPressGesture: DragPress?
  private var tapGesture: UITapGestureRecognizer?
  private var registeredAnchorId: String?
  private var dragSession: UUID?

  // Expo can set these before anchorId; apply the final values once per update.
  var pendingGestureMode: String?
  var pendingDragParams: [String: Any]??

  func applyGestureProps() {
    if let params = pendingDragParams {
      updateDragParams(params)
    }
    if let mode = pendingGestureMode {
      gestureMode = mode
    }
    pendingDragParams = nil
    pendingGestureMode = nil
  }

  func updateDragParams(_ params: [String: Any]?) {
    let source = params.map { NSDictionary(dictionary: $0) }
    if let source, source == dragParamsSource { return }
    dragParamsSource = source
    do {
      parsedDragParams = try params.map { try ReactionPopupShowParams(dictionary: $0) }
    } catch {
      parsedDragParams = nil
      let coded = error as? EmojisPopupError
      onDragParamsError([
        "code": coded?.code ?? EmojisPopupErrorCode.invalidParams.rawValue,
        "message": coded?.description ?? String(describing: error)
      ])
    }
    if parsedDragParams == nil {
      cancelDrag()
    }
    let enabled = parsedDragParams != nil
    if longPressGesture?.isEnabled != enabled {
      longPressGesture?.isEnabled = enabled
    }
  }

  override func didMoveToWindow() {
    super.didMoveToWindow()
    refreshRegistration()
    if window == nil {
      ReactionPopupOverlayPresenter.shared.anchorDidDetach(self)
    }
  }

  override func didMoveToSuperview() {
    super.didMoveToSuperview()
    refreshRegistration()
  }

  static func anchorView(for anchorId: String) -> ReactionPopupAnchorView? {
    ReactionPopupAnchorRegistry.anchorView(for: anchorId)
  }

  // Alpha is only checked when opening; an open popup ignores fades.
  func measurableFrame(in window: UIWindow, checkingAlpha: Bool = true) -> CGRect? {
    guard self.window === window, superview != nil else { return nil }
    var clip = window.bounds
    var ancestor = superview
    while let view = ancestor {
      guard !view.isHidden, !checkingAlpha || view.alpha > 0.01 else { return nil }
      if view.clipsToBounds {
        clip = clip.intersection(view.convert(view.bounds, to: window))
        if clip.isEmpty { return nil }
      }
      ancestor = view.superview
    }
    return visibleFrame(of: self, in: window, clippedTo: clip, checkingAlpha: checkingAlpha)
  }

  private func visibleFrame(
    of view: UIView, in window: UIWindow, clippedTo clip: CGRect, checkingAlpha: Bool
  ) -> CGRect? {
    guard !view.isHidden, !checkingAlpha || view.alpha > 0.01 else { return nil }
    let frame = view.convert(view.bounds, to: window)
    if !frame.isEmpty, frame.minX.isFinite, frame.minY.isFinite, frame.width.isFinite, frame.height.isFinite {
      let visible = frame.intersection(clip)
      return visible.isEmpty ? nil : visible
    }

    // Some React wrappers have no size of their own but expose a measurable child.
    guard !view.clipsToBounds else { return nil }
    var union = CGRect.null
    for child in view.subviews {
      if let visible = visibleFrame(of: child, in: window, clippedTo: clip, checkingAlpha: checkingAlpha) {
        union = union.union(visible)
      }
    }
    return union.isEmpty ? nil : union
  }

  private func updateRecognizers() {
    guard gestureMode == "longPressDrag" else {
      cancelDrag()
      if let longPressGesture { removeGestureRecognizer(longPressGesture) }
      if let tapGesture { removeGestureRecognizer(tapGesture) }
      longPressGesture = nil
      tapGesture = nil
      return
    }

    let press = DragPress(target: self, action: #selector(handleLongPressDrag(_:)))
    press.minimumPressDuration = 0.35
    press.allowableMovement = 20
    press.isEnabled = parsedDragParams != nil
    addGestureRecognizer(press)
    longPressGesture = press

    let tap = UITapGestureRecognizer(target: self, action: #selector(handleTap))
    tap.cancelsTouchesInView = false
    tap.require(toFail: press)
    addGestureRecognizer(tap)
    tapGesture = tap
  }

  private func resetRecognizers() {
    tapGesture?.isEnabled = false
    longPressGesture?.isEnabled = false
    tapGesture?.isEnabled = true
    longPressGesture?.isEnabled = parsedDragParams != nil
  }

  override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    if let press = gestureRecognizer as? DragPress, exclusiveReactResponders(for: press.touch) == nil {
      return false
    }
    return super.gestureRecognizerShouldBegin(gestureRecognizer)
  }

  @objc private func handleTap() {
    guard gestureMode == "longPressDrag", dragSession == nil else { return }
    onTap()
  }

  @objc private func handleLongPressDrag(_ recognizer: DragPress) {
    guard recognizer === longPressGesture else { return }
    let presenter = ReactionPopupOverlayPresenter.shared
    switch recognizer.state {
    case .began:
      guard let params = recognizer.params, let touch = recognizer.touch else { return }
      beginDrag(with: params, touch: touch)
    case .changed, .ended:
      guard let dragSession else { return }
      guard let window else {
        cancelDrag()
        return
      }
      let point = recognizer.location(in: window)
      if recognizer.state == .ended {
        presenter.endDrag(dragSession, windowPoint: point)
      } else {
        presenter.updateDragPosition(dragSession, windowPoint: point)
      }
    case .cancelled, .failed:
      cancelDrag()
    default:
      break
    }
  }

  func beginDrag(with params: ReactionPopupShowParams, touch: UITouch?) {
    guard gestureMode == "longPressDrag", parsedDragParams != nil, dragSession == nil,
          let responders = exclusiveReactResponders(for: touch) else { return }
    do {
      let presenter = ReactionPopupOverlayPresenter.shared
      dragSession = try presenter.showForDrag(params: params, from: self) { [weak self] action in
        guard let self, self.dragSession != nil else { return }
        self.dragSession = nil
        switch action {
        case .select(let id): self.onDragSelect(["id": id])
        case .plus: self.onDragPlus()
        case nil: self.onDragDismiss()
        }
      }
      for responder in responders {
        responder.isEnabled = false
        responder.isEnabled = true
      }
    } catch {
      #if DEBUG
      print("[NativeReactionPopup] showForDrag failed: \(error)")
      #endif
    }
  }

  private func cancelDrag() {
    guard let dragSession else { return }
    ReactionPopupOverlayPresenter.shared.cancelDrag(dragSession)
  }

  private func exclusiveReactResponders(for touch: UITouch?) -> [UIGestureRecognizer]? {
    // Resetting a React recognizer cancels all its fingers, so check every one first.
    var responders: [UIGestureRecognizer] = []
    for gesture in touch?.gestureRecognizers ?? [] where gesture.state == .began || gesture.state == .changed {
      switch NSStringFromClass(type(of: gesture)) {
      case "RCTSurfaceTouchHandler", "RCTSurfacePointerHandler", "RCTTouchHandler":
        guard gesture.numberOfTouches == 1 else { return nil }
        responders.append(gesture)
      default:
        break
      }
    }
    return responders
  }

  private func refreshRegistration() {
    let attached = window != nil && superview != nil
    let validId = !anchorId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    let id = attached && validId ? anchorId : nil
    guard registeredAnchorId != id else { return }
    if let registeredAnchorId {
      ReactionPopupAnchorRegistry.prune(registeredAnchorId, removing: self)
    }
    registeredAnchorId = id
    if let id {
      ReactionPopupAnchorRegistry.register(self, for: id)
    }
  }
}
