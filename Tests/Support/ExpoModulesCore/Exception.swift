open class Exception: Error, @unchecked Sendable {
  public let code: String

  public init(name: String, description: String, code: String) {
    self.code = code
  }
}
