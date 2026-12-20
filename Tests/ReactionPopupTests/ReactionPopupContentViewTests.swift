import UIKit
import XCTest
@testable import ExpoNativeEmojisPopup

final class ReactionPopupContentViewTests: XCTestCase {
  @MainActor
  private struct Tray {
    let window: UIWindow
    let view: ReactionPopupContentView
    let scroll: UIScrollView

    init(
      ids: [String] = (1...8).map(String.init),
      gap: Int = 0,
      width: CGFloat = 260,
      selectedId: String? = nil,
      names: [Int: String] = [:],
      style: [String: Any] = [:],
      layoutDirection: UIUserInterfaceLayoutDirection = .leftToRight,
      onAction: @escaping (ReactionPopupContentView.Action) -> Void = { _ in }
    ) throws {
      var dictionary: [String: Any] = [
        "anchorId": "test",
        "items": ids.enumerated().map {
          ["id": $0.element, "emoji": "👍", "emoji_name": names[$0.offset + 1] ?? "Item \($0.offset + 1)"]
        },
        "style": style.merging(["gap": gap, "itemSize": 42, "hoverScale": 2, "hoverTranslationY": 14]) { $1 },
        "animation": ["itemStaggerMs": 250],
        "plusEnabled": true
      ]
      dictionary["selectedId"] = selectedId
      let params = try ReactionPopupShowParams(dictionary: dictionary)
      window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
      view = ReactionPopupContentView(params: params, layoutDirection: layoutDirection, actionHandler: onAction)
      view.frame = CGRect(x: 0, y: 200, width: width, height: 62)
      window.addSubview(view)
      view.layoutIfNeeded()
      scroll = try XCTUnwrap(view.subviews.flatMap(\.subviews).compactMap { $0 as? UIScrollView }.first)
    }

    func item(_ number: Int) throws -> UIButton {
      try button(named: "Item \(number)")
    }

    // Hovered buttons move out of the scroll view, so search the whole tray.
    var buttons: [UIButton] {
      func collect(_ view: UIView) -> [UIButton] {
        view.subviews.flatMap { ($0 as? UIButton).map { [$0] } ?? collect($0) }
      }
      return collect(view)
    }

    func button(named name: String) throws -> UIButton {
      try XCTUnwrap(buttons.first { $0.accessibilityLabel == name })
    }

    func button(id: String) throws -> UIButton {
      try XCTUnwrap(buttons.first { $0.accessibilityIdentifier == id })
    }

    // The button's drawn frame in tray coordinates, cut by every clipping ancestor.
    func visibleFrame(_ button: UIView) -> CGRect {
      var rect = button.layer.convert(button.layer.bounds, to: view.layer)
      var ancestor = button.superview
      while let current = ancestor, current !== view {
        if let mask = current.layer.mask as? CAShapeLayer, let path = mask.path {
          let box = path.boundingBoxOfPath.offsetBy(dx: mask.frame.minX, dy: mask.frame.minY)
          rect = rect.intersection(current.layer.convert(box, to: view.layer))
        }
        if current.clipsToBounds {
          rect = rect.intersection(current.layer.convert(current.layer.bounds, to: view.layer))
        }
        ancestor = current.superview
      }
      return rect
    }

    func plus() throws -> UIButton {
      try button(named: "More reactions")
    }

    func hoverLabel() throws -> UIView {
      try XCTUnwrap(view.subviews.first { $0.subviews.contains { $0 is UILabel } })
    }

    func hover(_ button: UIButton) -> ReactionPopupContentView.Action? {
      hover(at: button.center)
    }

    func hover(at point: CGPoint) -> ReactionPopupContentView.Action? {
      view.updateHover(at: scroll.convert(point, to: window))
    }
  }

  @MainActor
  func testHoverOnlyUsesVisiblePortionOfScrolledTargets() throws {
    let tray = try Tray()
    defer { tray.view.clearHover() }
    XCTAssertEqual(tray.hover(at: CGPoint(x: 259, y: 31)), .select("6"))
    XCTAssertNil(tray.hover(at: CGPoint(x: 261, y: 31)))
    XCTAssertNil(tray.hover(try tray.item(7)))

    tray.scroll.contentOffset.x = 54
    XCTAssertNil(tray.hover(try tray.item(1)))
    XCTAssertEqual(tray.hover(at: CGPoint(x: 55, y: 31)), .select("2"))
    XCTAssertEqual(tray.hover(try tray.item(7)), .select("7"))
  }

  @MainActor
  func testRealHitsBeatOverlappingToleranceAndGapsUseNearestCenter() throws {
    let touching = try Tray()
    XCTAssertEqual(touching.hover(at: CGPoint(x: 56, y: 31)), .select("2"))

    let spaced = try Tray(gap: 4)
    XCTAssertEqual(spaced.hover(at: CGPoint(x: 55, y: 31)), .select("1"))
    XCTAssertEqual(spaced.hover(at: CGPoint(x: 57, y: 31)), .select("2"))
  }

  @MainActor
  func testVerticalDepartureStopsHorizontalEdgeScrolling() throws {
    let tray = try Tray()
    defer { tray.view.clearHover() }
    let maxOffset = tray.scroll.contentSize.width - tray.scroll.bounds.width
    let start = maxOffset / 2
    for right in [true, false] {
      tray.scroll.contentOffset.x = start
      let edge = right ? tray.scroll.bounds.maxX + 5 : tray.scroll.bounds.minX - 5
      XCTAssertNil(tray.hover(at: CGPoint(x: edge, y: 31)))
      tray.view.advanceAutoScroll(by: 1.0 / 60)
      let offset = tray.scroll.contentOffset.x
      XCTAssertGreaterThan(right ? offset - start : start - offset, 0)
      XCTAssertGreaterThan(offset, 0)
      XCTAssertLessThan(offset, maxOffset)

      let outside = right ? tray.scroll.bounds.maxX + 5 : tray.scroll.bounds.minX - 5
      XCTAssertNil(tray.hover(at: CGPoint(x: outside, y: right ? -100 : 200)))
      tray.view.advanceAutoScroll(by: 1.0 / 60)
      XCTAssertEqual(tray.scroll.contentOffset.x, offset)
    }
  }

  @MainActor
  func testPlusLikeIDAndPlusButtonHaveDistinctActionsAndLabels() throws {
    var events: [ReactionPopupContentView.Action] = []
    let tray = try Tray(ids: ["__plus__"]) { events.append($0) }
    let item = try tray.item(1)
    let plus = try tray.button(named: "More reactions")
    let label = try tray.hoverLabel()
    XCTAssertEqual(tray.hover(item), .select("__plus__"))
    XCTAssertEqual(label.alpha, 1)
    XCTAssertEqual(label.subviews.compactMap { ($0 as? UILabel)?.text }.first, "Item 1")
    item.sendActions(for: .touchUpInside)
    XCTAssertEqual(tray.hover(plus), .plus)
    XCTAssertEqual(label.alpha, 0)
    plus.sendActions(for: .touchUpInside)
    XCTAssertEqual(events, [.select("__plus__"), .plus])
  }

  @MainActor
  func testDeselectingRestoresNormalBackground() throws {
    let tray = try Tray(ids: ["1", " 1 "], selectedId: " 1 ")
    let normal = try tray.item(1)
    let selected = try tray.item(2)
    XCTAssertFalse(normal.isSelected)
    XCTAssertTrue(selected.isSelected)
    XCTAssertNotEqual(normal.backgroundColor, selected.backgroundColor)
    selected.isSelected = false
    XCTAssertEqual(normal.backgroundColor, selected.backgroundColor)
  }

  @MainActor
  func testOffscreenButtonsStartAtRestAndBecomeTappableOnFastScroll() throws {
    let tray = try Tray(ids: (1...100).map(String.init))
    tray.view.prepareForPresentation(reduceMotion: false)
    let seventh = try tray.item(7)
    let last = try tray.item(100)
    XCTAssertEqual(try tray.item(6).alpha, 0)
    XCTAssertEqual(seventh.alpha, 1)
    XCTAssertEqual(last.alpha, 1)
    tray.view.animateEntrance(reduceMotion: false)
    tray.scroll.contentOffset.x = tray.scroll.contentSize.width - tray.scroll.bounds.width
    XCTAssertTrue(CATransform3DIsIdentity(last.layer.transform))
    XCTAssertTrue(last.point(inside: CGPoint(x: 21, y: 21), with: nil))
    XCTAssertEqual(tray.hover(last), .select("100"))
  }

  @MainActor
  func testEntranceLimitsAnimationCountAndStaggerOnWideScreens() throws {
    let tray = try Tray(ids: (1...20).map(String.init), width: 1024)
    tray.view.prepareForPresentation(reduceMotion: false)
    let animated = try tray.item(16)
    XCTAssertEqual(animated.alpha, 0)
    XCTAssertEqual(try tray.item(17).alpha, 1)
    tray.view.animateEntrance(reduceMotion: false)
    let groups = (animated.layer.animationKeys() ?? []).compactMap {
      animated.layer.animation(forKey: $0) as? CAAnimationGroup
    }
    let delay = try XCTUnwrap(groups.first?.animations?.first?.beginTime)
    XCTAssertEqual(delay, 0.18, accuracy: 0.001)
  }

  @MainActor
  func testLabelTracksScrollingWithoutChangingHover() throws {
    let tray = try Tray()
    let item = try tray.item(5)
    tray.scroll.contentOffset.x = 70
    XCTAssertEqual(tray.hover(item), .select("5"))
    let label = try tray.hoverLabel()
    XCTAssertEqual(label.alpha, 1)
    XCTAssertEqual(label.center.x, item.center.x - 70, accuracy: 0.01)

    tray.scroll.contentOffset.x += 10
    XCTAssertEqual(label.center.x, item.center.x - 80, accuracy: 0.01)
    XCTAssertEqual(tray.view.hoveredAction, .select("5"))
  }

  @MainActor
  func testLabelHidesOutsideTrayAndReturnsWithButton() throws {
    let tray = try Tray()
    let item = try tray.item(3)
    let label = try tray.hoverLabel()
    XCTAssertEqual(tray.hover(item), .select("3"))
    XCTAssertEqual(label.alpha, 1)

    tray.scroll.contentOffset.x = item.center.x + 1
    XCTAssertTrue(label.isHidden)
    XCTAssertEqual(label.alpha, 0)
    XCTAssertEqual(tray.view.hoveredAction, .select("3"))
    tray.scroll.contentOffset.x = 40
    XCTAssertFalse(label.isHidden)
    XCTAssertEqual(label.alpha, 1)
    XCTAssertEqual(label.center.x, item.center.x - 40, accuracy: 0.01)
  }

  @MainActor
  func testAccessibilityActivationBypassesTheTapGateExactlyOnce() throws {
    var events: [ReactionPopupContentView.Action] = []
    let tray = try Tray { events.append($0) }
    let item = try tray.item(3)
    let plus = try tray.button(named: "More reactions")

    tray.view.prepareForPresentation(reduceMotion: false)
    let center = CGPoint(x: item.bounds.midX, y: item.bounds.midY)
    XCTAssertFalse(item.point(inside: center, with: nil))
    XCTAssertTrue(item.accessibilityActivate())
    tray.view.animateEntrance(reduceMotion: false)
    XCTAssertTrue(plus.accessibilityActivate())
    tray.view.disableActions()
    XCTAssertFalse(item.accessibilityActivate())
    XCTAssertFalse(plus.accessibilityActivate())
    XCTAssertEqual(events, [.select("3"), .plus])
  }

  @MainActor
  func testReturnStaysAboveRestingButtonsUntilSpringEnds() throws {
    try XCTSkipIf(UIAccessibility.isReduceMotionEnabled, "Reduce Motion has no return spring")
    let tray = try Tray()
    let previous = try tray.item(4)
    let active = try tray.item(3)
    let resting = try tray.item(5)
    XCTAssertEqual(tray.hover(previous), .select("4"))
    XCTAssertEqual(tray.hover(active), .select("3"))

    let animations = (previous.layer.animationKeys() ?? []).compactMap { previous.layer.animation(forKey: $0) }
    let group = try XCTUnwrap(animations.compactMap { $0 as? CAAnimationGroup }.first)
    let spring = try XCTUnwrap(group.animations?.compactMap { $0 as? CASpringAnimation }.first)
    let basics = group.animations?.compactMap { $0 as? CABasicAnimation }
    let order = try XCTUnwrap(basics?.first { $0.keyPath == "zPosition" })
    let depth = try XCTUnwrap(order.fromValue as? NSNumber)
    XCTAssertEqual(depth, order.toValue as? NSNumber)
    XCTAssertGreaterThan(depth.doubleValue, Double(resting.layer.zPosition))
    XCTAssertLessThan(depth.doubleValue, Double(active.layer.zPosition))
    XCTAssertEqual(order.duration, spring.duration)
    XCTAssertEqual(group.duration, spring.duration)
    XCTAssertEqual(previous.layer.zPosition, resting.layer.zPosition)

    XCTAssertEqual(tray.hover(previous), .select("4"))
    XCTAssertGreaterThan(previous.layer.zPosition, active.layer.zPosition)
  }

  @MainActor
  func testEarlyHoverRevealsOnlyVisitedItemsAndSurvivesEntrance() throws {
    let tray = try Tray()
    tray.view.prepareForPresentation(reduceMotion: false)
    let first = try tray.item(2)
    let current = try tray.item(3)
    XCTAssertEqual(tray.hover(first), .select("2"))
    XCTAssertEqual(tray.hover(current), .select("3"))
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
    XCTAssertEqual(tray.hover(button), .select("3"))
    XCTAssertEqual(button.alpha, 1)
    XCTAssertFalse(hasFade(button.layer))
    XCTAssertTrue(hasFade(neighbor.layer))
  }

  @MainActor
  func testRelayoutPreservesRestingSizeAndHitTarget() throws {
    let tray = try Tray()
    let button = try tray.item(4)
    let center = button.center
    XCTAssertEqual(tray.hover(button), .select("4"))
    tray.view.bounds.size.width += 20
    tray.view.layoutIfNeeded()
    tray.view.clearHover()
    XCTAssertEqual(button.bounds.size, CGSize(width: 42, height: 42))
    XCTAssertEqual(button.center, center)
    XCTAssertEqual(tray.hover(at: center), .select("4"))
  }

  @MainActor
  func testOnlyHoveredButtonDrawsAboveNeighbors() throws {
    let tray = try Tray()
    let first = try tray.item(3)
    let next = try tray.item(4)
    XCTAssertEqual(tray.hover(first), .select("3"))
    XCTAssertGreaterThan(first.layer.zPosition, next.layer.zPosition)
    XCTAssertEqual(tray.hover(next), .select("4"))
    XCTAssertGreaterThan(next.layer.zPosition, first.layer.zPosition)
    tray.view.clearHover()
    XCTAssertEqual(next.layer.zPosition, first.layer.zPosition)
  }


  @MainActor
  func testUnchangedBoundsSkipRelayoutAndPathsNeverAnimate() throws {
    let tray = try Tray()
    let mask = try XCTUnwrap(tray.view.subviews.first?.layer.mask as? CAShapeLayer)
    let path = try XCTUnwrap(mask.path)
    let button = try tray.item(2)
    let center = button.center
    button.center.x += 5
    tray.view.setNeedsLayout()
    tray.view.layoutIfNeeded()
    XCTAssertEqual(button.center.x, center.x + 5)
    button.center = center

    UIView.animate(withDuration: 0.3) {
      tray.view.bounds.size.width += 20
      tray.view.layoutIfNeeded()
    }
    XCTAssertFalse(mask.path === path)
    XCTAssertNil(mask.animationKeys())
    XCTAssertNil(tray.view.layer.animation(forKey: "shadowPath"))
  }


  @MainActor
  func testTraySizeComesOnlyFromPreferredContentSize() throws {
    let tray = try Tray()
    let none = UIView.noIntrinsicMetric
    XCTAssertEqual(tray.view.intrinsicContentSize, CGSize(width: none, height: none))
    XCTAssertEqual(tray.view.preferredContentSize(maxWidth: 200), CGSize(width: 200, height: 62))
    XCTAssertEqual(tray.view.preferredContentSize(maxWidth: 1000), CGSize(width: 24 + 9 * 42, height: 62))
  }


  @MainActor
  func testEmojiTextContrastsWithTheTrayInEveryAppearance() throws {
    func resolved(_ tray: Tray) throws -> [UIColor] {
      let color = try XCTUnwrap(try tray.item(1).titleColor(for: .normal))
      return [UIUserInterfaceStyle.light, .dark].map {
        color.resolvedColor(with: UITraitCollection(userInterfaceStyle: $0))
      }
    }
    for color in try resolved(Tray()) {
      XCTAssertEqual(color, .white)
    }
    for color in try resolved(Tray(style: ["backgroundColor": "#F5F5F5"])) {
      XCTAssertEqual(color, .black)
    }
  }


  @MainActor
  func testIdentifiersUseItemIDsAndAStablePlusID() throws {
    let tray = try Tray(ids: ["like", "More reactions"])
    XCTAssertEqual(try tray.item(1).accessibilityIdentifier, "like")
    XCTAssertEqual(try tray.item(2).accessibilityIdentifier, "More reactions")
    XCTAssertEqual(try tray.plus().accessibilityIdentifier, "emojis-popup-plus")
    XCTAssertEqual(try tray.plus().accessibilityLabel, "More reactions")
  }


  @MainActor
  func testHoverLabelStaysInsidePaddedSafeAreaAndCapsItsWidth() throws {
    let long = "Smiling Face With Open Mouth And Tightly Closed Eyes"
    let tray = try Tray(names: [1: long, 6: long + " " + long + " " + long])
    let label = try tray.hoverLabel()
    let text = try XCTUnwrap(label.subviews.first as? UILabel)
    for number in [1, 6] {
      _ = tray.hover(try tray.button(id: String(number)))
      let frame = label.convert(label.bounds, to: tray.window)
      XCTAssertEqual(label.alpha, 1)
      XCTAssertGreaterThanOrEqual(frame.minX, 12 - 0.01, "item \(number)")
      XCTAssertLessThanOrEqual(frame.maxX, 390 - 12 + 0.01, "item \(number)")
      XCTAssertGreaterThan(frame.width, 200)
    }
    XCTAssertEqual(label.bounds.width, 366, accuracy: 0.01)
    XCTAssertEqual(text.lineBreakMode, .byTruncatingTail)
    XCTAssertLessThanOrEqual(text.frame.maxX, label.bounds.width)
  }


  @MainActor
  func testRightToLeftMirrorsRowHoverAndEdgeScrolling() throws {
    let tray = try Tray(layoutDirection: .rightToLeft)
    defer { tray.view.clearHover() }
    let contentWidth = tray.scroll.contentSize.width
    let maxOffset = contentWidth - tray.scroll.bounds.width
    XCTAssertEqual(tray.scroll.contentOffset.x, maxOffset)
    XCTAssertEqual(try tray.item(1).frame.maxX, contentWidth - 12)
    XCTAssertEqual(try tray.item(2).frame.maxX, try tray.item(1).frame.minX)
    XCTAssertEqual(try tray.plus().frame.minX, 12)

    let first = try tray.item(1)
    XCTAssertEqual(tray.hover(first), .select("1"))
    XCTAssertEqual(tray.hover(at: CGPoint(x: first.frame.minX - 1, y: 31)), .select("2"))
    let label = try tray.hoverLabel()
    XCTAssertEqual(label.alpha, 1)

    XCTAssertNil(tray.hover(at: CGPoint(x: tray.scroll.bounds.minX - 5, y: 31)))
    tray.view.advanceAutoScroll(by: 1.0 / 60)
    XCTAssertLessThan(tray.scroll.contentOffset.x, maxOffset)

    tray.view.clearHover()
    let fromEnd = maxOffset - tray.scroll.contentOffset.x
    tray.view.bounds.size.width -= 40
    tray.view.layoutIfNeeded()
    let newMax = tray.scroll.contentSize.width - tray.scroll.bounds.width
    XCTAssertEqual(tray.scroll.contentOffset.x, newMax - fromEnd, accuracy: 0.01)
  }


  @MainActor
  func testLayoutDirectionFollowsTheNearestExplicitAncestor() {
    let container = UIView()
    let wrapper = UIView()
    let anchor = UIView()
    container.addSubview(wrapper)
    wrapper.addSubview(anchor)
    container.semanticContentAttribute = .forceRightToLeft
    XCTAssertEqual(ReactionPopupContentView.layoutDirection(following: anchor), .rightToLeft)
    wrapper.semanticContentAttribute = .forceLeftToRight
    XCTAssertEqual(ReactionPopupContentView.layoutDirection(following: anchor), .leftToRight)
  }


  @MainActor
  func testEntranceDelayRunsInLayerTime() throws {
    let tray = try Tray()
    tray.view.prepareForPresentation(reduceMotion: false)
    tray.view.animateEntrance(reduceMotion: false, delay: 0.1)
    for (number, stagger) in [(1, 0.0), (2, 0.18)] {
      let layer = try tray.item(number).layer
      let group = try XCTUnwrap(layer.animation(forKey: "reactionButton") as? CAAnimationGroup)
      XCTAssertEqual(group.beginTime, 0)
      for animation in group.animations ?? [] {
        XCTAssertEqual(animation.beginTime, 0.1 + stagger, accuracy: 0.001)
        XCTAssertEqual(animation.fillMode, .backwards)
      }
      XCTAssertEqual(group.duration, 0.1 + stagger + 0.18, accuracy: 0.001)
    }
  }

  @MainActor
  func testHoveredEdgeItemsDrawPastTheTraySides() throws {
    let tray = try Tray(ids: ["1", "2", "3"], width: 192)
    let width = tray.view.bounds.width
    for (button, outside) in [(try tray.plus(), { (r: CGRect) in r.maxX > width }), (try tray.item(1), { $0.minX < 0 })] {
      _ = tray.hover(button)
      let drawn = button.layer.convert(button.layer.bounds, to: tray.view.layer)
      XCTAssertEqual(drawn.width, 84, accuracy: 0.01)
      XCTAssertTrue(outside(drawn), "\(drawn)")
      XCTAssertEqual(tray.visibleFrame(button), drawn)
    }
  }

  @MainActor
  func testScrolledNeighborsStayClippedWhileTheEdgeItemLifts() throws {
    let tray = try Tray()
    tray.scroll.contentOffset.x = 54
    let edge = try tray.item(2)
    let hidden = try tray.item(1)
    let partial = try tray.item(8)
    XCTAssertEqual(tray.hover(edge), .select("2"))
    let drawn = edge.layer.convert(edge.layer.bounds, to: tray.view.layer)
    XCTAssertLessThan(drawn.minX, 0)
    XCTAssertEqual(tray.visibleFrame(edge), drawn)
    XCTAssertTrue(tray.visibleFrame(hidden).isEmpty, "\(tray.visibleFrame(hidden))")
    let cut = tray.visibleFrame(partial)
    XCTAssertEqual(cut.maxX, 260, accuracy: 0.01)
    XCTAssertLessThan(cut.width, 42)
    XCTAssertEqual(tray.hover(at: CGPoint(x: edge.center.x, y: 31)), .select("2"))
  }

  @MainActor
  func testReturningButtonSettlesBackIntoTheClippedRowInOrder() async throws {
    try XCTSkipIf(UIAccessibility.isReduceMotionEnabled, "Reduce Motion settles at once")
    let tray = try Tray()
    let first = try tray.item(3)
    XCTAssertEqual(tray.hover(first), .select("3"))
    XCTAssertEqual(tray.hover(try tray.item(4)), .select("4"))
    tray.view.clearHover()
    XCTAssertFalse(first.superview === tray.scroll)
    let deadline = Date().addingTimeInterval(3)
    while tray.scroll.subviews.compactMap({ $0 as? UIButton }).count < 9 && Date() < deadline {
      try await Task.sleep(nanoseconds: 20_000_000)
    }
    let order = tray.scroll.subviews.compactMap { $0.accessibilityIdentifier }
    XCTAssertEqual(order, (1...8).map(String.init) + ["emojis-popup-plus"])
    XCTAssertTrue(tray.visibleFrame(first).width > 0)
    XCTAssertEqual(tray.hover(first), .select("3"))
  }
}
