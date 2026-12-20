open class Exception: Error, CustomStringConvertible, @unchecked Sendable {
  public let code: String
  public let description: String
  public var reason: String { description }

  public init(name: String, description: String, code: String) {
    self.code = code
    self.description = description
  }
}
