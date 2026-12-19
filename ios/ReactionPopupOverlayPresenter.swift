import UIKit

@MainActor
final class ReactionPopupOverlayPresenter {
  typealias Action = ReactionPopupContentView.Action
  static let shared = ReactionPopupOverlayPresenter()

  private enum Completion {
    case imperative(([String: Any]) -> Void)
    case drag((Action?) -> Void)
  }

  private struct Session {
    let id: UUID
    let overlay: ReactionPopupOverlayView
    let completion: Completion
  }

  private var active: Session?

  private init() {}

  func show(params: ReactionPopupShowParams, completion: @escaping ([String: Any]) -> Void) throws {
    guard let anchor = ReactionPopupAnchorView.anchorView(for: params.anchorId) else {
      throw EmojisPopupError(
        .anchorNotFound,
        description: "No emojis popup anchor is registered for anchorId '\(params.anchorId)'"
      )
    }
    _ = try present(params: params, anchor: anchor, completion: .imperative(completion))
  }

  // Reports open only once the popup is on screen; failures throw before it.
  func show(
    options: [String: Any],
    opened: () -> Void,
    completion: @escaping ([String: Any]) -> Void
  ) throws {
    try show(params: ReactionPopupShowParams(dictionary: options), completion: completion)
    opened()
  }

  func showForDrag(
    params: ReactionPopupShowParams,
    from anchor: ReactionPopupAnchorView,
    completion: @escaping (Action?) -> Void
  ) throws -> UUID {
    // A drag belongs to the touched view, even when another row registers the same ID.
    try present(params: params, anchor: anchor, completion: .drag(completion))
  }

  private func present(
    params: ReactionPopupShowParams,
    anchor: ReactionPopupAnchorView,
    completion: Completion
  ) throws -> UUID {
    guard let window = anchor.window, !window.isHidden else {
      throw EmojisPopupError(
        .presentationFailed,
        description: "Unable to resolve a presentation host for the emojis popup"
      )
    }
    anchor.layoutIfNeeded()
    guard anchor.anchorId == params.anchorId, anchor.measurableFrame(in: window) != nil else {
      throw EmojisPopupError(
        .anchorNotMeasurable,
        description: "The anchor view has no visible frame in its window"
      )
    }
    guard ReactionPopupOverlayView.availableBounds(in: window, params: params) != nil else {
      throw EmojisPopupError(
        .invalidParams,
        description: "The padded safe area must fit at least one reaction"
      )
    }

    let id = UUID()
    let overlay = ReactionPopupOverlayView(
      params: params,
      anchor: anchor,
      onAction: { [weak self] action in
        guard let self, self.active?.id == id, self.active?.overlay.isDragging == false else { return }
        self.finish(action: action)
      },
      onHostLost: { [weak self] in
        guard let self, self.active?.id == id else { return }
        self.finish(animated: false)
      }
    )
    if case .imperative = completion {
      overlay.enableTapMode()
    }
    overlay.frame = window.bounds
    overlay.autoresizingMask = [.flexibleWidth, .flexibleHeight]

    finish(animated: false)
    active = Session(id: id, overlay: overlay, completion: completion)
    window.addSubview(overlay)
    if params.haptics.onOpen {
      UIImpactFeedbackGenerator(style: .light).impactOccurred(intensity: 0.75)
    }
    overlay.present()
    return id
  }

  func updateDragPosition(_ id: UUID, windowPoint: CGPoint) {
    guard let active, active.id == id, active.overlay.isDragging else { return }
    _ = active.overlay.trayView.updateHover(at: windowPoint)
  }

  func endDrag(_ id: UUID, windowPoint: CGPoint) {
    guard let active, active.id == id, active.overlay.isDragging else { return }
    let overlay = active.overlay
    if let action = overlay.trayView.updateHover(at: windowPoint) {
      finish(action: action)
    } else if overlay.params.dismissOnDragOut {
      dismiss()
    } else {
      overlay.trayView.clearHover()
      overlay.enableTapMode()
    }
  }

  func cancelDrag(_ id: UUID) {
    guard active?.id == id else { return }
    dismiss()
  }

  func dismiss() {
    finish()
  }

  func anchorWillRebind(_ anchor: ReactionPopupAnchorView) {
    guard active?.overlay.anchor === anchor else { return }
    finish(animated: false)
  }

  func anchorDidDetach(_ anchor: ReactionPopupAnchorView) {
    guard let session = active, session.overlay.anchor === anchor else { return }
    // UIKit can remove and reinsert a row in one update. Keep its event dispatcher
    // alive until the move completes, then close only the original presentation.
    DispatchQueue.main.async { [weak self] in
      guard self?.active?.id == session.id, anchor.window !== session.overlay.window else { return }
      self?.finish(animated: false)
    }
  }

  private func finish(animated: Bool = true, action: Action? = nil) {
    guard let session = active else { return }
    active = nil

    let haptics = session.overlay.params.haptics
    let result: [String: Any]
    switch action {
    case .select(let id):
      if haptics.onSelect {
        UISelectionFeedbackGenerator().selectionChanged()
      }
      result = ["type": "select", "id": id]
    case .plus:
      if haptics.onPlus {
        UIImpactFeedbackGenerator(style: .soft).impactOccurred(intensity: 0.55)
      }
      result = ["type": "plus"]
    case nil:
      result = ["type": "dismiss"]
    }

    // Drag events fire on release. The imperative promise settles after removal.
    switch session.completion {
    case .drag(let send):
      session.overlay.dismiss(animated: animated)
      send(action)
    case .imperative(let resolve):
      session.overlay.dismiss(animated: animated) { resolve(result) }
    }
  }
}
