import UIKit
import XCTest
@testable import ExpoNativeEmojisPopup

final class ReactionPopupInputTests: XCTestCase {
  @MainActor
  private struct Fixture {
    let presenter = ReactionPopupOverlayPresenter.shared
    let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
    let anchor = ReactionPopupAnchorView(frame: CGRect(x: 120, y: 400, width: 80, height: 40))

    init() {
      ReactionPopupKeyboard.startTracking()
      window.isHidden = false
      anchor.anchorId = "input-row"
      window.addSubview(anchor)
    }

    func close() {
      NotificationCenter.default.post(name: UIResponder.keyboardWillHideNotification, object: nil)
      presenter.dismiss()
      window.subviews.compactMap { $0 as? ReactionPopupOverlayView }.forEach { $0.removeFromSuperview() }
      window.isHidden = true
    }

    func dictionary() -> [String: Any] {
      [
        "anchorId": anchor.anchorId,
        "items": [["id": "one", "emoji": "👍", "emoji_name": "Like"]],
        "animation": ["openDurationMs": 0]
      ]
    }

    func params(_ overrides: [String: Any] = [:]) throws -> ReactionPopupShowParams {
      try ReactionPopupShowParams(dictionary: dictionary().merging(overrides) { _, value in value })
    }

    func overlay() throws -> ReactionPopupOverlayView {
      try XCTUnwrap(window.subviews.last as? ReactionPopupOverlayView)
    }
  }

  @MainActor
  private func spinRunLoop(_ seconds: TimeInterval) {
    RunLoop.current.run(until: Date(timeIntervalSinceNow: seconds))
  }

  @MainActor
  private func waitForOpen(_ overlay: ReactionPopupOverlayView) {
    func animating(_ view: UIView) -> Bool {
      !(view.layer.animationKeys() ?? []).isEmpty || view.subviews.contains(where: animating)
    }
    let deadline = Date().addingTimeInterval(5)
    while (!overlay.hasOpened || animating(overlay)) && Date() < deadline {
      spinRunLoop(0.02)
    }
    XCTAssertTrue(overlay.hasOpened)
  }

  @MainActor
  func testEscapeAlwaysDismissesAndReturnsVoiceOverFocusToTheAnchor() throws {
    let f = Fixture()
    defer { f.close() }
    var posts: [(UIAccessibility.Notification, AnyObject?)] = []
    let announce = ReactionPopupOverlayView.announce
    ReactionPopupOverlayView.announce = { posts.append(($0, $1 as AnyObject?)) }
    defer { ReactionPopupOverlayView.announce = announce }

    var results: [String] = []
    try f.presenter.show(params: f.params(["dismissOnBackdropPress": false])) {
      results.append($0["type"] as? String ?? "")
    }
    let overlay = try f.overlay()
    XCTAssertTrue(overlay.isFirstResponder)
    let escape = try XCTUnwrap(overlay.keyCommands?.first { $0.input == UIKeyCommand.inputEscape })
    XCTAssertTrue(escape.modifierFlags.isEmpty)
    XCTAssertTrue(escape.wantsPriorityOverSystemBehavior)
    overlay.perform(escape.action)
    XCTAssertTrue(overlay.isClosing)
    XCTAssertFalse(overlay.isFirstResponder)
    XCTAssertFalse(overlay.accessibilityPerformEscape())
    overlay.removeFromSuperview()
    XCTAssertEqual(results, ["dismiss"])
    XCTAssertEqual(posts.last?.0, .screenChanged)
    XCTAssertTrue(posts.last?.1 === f.anchor)

    var events: [ReactionPopupContentView.Action?] = []
    _ = try f.presenter.showForDrag(params: f.params(), from: f.anchor) { events.append($0) }
    let drag = try f.overlay()
    XCTAssertTrue(drag.isDragging)
    XCTAssertTrue(drag.accessibilityPerformEscape())
    XCTAssertEqual(events, [nil])
    drag.removeFromSuperview()
    XCTAssertTrue(posts.last?.1 === f.anchor)
  }

  @MainActor
  func testReplacingAPopupDoesNotMoveFocusOutOfTheNewOne() throws {
    let f = Fixture()
    defer { f.close() }
    var posts: [AnyObject?] = []
    let announce = ReactionPopupOverlayView.announce
    ReactionPopupOverlayView.announce = { posts.append($1 as AnyObject?) }
    defer { ReactionPopupOverlayView.announce = announce }

    try f.presenter.show(params: f.params()) { _ in }
    let first = try f.overlay()
    f.presenter.dismiss()
    try f.presenter.show(params: f.params()) { _ in }
    posts.removeAll()
    first.removeFromSuperview()
    XCTAssertTrue(posts.isEmpty)
  }

  @MainActor
  func testFocusedTextInputKeepsTheKeyboard() throws {
    let f = Fixture()
    defer { f.close() }
    f.window.makeKeyAndVisible()
    let field = UITextField(frame: CGRect(x: 0, y: 100, width: 200, height: 40))
    f.window.addSubview(field)
    XCTAssertTrue(field.becomeFirstResponder())
    try f.presenter.show(params: f.params()) { _ in }
    XCTAssertTrue(field.isFirstResponder)
    XCTAssertFalse(try f.overlay().isFirstResponder)
    field.removeFromSuperview()
  }

  @MainActor
  func testTrayAvoidsADockedKeyboard() throws {
    let f = Fixture()
    defer { f.close() }
    f.anchor.frame.origin.y = 470
    try f.presenter.show(params: f.params(["preferredPlacement": "below"])) { _ in }
    let overlay = try f.overlay()
    let tray = overlay.trayView
    XCTAssertEqual(tray.frame.minY, f.anchor.frame.maxY + 8)

    let keyboard = CGRect(x: 0, y: 544, width: 390, height: 300)
    NotificationCenter.default.post(
      name: UIResponder.keyboardWillChangeFrameNotification, object: nil,
      userInfo: [UIResponder.keyboardFrameEndUserInfoKey: NSValue(cgRect: keyboard)]
    )
    overlay.checkHost(nil)
    XCTAssertEqual(tray.frame.maxY, f.anchor.frame.minY - 8)
    XCTAssertLessThanOrEqual(tray.frame.maxY, keyboard.minY - 12)

    NotificationCenter.default.post(name: UIResponder.keyboardWillHideNotification, object: nil)
    overlay.checkHost(nil)
    XCTAssertEqual(tray.frame.minY, f.anchor.frame.maxY + 8)
  }

  @MainActor
  func testAnchorAlphaIsCheckedOnlyWhenOpening() throws {
    let f = Fixture()
    defer { f.close() }
    let row = UIView(frame: f.window.bounds)
    f.window.addSubview(row)
    row.addSubview(f.anchor)
    var results: [String] = []
    try f.presenter.show(params: f.params()) { results.append($0["type"] as? String ?? "") }
    let overlay = try f.overlay()

    row.alpha = 0
    f.anchor.alpha = 0
    overlay.checkHost(nil)
    XCTAssertNotNil(overlay.window)
    XCTAssertTrue(results.isEmpty)

    f.anchor.removeFromSuperview()
    overlay.checkHost(nil)
    XCTAssertNil(overlay.window)
    XCTAssertEqual(results, ["dismiss"])

    row.addSubview(f.anchor)
    XCTAssertThrowsError(try f.presenter.show(params: f.params()) { _ in }) {
      XCTAssertEqual(($0 as? EmojisPopupError)?.code, "ANCHOR_NOT_MEASURABLE")
    }
    XCTAssertThrowsError(try f.presenter.showForDrag(params: f.params(), from: f.anchor) { _ in }) {
      XCTAssertEqual(($0 as? EmojisPopupError)?.code, "ANCHOR_NOT_MEASURABLE")
    }
  }

  @MainActor
  func testShowUsesTheNewestShowableCopyOfAnAnchorId() throws {
    let f = Fixture()
    defer { f.close() }
    let screen = UIView(frame: f.window.bounds)
    screen.isHidden = true
    f.window.addSubview(screen)
    let copy = ReactionPopupAnchorView(frame: CGRect(x: 20, y: 200, width: 40, height: 40))
    copy.anchorId = f.anchor.anchorId
    screen.addSubview(copy)

    XCTAssertTrue(ReactionPopupAnchorView.anchorView(for: "input-row") === f.anchor)
    try f.presenter.show(params: f.params()) { _ in }
    XCTAssertTrue(try f.overlay().anchor === f.anchor)
    try f.overlay().removeFromSuperview()

    screen.isHidden = false
    XCTAssertTrue(ReactionPopupAnchorView.anchorView(for: "input-row") === copy)
    screen.isHidden = true
    f.anchor.isHidden = true
    XCTAssertTrue(ReactionPopupAnchorView.anchorView(for: "input-row") === copy)
  }

  @MainActor
  func testRunLoopChecksFollowTheAnchorAndStayIdleWithoutWork() throws {
    let f = Fixture()
    defer { f.close() }
    var results: [String] = []
    try f.presenter.show(params: f.params()) { results.append($0["type"] as? String ?? "") }
    let overlay = try f.overlay()
    spinRunLoop(0.3)

    f.anchor.center.x -= 60
    spinRunLoop(0.05)
    XCTAssertEqual(overlay.trayView.center.x, f.anchor.center.x)

    // Idle starts once the open and entrance animations have finished.
    waitForOpen(overlay)
    // Outside wakes only add checks; periodic work of ours (30 Hz: ~15) shows in every window.
    var quietest = Int.max
    let deadline = Date().addingTimeInterval(5)
    repeat {
      let checks = overlay.hostCheckCount
      spinRunLoop(0.5)
      quietest = min(quietest, overlay.hostCheckCount - checks)
    } while quietest >= 5 && Date() < deadline
    XCTAssertLessThan(quietest, 5)

    f.anchor.removeFromSuperview()
    spinRunLoop(0.05)
    XCTAssertNil(overlay.window)
    XCTAssertEqual(results, ["dismiss"])
  }

  @MainActor
  func testGesturePropsApplyOnlyTheirFinalValues() throws {
    let f = Fixture()
    defer { f.close() }
    let anchor = f.anchor
    var dismissals = 0
    anchor.onDragDismiss.onEventSent = { _ in dismissals += 1 }
    anchor.pendingGestureMode = "longPressDrag"
    anchor.pendingDragParams = .some(nil)
    anchor.pendingDragParams = .some(f.dictionary())
    anchor.applyGestureProps()
    XCTAssertTrue(anchor.gestureRecognizers?.contains { $0 is UILongPressGestureRecognizer && $0.isEnabled } ?? false)
    XCTAssertNil(anchor.pendingGestureMode)
    XCTAssertTrue(anchor.pendingDragParams == nil)

    anchor.beginDrag(with: try f.params(), touch: nil)
    let overlay = try f.overlay()
    anchor.pendingGestureMode = "none"
    anchor.pendingGestureMode = "longPressDrag"
    anchor.applyGestureProps()
    XCTAssertNotNil(overlay.window)
    XCTAssertEqual(dismissals, 0)
  }
}
