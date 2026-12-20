import Foundation

enum ReactionPopupRequests {
  // Expo delivers both functions here in JS call order. Each request posts
  // one main-queue operation without waiting for the open popup to settle.
  static let queue = DispatchQueue(label: "expo.nativeEmojisPopup.requests", qos: .userInitiated)

  static func show(
    _ options: [String: Any],
    resolve: @escaping @MainActor ([String: Any]) -> Void,
    reject: @escaping @MainActor (Error) -> Void,
    opened: @escaping @MainActor () -> Void = {}
  ) {
    let params = Result { try ReactionPopupShowParams(dictionary: options) }
    DispatchQueue.main.async {
      do {
        try ReactionPopupOverlayPresenter.shared.show(params: params.get()) { resolve($0) }
        opened()
      } catch {
        reject(error)
      }
    }
  }

  static func dismiss(completion: @escaping @MainActor () -> Void) {
    DispatchQueue.main.async {
      ReactionPopupOverlayPresenter.shared.dismiss()
      completion()
    }
  }
}
