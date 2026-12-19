import UIKit

// Keep UIKit tests independent of the React Native runtime and its bridge.
public typealias ExpoView = UIView

public final class EventDispatcher {
  public var onEventSent: (([String: Any]) -> Void)?

  public init() {}

  public func callAsFunction(_ payload: [String: Any] = [:]) {
    onEventSent?(payload)
  }
}
