import UIKit

@MainActor
final class ReactionPopupKeyboard {
  static let shared = ReactionPopupKeyboard()
  private var screenFrame = CGRect.null

  private init() {
    let center = NotificationCenter.default
    center.addObserver(
      forName: UIResponder.keyboardWillChangeFrameNotification, object: nil, queue: .main
    ) { note in
      let frame = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue
      MainActor.assumeIsolated { ReactionPopupKeyboard.shared.screenFrame = frame ?? .null }
    }
    center.addObserver(
      forName: UIResponder.keyboardWillHideNotification, object: nil, queue: .main
    ) { _ in
      MainActor.assumeIsolated { ReactionPopupKeyboard.shared.screenFrame = .null }
    }
  }

  static func startTracking() {
    _ = shared
  }

  // A docked keyboard's frame in window coordinates; floating keyboards are ignored.
  func frame(in window: UIWindow) -> CGRect? {
    guard !screenFrame.isNull, !screenFrame.isEmpty else { return nil }
    let frame = window.convert(screenFrame, from: window.screen.coordinateSpace).intersection(window.bounds)
    guard !frame.isEmpty, frame.maxY >= window.bounds.maxY - 1 else { return nil }
    return frame
  }
}
