// The style parser subclasses Expo's exception type. UIKit tests need only its initializer.
open class Exception: Error, @unchecked Sendable {
  public init(name: String, description: String, code: String) {}
}
