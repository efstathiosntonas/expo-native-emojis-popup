import ExpoModulesCore

public class ExpoNativeEmojisPopupModule: Module {
  public func definition() -> ModuleDefinition {
    Name("ExpoNativeEmojisPopup")

    // Register requests in JS call order. Resolving the show promise later
    // leaves the same serial queue free to handle an immediate dismiss.
    AsyncFunction("show") { (params: [String: Any], promise: Promise) in
      MainActor.assumeIsolated {
        do {
          let showParams = try ReactionPopupShowParams(dictionary: params)
          try ReactionPopupOverlayPresenter.shared.show(params: showParams) { promise.resolve($0) }
        } catch {
          promise.reject(error)
        }
      }
    }.runOnQueue(.main)

    AsyncFunction("dismiss") {
      MainActor.assumeIsolated {
        ReactionPopupOverlayPresenter.shared.dismiss()
      }
    }.runOnQueue(.main)
  }
}
