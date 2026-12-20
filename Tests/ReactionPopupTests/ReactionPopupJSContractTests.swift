import UIKit
import XCTest
@testable import ExpoNativeEmojisPopup

final class ReactionPopupJSContractTests: XCTestCase {
  private let item = ["id": "one", "emoji": "👍", "emoji_name": "Like"]

  private func options(_ overrides: [String: Any] = [:]) -> [String: Any] {
    let base: [String: Any] = ["anchorId": "contract", "items": [item], "animation": ["openDurationMs": 0]]
    return base.merging(overrides) { _, value in value }
  }

  func testHoverHapticIsOptIn() throws {
    XCTAssertFalse(try ReactionPopupShowParams(dictionary: options()).haptics.onHover)
    XCTAssertFalse(try ReactionPopupShowParams(dictionary: options(["haptics": ["onSelect": true]])).haptics.onHover)
    XCTAssertTrue(try ReactionPopupShowParams(dictionary: options(["haptics": ["onHover": true]])).haptics.onHover)
    XCTAssertThrowsError(try ReactionPopupShowParams(dictionary: options(["haptics": ["onHover": 1]]))) {
      XCTAssertEqual(($0 as? EmojisPopupError)?.code, "INVALID_PARAMS")
    }
  }

  @MainActor
  func testInvalidDragParamsAreReportedOnceAndDisableLongPress() throws {
    let anchor = ReactionPopupAnchorView(frame: CGRect(x: 0, y: 0, width: 80, height: 40))
    var errors: [[String: Any]] = []
    anchor.onDragParamsError.onEventSent = { errors.append($0) }
    anchor.gestureMode = "longPressDrag"
    let press = try XCTUnwrap(anchor.gestureRecognizers?.first { $0 is UILongPressGestureRecognizer })

    anchor.updateDragParams(options())
    XCTAssertTrue(press.isEnabled)
    XCTAssertTrue(errors.isEmpty)

    anchor.updateDragParams(options(["items": []]))
    XCTAssertFalse(press.isEnabled)
    XCTAssertEqual(errors.count, 1)
    XCTAssertEqual(errors.first?["code"] as? String, "EMPTY_ITEMS")
    XCTAssertEqual(errors.first?["message"] as? String, "items must contain at least one reaction")

    anchor.updateDragParams(options(["items": []]))
    XCTAssertEqual(errors.count, 1)

    anchor.updateDragParams(options(["haptics": ["onHover": "yes"]]))
    XCTAssertEqual(errors.count, 2)
    XCTAssertEqual(errors.last?["code"] as? String, "INVALID_PARAMS")
    XCTAssertEqual(errors.last?["message"] as? String, "haptics.onHover must be a boolean")

    anchor.updateDragParams(options())
    XCTAssertTrue(press.isEnabled)
    anchor.updateDragParams(options())
    XCTAssertTrue(press.isEnabled)
    anchor.updateDragParams(nil)
    XCTAssertFalse(press.isEnabled)
    XCTAssertEqual(errors.count, 2)
  }

  @MainActor
  func testEqualDragParamsKeepTheParsedOptions() throws {
    let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
    window.isHidden = false
    defer {
      window.subviews.compactMap { $0 as? ReactionPopupOverlayView }.forEach { $0.removeFromSuperview() }
      window.isHidden = true
    }
    let anchor = ReactionPopupAnchorView(frame: CGRect(x: 120, y: 400, width: 80, height: 40))
    anchor.anchorId = "contract"
    window.addSubview(anchor)
    var dismissals = 0
    anchor.onDragDismiss.onEventSent = { _ in dismissals += 1 }
    anchor.gestureMode = "longPressDrag"
    anchor.updateDragParams(options())
    anchor.beginDrag(with: try ReactionPopupShowParams(dictionary: options()), touch: nil)
    let overlay = try XCTUnwrap(window.subviews.last as? ReactionPopupOverlayView)
    anchor.updateDragParams(options())
    XCTAssertTrue(overlay.isDragging)
    XCTAssertEqual(dismissals, 0)
    anchor.updateDragParams(nil)
    XCTAssertEqual(dismissals, 1)
  }

  @MainActor
  func testImperativeOpenIsReportedOnlyAfterPresentation() async {
    let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
    window.isHidden = false
    let anchor = ReactionPopupAnchorView(frame: CGRect(x: 120, y: 400, width: 80, height: 40))
    anchor.anchorId = "contract"
    window.addSubview(anchor)
    defer {
      window.subviews.compactMap { $0 as? ReactionPopupOverlayView }.forEach { $0.removeFromSuperview() }
      window.isHidden = true
    }
    let opened = expectation(description: "Open follows presentation")
    let rejected = expectation(description: "A missing anchor rejects")
    let valid = options()
    let missing = options(["anchorId": "missing"])
    ReactionPopupRequests.queue.async {
      ReactionPopupRequests.show(valid, resolve: { _ in }, reject: { XCTFail("\($0)") }, opened: {
        XCTAssertTrue(window.subviews.contains { $0 is ReactionPopupOverlayView })
        opened.fulfill()
      })
      ReactionPopupRequests.show(missing, resolve: { _ in XCTFail("Missing anchor resolved") }, reject: {
        XCTAssertEqual(($0 as? EmojisPopupError)?.code, "ANCHOR_NOT_FOUND")
        rejected.fulfill()
      }, opened: {
        XCTFail("A rejected request reported open")
      })
    }
    await fulfillment(of: [opened, rejected], timeout: 2, enforceOrder: true)
  }
}
