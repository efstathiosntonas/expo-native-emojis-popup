package expo.modules.nativeemojispopup

import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

class EmojisPopupWrapperModule : Module() {
  override fun definition() =
    ModuleDefinition {
      Name("EmojisPopupWrapper")

      View(EmojisPopupWrapper::class) {
        Events(arrayOf("onDragSelect", "onDragPlus", "onDragDismiss", "onDragParamsError", "onTap"))

        Prop("anchorId") { view: EmojisPopupWrapper, anchorId: String ->
          view.anchorId = anchorId
        }

        Prop("gestureMode") { view: EmojisPopupWrapper, mode: String ->
          view.gestureProps.mode = mode
        }

        Prop("dragParams") { view: EmojisPopupWrapper, params: Map<String, Any?>? ->
          view.gestureProps.updateDragParams(params)
        }

        OnViewDidUpdateProps { view: EmojisPopupWrapper ->
          view.onViewDidUpdateProps()
        }
      }
    }
}
