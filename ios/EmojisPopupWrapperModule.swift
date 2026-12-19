import ExpoModulesCore

public class EmojisPopupWrapperModule: Module {
  public func definition() -> ModuleDefinition {
    Name("EmojisPopupWrapper")

    View(ReactionPopupAnchorView.self) {
      Events([
        "onDragSelect",
        "onDragPlus",
        "onDragDismiss",
        "onDragParamsError",
        "onTap"
      ])

      Prop("anchorId") { (view: ReactionPopupAnchorView, anchorId: String) in
        view.anchorId = anchorId
      }

      Prop("gestureMode") { (view: ReactionPopupAnchorView, mode: String) in
        view.pendingGestureProps.append(.mode(mode))
      }

      Prop("dragParams") { (view: ReactionPopupAnchorView, params: [String: Any]?) in
        view.pendingGestureProps.append(.params(params))
      }

      OnViewDidUpdateProps { (view: ReactionPopupAnchorView) in
        view.applyGestureProps()
      }
    }
  }
}
