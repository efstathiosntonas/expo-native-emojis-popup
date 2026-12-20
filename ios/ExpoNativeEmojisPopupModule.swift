import ExpoModulesCore

public class ExpoNativeEmojisPopupModule: Module {
  public func definition() -> ModuleDefinition {
    Name("ExpoNativeEmojisPopup")

    Events("onOpen")

    AsyncFunction("show") { (params: [String: Any], requestId: String?, promise: Promise) in
      ReactionPopupRequests.show(params, resolve: promise.resolve, reject: promise.reject, opened: { [weak self] in
        guard let requestId else { return }
        self?.sendEvent("onOpen", ["requestId": requestId])
      })
    }.runOnQueue(ReactionPopupRequests.queue)

    AsyncFunction("dismiss") { (promise: Promise) in
      ReactionPopupRequests.dismiss { promise.resolve() }
    }.runOnQueue(ReactionPopupRequests.queue)
  }
}
