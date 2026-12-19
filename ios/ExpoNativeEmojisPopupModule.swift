import ExpoModulesCore

public class ExpoNativeEmojisPopupModule: Module {
  public func definition() -> ModuleDefinition {
    Name("ExpoNativeEmojisPopup")

    Events("onOpen")

    OnCreate {
      DispatchQueue.main.async {
        ReactionPopupKeyboard.startTracking()
      }
    }

    AsyncFunction("show") { (options: [String: Any], requestId: String?, promise: Promise) in
      MainActor.assumeIsolated {
        do {
          try ReactionPopupOverlayPresenter.shared.show(options: options, opened: { [weak self] in
            guard let requestId else { return }
            self?.sendEvent("onOpen", ["requestId": requestId])
          }) { promise.resolve($0) }
        } catch {
          promise.reject(error)
        }
      }
    }.runOnQueue(.main)

    AsyncFunction("dismiss") { (promise: Promise) in
      MainActor.assumeIsolated {
        ReactionPopupOverlayPresenter.shared.dismiss()
        promise.resolve()
      }
    }.runOnQueue(.main)
  }
}
