import ExpoModulesCore

public class ExpoNativeEmojisPopupModule: Module {
  public func definition() -> ModuleDefinition {
    Name("ExpoNativeEmojisPopup")

    AsyncFunction("show") { (params: [String: Any], promise: Promise) in
      ReactionPopupRequests.show(params, resolve: promise.resolve, reject: promise.reject)
    }.runOnQueue(ReactionPopupRequests.queue)

    AsyncFunction("dismiss") { (promise: Promise) in
      ReactionPopupRequests.dismiss { promise.resolve() }
    }.runOnQueue(ReactionPopupRequests.queue)
  }
}
