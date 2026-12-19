import UIKit
import XCTest
@testable import ExpoNativeEmojisPopup

final class ReactionPopupPresenterTests: XCTestCase {
  private final class Window: UIWindow {
    var insets = UIEdgeInsets.zero
    override var safeAreaInsets: UIEdgeInsets { insets }
  }

  @MainActor
  private struct Fixture {
    let presenter = ReactionPopupOverlayPresenter.shared
    let window = Window(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
    let anchor = ReactionPopupAnchorView(frame: CGRect(x: 120, y: 400, width: 80, height: 40))

    init() {
      window.isHidden = false
      anchor.anchorId = " row "
      window.addSubview(anchor)
    }

    func close() {
      window.subviews.compactMap { $0 as? ReactionPopupOverlayView }.forEach { $0.removeFromSuperview() }
      window.isHidden = true
    }

    func dictionary(_ id: String = "one") -> [String: Any] {
      [
        "anchorId": anchor.anchorId,
        "items": [["id": id, "emoji": "👍", "emoji_name": "Like"]],
        "animation": ["openDurationMs": 0]
      ]
    }

    func params(_ id: String = "one", overrides: [String: Any] = [:]) throws -> ReactionPopupShowParams {
      try ReactionPopupShowParams(dictionary: dictionary(id).merging(overrides) { _, value in value })
    }

    func overlay() throws -> ReactionPopupOverlayView {
      try XCTUnwrap(window.subviews.last as? ReactionPopupOverlayView)
    }

    func button() throws -> UIButton {
      let tray = try overlay().trayView
      return try XCTUnwrap(tray.subviews.flatMap(\.subviews).flatMap(\.subviews).first { $0 is UIButton } as? UIButton)
    }
  }

  @MainActor
  func testOldDragCannotHoverEndConvertOrCancelTheNextPopup() throws {
    let f = Fixture()
    defer { f.close() }
    var events: [ReactionPopupContentView.Action?] = []
    let old = try f.presenter.showForDrag(params: f.params(), from: f.anchor) { events.append($0) }
    var results: [[String: Any]] = []
    try f.presenter.show(params: f.params("two")) { results.append($0) }
    let overlay = try f.overlay()
    let center = overlay.trayView.center

    f.presenter.updateDragPosition(old, windowPoint: center)
    XCTAssertNil(overlay.trayView.hoveredAction)
    f.presenter.endDrag(old, windowPoint: center)
    f.presenter.endDrag(old, windowPoint: .zero)
    f.presenter.cancelDrag(old)
    XCTAssertEqual(events, [nil])
    XCTAssertTrue(results.isEmpty)
    XCTAssertTrue(try f.button().accessibilityActivate())
    overlay.removeFromSuperview()
    XCTAssertEqual(results.count, 1)
    XCTAssertEqual(results.first?["id"] as? String, "two")
    XCTAssertEqual(events, [nil])
  }

  @MainActor
  func testStaleAccessibleButtonAndInterruptedDismissalCannotResolveReplacement() throws {
    let f = Fixture()
    defer { f.close() }
    var first: [String] = []
    var second: [String] = []
    try f.presenter.show(params: f.params()) { first.append($0["type"] as? String ?? "") }
    let old = try f.overlay()
    let oldButton = try f.button()
    f.presenter.dismiss()
    try f.presenter.show(params: f.params("second")) { second.append($0["type"] as? String ?? "") }
    XCTAssertFalse(oldButton.accessibilityActivate())
    oldButton.sendActions(for: .touchUpInside)
    old.removeFromSuperview()
    XCTAssertEqual(first, ["dismiss"])
    XCTAssertTrue(second.isEmpty)
    try f.overlay().removeFromSuperview()
    f.presenter.dismiss()
    XCTAssertEqual(second, ["dismiss"])
  }

  @MainActor
  func testConvertedDragHonorsDisabledBackdropAndDismissesOnce() throws {
    let f = Fixture()
    defer { f.close() }
    let params = try f.params(overrides: ["dismissOnBackdropPress": false])
    var events: [ReactionPopupContentView.Action?] = []
    let id = try f.presenter.showForDrag(params: params, from: f.anchor) { events.append($0) }
    let overlay = try f.overlay()
    f.presenter.endDrag(id, windowPoint: .zero)
    XCTAssertFalse(overlay.isDragging)
    let backdrop = try XCTUnwrap(overlay.subviews.first as? UIButton)
    XCTAssertFalse(backdrop.isUserInteractionEnabled)
    XCTAssertFalse(backdrop.isAccessibilityElement)
    backdrop.sendActions(for: .touchUpInside)
    XCTAssertTrue(events.isEmpty)
    f.presenter.dismiss()
    overlay.removeFromSuperview()
    XCTAssertEqual(events, [nil])
  }

  @MainActor
  func testConvertedDragFollowsItsAnchorThroughTemporaryDetachAndClosesOnRemoval() async throws {
    let f = Fixture()
    defer { f.close() }
    var events: [ReactionPopupContentView.Action?] = []
    let id = try f.presenter.showForDrag(params: f.params(), from: f.anchor) { events.append($0) }
    f.presenter.endDrag(id, windowPoint: .zero)
    f.anchor.removeFromSuperview()
    f.window.insertSubview(f.anchor, at: 0)
    await nextMainQueueTurn()
    XCTAssertTrue(events.isEmpty)
    let overlay = try f.overlay()
    f.anchor.removeFromSuperview()
    await nextMainQueueTurn()
    XCTAssertEqual(events, [nil])
    XCTAssertNil(overlay.superview)
  }

  @MainActor
  private func nextMainQueueTurn() async {
    await withCheckedContinuation { continuation in
      DispatchQueue.main.async { continuation.resume() }
    }
  }

  @MainActor
  func testRebindingTheOriginalRowClosesConvertedDragEvenWithDuplicateIDs() throws {
    let f = Fixture()
    defer { f.close() }
    let duplicate = ReactionPopupAnchorView(frame: CGRect(x: 20, y: 200, width: 40, height: 40))
    duplicate.anchorId = f.anchor.anchorId
    f.window.addSubview(duplicate)
    XCTAssertTrue(ReactionPopupAnchorView.anchorView(for: " row ") === duplicate)
    XCTAssertNil(ReactionPopupAnchorView.anchorView(for: "row"))
    var events: [ReactionPopupContentView.Action?] = []
    let id = try f.presenter.showForDrag(params: f.params(), from: f.anchor) { events.append($0) }
    let overlay = try f.overlay()
    XCTAssertEqual(overlay.trayView.center.x, f.anchor.center.x)
    f.presenter.endDrag(id, windowPoint: .zero)
    duplicate.removeFromSuperview()
    XCTAssertTrue(ReactionPopupAnchorView.anchorView(for: " row ") === f.anchor)
    XCTAssertTrue(events.isEmpty)
    f.anchor.anchorId = "other"
    XCTAssertEqual(events, [nil])
    XCTAssertNil(overlay.window)
  }

  @MainActor
  func testInvalidatingParamsOrDisablingModeEndsOnlyTheOwningGesture() throws {
    let f = Fixture()
    defer { f.close() }
    let anchor = f.anchor
    var dismissals = 0
    anchor.onDragDismiss.onEventSent = { _ in dismissals += 1 }
    anchor.gestureMode = "longPressDrag"
    let gestures = try XCTUnwrap(anchor.gestureRecognizers)
    XCTAssertTrue(gestures.contains { $0 is UITapGestureRecognizer && !$0.cancelsTouchesInView })
    for invalid in [nil, ["items": []] as [String: Any]?] {
      anchor.updateDragParams(f.dictionary())
      anchor.beginDrag(with: try f.params(), touch: nil)
      let overlay = try f.overlay()
      anchor.updateDragParams(f.dictionary("changed"))
      XCTAssertEqual(overlay.params.items.first?.id, "one")
      anchor.updateDragParams(invalid)
      XCTAssertFalse(overlay.trayView.isUserInteractionEnabled)
      overlay.removeFromSuperview()
    }
    XCTAssertEqual(dismissals, 2)
    anchor.updateDragParams(f.dictionary())
    anchor.beginDrag(with: try f.params(), touch: nil)
    anchor.gestureMode = "none"
    XCTAssertEqual(dismissals, 3)
    XCTAssertFalse(anchor.gestureRecognizers?.contains { $0 is UILongPressGestureRecognizer } ?? false)
  }

  @MainActor
  func testDragCanSelectAnItemNamedLikeTheFormerPlusSentinel() throws {
    let f = Fixture()
    defer { f.close() }
    var events: [ReactionPopupContentView.Action?] = []
    let id = try f.presenter.showForDrag(params: f.params("__plus__"), from: f.anchor) { events.append($0) }
    let overlay = try f.overlay()
    f.presenter.endDrag(id, windowPoint: overlay.trayView.center)
    f.presenter.cancelDrag(id)
    XCTAssertEqual(events, [.select("__plus__")])
  }

  @MainActor
  func testClippingAncestorsAndZeroSizedWrapperDescendants() throws {
    let f = Fixture()
    defer { f.close() }
    let clip = UIView(frame: CGRect(x: 100, y: 100, width: 100, height: 70))
    clip.clipsToBounds = true
    f.window.addSubview(clip)
    clip.addSubview(f.anchor)
    XCTAssertNil(f.anchor.measurableFrame(in: f.window))
    XCTAssertThrowsError(try f.presenter.show(params: f.params()) { _ in }) {
      XCTAssertEqual(($0 as? EmojisPopupError)?.code, "ANCHOR_NOT_MEASURABLE")
    }
    f.anchor.frame = CGRect(x: 60, y: 50, width: 80, height: 40)
    let visible = CGRect(x: 160, y: 150, width: 40, height: 20)
    XCTAssertEqual(f.anchor.measurableFrame(in: f.window), visible)
    f.anchor.frame = .zero
    f.anchor.addSubview(UIView(frame: CGRect(x: 60, y: 50, width: 80, height: 40)))
    XCTAssertEqual(f.anchor.measurableFrame(in: f.window), visible)
    clip.isHidden = true
    XCTAssertNil(f.anchor.measurableFrame(in: f.window))
  }

  @MainActor
  func testSafeCenteringReflowAndUnusableReplacement() throws {
    let f = Fixture()
    defer { f.close() }
    f.window.insets = UIEdgeInsets(top: 30, left: 10, bottom: 60, right: 70)
    var events: [String] = []
    let items = (1...12).map { ["id": String($0), "emoji": "👍", "emoji_name": "Item \($0)"] }
    let params = try f.params(overrides: ["items": items, "centerOnScreen": true])
    try f.presenter.show(params: params) { events.append($0["type"] as? String ?? "") }
    let overlay = try f.overlay()
    let tray = overlay.trayView
    let area = f.window.bounds.inset(by: f.window.insets).insetBy(dx: 12, dy: 12)
    XCTAssertEqual(tray.center.y, area.midY)
    XCTAssertEqual(tray.frame.minX, area.minX)
    XCTAssertEqual(tray.frame.maxX, area.maxX)
    XCTAssertThrowsError(try f.presenter.show(params: f.params(overrides: ["edgePadding": 196])) { _ in }) {
      XCTAssertEqual(($0 as? EmojisPopupError)?.code, "INVALID_PARAMS")
    }
    XCTAssertTrue(try f.overlay() === overlay)
    XCTAssertTrue(events.isEmpty)
    f.window.bounds.size.height -= 180
    overlay.setNeedsLayout()
    overlay.layoutIfNeeded()
    XCTAssertEqual(tray.center.y, area.midY - 90)
    try f.presenter.show(params: f.params()) { _ in }
    XCTAssertEqual(events, ["dismiss"])
    let next = try f.overlay()
    f.anchor.frame.origin = CGPoint(x: 75, y: 60)
    next.setNeedsLayout()
    next.layoutIfNeeded()
    XCTAssertEqual(next.trayView.center.x, f.anchor.center.x)
    XCTAssertEqual(next.trayView.frame.minY, f.anchor.frame.maxY + 8)
  }
}
