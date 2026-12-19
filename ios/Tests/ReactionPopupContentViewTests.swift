import UIKit
import XCTest
@testable import ExpoNativeEmojisPopup

final class ReactionPopupContentViewTests: XCTestCase {
  @MainActor
  private struct Tray {
    let window: UIWindow
    let view: ReactionPopupContentView
    let scroll: UIScrollView

    init() throws {
      let params = try ReactionPopupShowParams(dictionary: [
        "anchorId": "test",
        "items": (1...8).map { ["id": String($0), "emoji": "👍", "emoji_name": "Item \($0)"] },
        "style": ["gap": 0, "itemSize": 42, "hoverScale": 2, "hoverTranslationY": 14],
        "animation": ["itemStaggerMs": 250],
        "plusEnabled": true
      ])
      window = UIWindow()
      view = ReactionPopupContentView(params: params) { _ in }
      view.frame = CGRect(x: 0, y: 200, width: 260, height: 62)
      window.addSubview(view)
      view.layoutIfNeeded()
      scroll = try XCTUnwrap(view.subviews.flatMap(\.subviews).compactMap { $0 as? UIScrollView }.first)
    }

    func item(_ number: Int) throws -> UIButton {
      try XCTUnwrap(scroll.subviews.first { $0.accessibilityIdentifier == "Item \(number)" } as? UIButton)
    }

    func hover(_ button: UIButton) -> String? {
      view.updateHover(at: scroll.convert(button.center, to: window))
    }
  }

  @MainActor
  func testLabelTracksScrollingWithoutChangingHover() throws {
    let tray = try Tray()
    let item = try tray.item(5)
    tray.scroll.contentOffset.x = 70
    XCTAssertEqual(tray.hover(item), "5")
    let label = try XCTUnwrap(tray.view.subviews.first { $0.subviews.contains { $0 is UILabel } })
    XCTAssertEqual(label.alpha, 1)
    XCTAssertEqual(label.center.x, item.center.x - 70, accuracy: 0.01)

    tray.scroll.contentOffset.x += 10
    XCTAssertEqual(label.center.x, item.center.x - 80, accuracy: 0.01)
    XCTAssertEqual(tray.view.hoveredItemId, "5")
  }

  @MainActor
  func testEarlyHoverRevealsOnlyVisitedItemsAndSurvivesEntrance() throws {
    let tray = try Tray()
    tray.view.prepareForPresentation(reduceMotion: false)
    let first = try tray.item(2)
    let current = try tray.item(3)
    XCTAssertEqual(tray.hover(first), "2")
    XCTAssertEqual(tray.hover(current), "3")
    XCTAssertEqual(first.alpha, 1)
    XCTAssertEqual(current.alpha, 1)
    XCTAssertEqual(try tray.item(4).alpha, 0)

    tray.view.animateEntrance(reduceMotion: false)
    XCTAssertEqual(current.layer.transform.m11, 2, accuracy: 0.001)
    XCTAssertEqual(current.layer.transform.m42, -14, accuracy: 0.001)
    XCTAssertTrue(CATransform3DIsIdentity(first.layer.transform))
  }

  @MainActor
  func testHoverDuringStaggerCancelsOnlyThatButtonsFade() throws {
    func changesOpacity(_ animation: CAAnimation) -> Bool {
      if let group = animation as? CAAnimationGroup {
        return group.animations?.contains(where: changesOpacity) == true
      }
      return (animation as? CAPropertyAnimation)?.keyPath == "opacity"
    }

    func hasFade(_ layer: CALayer) -> Bool {
      (layer.animationKeys() ?? []).compactMap { layer.animation(forKey: $0) }.contains(where: changesOpacity)
    }

    let tray = try Tray()
    let button = try tray.item(3)
    let neighbor = try tray.item(4)
    tray.view.prepareForPresentation(reduceMotion: false)
    tray.view.animateEntrance(reduceMotion: false)
    XCTAssertTrue(hasFade(button.layer))
    XCTAssertEqual(tray.hover(button), "3")
    XCTAssertEqual(button.alpha, 1)
    XCTAssertFalse(hasFade(button.layer))
    XCTAssertTrue(hasFade(neighbor.layer))
  }

  @MainActor
  func testRelayoutPreservesRestingSizeAndHitTarget() throws {
    let tray = try Tray()
    let button = try tray.item(4)
    let center = button.center
    XCTAssertEqual(tray.hover(button), "4")
    tray.view.bounds.size.width += 20
    tray.view.layoutIfNeeded()
    tray.view.clearHover()
    XCTAssertEqual(button.bounds.size, CGSize(width: 42, height: 42))
    XCTAssertEqual(button.center, center)
    XCTAssertEqual(tray.view.updateHover(at: tray.scroll.convert(center, to: tray.window)), "4")
  }

  @MainActor
  func testOnlyHoveredButtonDrawsAboveNeighbors() throws {
    let tray = try Tray()
    let first = try tray.item(3)
    let next = try tray.item(4)
    XCTAssertEqual(tray.hover(first), "3")
    XCTAssertGreaterThan(first.layer.zPosition, next.layer.zPosition)
    XCTAssertEqual(tray.hover(next), "4")
    XCTAssertGreaterThan(next.layer.zPosition, first.layer.zPosition)
    tray.view.clearHover()
    XCTAssertEqual(next.layer.zPosition, first.layer.zPosition)
  }
}
