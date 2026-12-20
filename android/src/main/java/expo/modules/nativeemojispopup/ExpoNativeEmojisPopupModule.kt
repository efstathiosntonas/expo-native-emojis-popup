package expo.modules.nativeemojispopup

import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

class ExpoNativeEmojisPopupModule : Module() {
  override fun definition() =
    ModuleDefinition {
      Name("ExpoNativeEmojisPopup")

      Events("onOpen")

      AsyncFunction("show") Coroutine { params: Map<String, Any?>, requestId: String? ->
        val showParams = ReactionPopupShowParams.fromMap(params)
        ReactionPopupPresenter.show({ appContext.currentActivity }, showParams) {
          requestId?.let { sendEvent("onOpen", mapOf("requestId" to it)) }
        }
      }

      AsyncFunction("dismiss") Coroutine { ->
        ReactionPopupPresenter.dismiss()
      }
    }
}
