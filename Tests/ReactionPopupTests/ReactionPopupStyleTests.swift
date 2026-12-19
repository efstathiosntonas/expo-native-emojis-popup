import UIKit
import XCTest
@testable import ExpoNativeEmojisPopup

final class ReactionPopupStyleTests: XCTestCase {
  private let item = ["id": "👍", "emoji": "👍", "emoji_name": "Like"]

  private func parse(_ options: [String: Any]) throws -> ReactionPopupShowParams {
    let defaults: [String: Any] = ["anchorId": "post", "items": [item]]
    return try ReactionPopupShowParams(dictionary: defaults.merging(options) { _, value in value })
  }

  private func assertInvalid(
    _ options: [String: Any],
    file: StaticString = #filePath,
    line: UInt = #line
  ) {
    XCTAssertThrowsError(try parse(options), "\(options)", file: file, line: line) { error in
      XCTAssertEqual((error as? EmojisPopupError)?.code, "INVALID_PARAMS", file: file, line: line)
    }
  }

  func testOnlyAnEmptyArrayUsesEmptyItemsError() {
    XCTAssertThrowsError(try ReactionPopupShowParams(dictionary: ["anchorId": "post"])) { error in
      XCTAssertEqual((error as? EmojisPopupError)?.code, "INVALID_PARAMS")
    }
    assertInvalid(["items": NSNull()])
    assertInvalid(["items": "👍"])
    assertInvalid(["items": [NSNull()]])
    XCTAssertThrowsError(try parse(["items": []])) { error in
      XCTAssertEqual((error as? EmojisPopupError)?.code, "EMPTY_ITEMS")
    }
  }

  func testOpaqueIDsRetainWhitespaceAndLabelsAreTrimmed() throws {
    let params = try parse([
      "anchorId": " post ",
      "items": [["id": " 1 ", "emoji": "👍", "emoji_name": " Like "]],
      "selectedId": " 1 ",
      "plusAccessibilityLabel": " More "
    ])
    XCTAssertEqual(params.anchorId, " post ")
    XCTAssertEqual(params.items.first?.id, " 1 ")
    XCTAssertEqual(params.selectedId, " 1 ")
    XCTAssertEqual(params.items.first?.emojiName, "Like")
    XCTAssertEqual(params.plusAccessibilityLabel, "More")
  }

  func testBlankIDsAndMalformedItemFieldsAreRejected() {
    assertInvalid(["anchorId": " \n "])
    assertInvalid(["selectedId": "\t"])
    for key in ["id", "emoji", "emoji_name"] {
      var malformed: [String: Any] = item
      malformed[key] = "   "
      assertInvalid(["items": [malformed]])
      malformed[key] = 123
      assertInvalid(["items": [malformed]])
      malformed[key] = nil
      assertInvalid(["items": [malformed]])
    }
  }

  func testBoxedBooleansAreDistinctFromNumbers() throws {
    let options = try XCTUnwrap(
      JSONSerialization.jsonObject(with: Data(#"{"showLabels":false,"edgePadding":1}"#.utf8))
        as? [String: Any]
    )
    let params = try parse(options)
    XCTAssertFalse(params.showLabels)
    XCTAssertEqual(params.edgePadding, 1)
    assertInvalid(["showLabels": NSNumber(value: 1)])
    assertInvalid(["plusEnabled": 0])
    assertInvalid(["haptics": ["onSelect": 2]])
    assertInvalid(["edgePadding": NSNumber(value: false)])
    assertInvalid(["style": ["itemSize": true]])
    assertInvalid(["animation": ["itemStaggerMs": true]])
  }

  func testOptionalNullsUseDefaultsAndIncorrectTypesAreRejected() throws {
    let params = try parse([
      "style": NSNull(), "animation": NSNull(), "selectedId": NSNull(),
      "preferredPlacement": NSNull(), "showLabels": NSNull(), "plusAccessibilityLabel": "  "
    ])
    XCTAssertNil(params.selectedId)
    XCTAssertTrue(params.showLabels)
    XCTAssertEqual(params.style.itemSize, 42)
    XCTAssertEqual(params.preferredPlacement, .auto)
    XCTAssertEqual(params.plusAccessibilityLabel, "More reactions")
    for key in ["style", "animation", "haptics", "preferredPlacement", "selectedId", "plusAccessibilityLabel"] {
      assertInvalid([key: 1])
    }
    assertInvalid(["preferredPlacement": ""])
    assertInvalid(["preferredPlacement": " above "])
  }

  func testExpoViewPropBoxedNilsAreOptional() throws {
    let null = Optional<Any>.none as Any
    let params = try parse([
      "selectedId": null, "showLabels": null, "preferredPlacement": null,
      "animation": null, "style": ["itemSize": null, "backgroundColor": null]
    ])
    XCTAssertNil(params.selectedId)
    XCTAssertTrue(params.showLabels)
    XCTAssertEqual(params.preferredPlacement, .auto)
    XCTAssertEqual(params.style.itemSize, 42)
    assertInvalid(["items": null])
    assertInvalid(["anchorId": null])
  }

  func testDurationLimitsAndPopScalePrecedence() throws {
    for key in ["itemStaggerMs", "openDurationMs"] {
      for value in [-1, -0.5, Double(Int32.max) + 1, .nan, .infinity] {
        assertInvalid(["animation": [key: value]])
      }
    }
    let params = try parse([
      "animation": ["itemStaggerMs": 0, "openDurationMs": 250],
      "style": ["emojiPopScale": 1.5]
    ])
    XCTAssertEqual(params.animation.itemStagger, 0)
    XCTAssertEqual(params.animation.openDuration, 0.25)
    XCTAssertEqual(params.animation.emojiPopScale, 1.5)
    let override = try parse([
      "animation": ["emojiPopScale": 2],
      "style": ["emojiPopScale": 1.5]
    ])
    XCTAssertEqual(override.animation.emojiPopScale, 2)
  }

  func testInvalidGeometryIsRejected() {
    assertInvalid(["edgePadding": -1])
    for key in ["gap", "itemSize", "paddingHorizontal", "paddingVertical"] {
      assertInvalid(["style": [key: -1]])
      assertInvalid(["style": [key: Double.greatestFiniteMagnitude]])
    }
    assertInvalid(["style": ["itemSize": 0]])
  }

  func testHexColorsRequireOneCompleteRGBOrRGBAValue() throws {
    for value in ["#12GG00", "##123", "12#3456", "+12345", "#ab cd0", "#12345", "#12345678x"] {
      assertInvalid(["style": ["backgroundColor": value]])
    }
    for (hex, expectedAlpha) in [("#abc", 1.0), (" AaBbCc ", 1.0), ("aBc8", 8.0 / 15), ("#AABBCC88", 8.0 / 15)] {
      let color = try parse(["style": ["backgroundColor": hex]]).style.backgroundColor
      var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
      XCTAssertTrue(color.getRed(&red, green: &green, blue: &blue, alpha: &alpha))
      XCTAssertEqual(red, 10.0 / 15, accuracy: 0.001)
      XCTAssertEqual(green, 11.0 / 15, accuracy: 0.001)
      XCTAssertEqual(blue, 12.0 / 15, accuracy: 0.001)
      XCTAssertEqual(alpha, CGFloat(expectedAlpha), accuracy: 0.001)
    }
  }

  func testEveryStyleKeyReportsItsOwnKeyAndKind() {
    let colors = [
      "backdropColor", "backgroundColor", "borderColor", "itemBackgroundColor", "itemBorderColor",
      "itemSelectedBackgroundColor", "itemPressedBackgroundColor", "plusBackgroundColor", "plusIconColor",
      "plusPressedBackgroundColor", "shadowColor", "hoverLabelBackgroundColor", "hoverLabelColor"
    ]
    let numbers = [
      "backdropOpacity", "borderRadius", "borderWidth", "elevation", "emojiFontSize", "emojiPopScale",
      "itemBorderRadius", "itemBorderWidth", "itemSize", "shadowOffsetX", "shadowOffsetY", "shadowOpacity",
      "shadowRadius", "hoverScale", "hoverTranslationY", "hoverLabelBorderRadius", "hoverLabelFontSize",
      "hoverLabelPaddingHorizontal", "hoverLabelPaddingVertical"
    ]
    let nonnegatives = ["gap", "paddingHorizontal", "paddingVertical"]
    XCTAssertEqual(colors.count + numbers.count + nonnegatives.count, 35)

    func assertMessage(_ key: String, _ value: Any, _ message: String, line: UInt = #line) {
      XCTAssertThrowsError(try parse(["style": [key: value]]), key, line: line) { error in
        let error = error as? EmojisPopupError
        XCTAssertEqual(error?.code, "INVALID_PARAMS", key, line: line)
        XCTAssertEqual(error?.reason, message, line: line)
      }
    }
    for key in colors {
      assertMessage(key, "#12345", "style.\(key) must be a valid hex color string")
    }
    for key in numbers + nonnegatives {
      assertMessage(key, "1", "style.\(key) must be a finite number")
    }
    for key in nonnegatives {
      assertMessage(key, -1, "style.\(key) must be nonnegative")
    }
    assertMessage("itemSize", 0, "style.itemSize must be positive")
  }

  private func rgba(_ color: UIColor, _ style: UIUserInterfaceStyle) -> [CGFloat] {
    var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
    color.resolvedColor(with: UITraitCollection(userInterfaceStyle: style))
      .getRed(&red, green: &green, blue: &blue, alpha: &alpha)
    return [red, green, blue, alpha]
  }

  func testDefaultPressedColorScalesTheSelectedAlpha() throws {
    for options in [[:], ["itemSelectedBackgroundColor": "#11223344"]] as [[String: Any]] {
      let style = try parse(["style": options]).style
      for appearance in [UIUserInterfaceStyle.light, .dark] {
        let selected = rgba(style.itemSelectedBackgroundColor, appearance)
        let pressed = rgba(style.itemPressedBackgroundColor, appearance)
        XCTAssertLessThan(selected[3], 0.5)
        XCTAssertEqual(pressed[3], selected[3] * 0.8, accuracy: 0.001)
        for channel in 0..<3 {
          XCTAssertEqual(pressed[channel], selected[channel], accuracy: 0.001)
        }
        XCTAssertEqual(rgba(style.plusPressedBackgroundColor, appearance), pressed)
      }
    }
  }

  func testDefaultPlusColorsFollowItemsAndContrastWithTheTray() throws {
    let dark = try parse([:]).style
    let light = try parse(["style": ["backgroundColor": "#FFFFFF", "itemBackgroundColor": "#123456"]]).style
    for appearance in [UIUserInterfaceStyle.light, .dark] {
      XCTAssertEqual(rgba(dark.plusIconColor, appearance), [1, 1, 1, 0.7])
      XCTAssertEqual(rgba(light.plusIconColor, appearance), [0, 0, 0, 0.7])
      XCTAssertEqual(rgba(light.plusBackgroundColor, appearance), rgba(light.itemBackgroundColor, appearance))
    }
    let custom = try parse(["style": ["plusIconColor": "#FF0000"]]).style
    XCTAssertEqual(rgba(custom.plusIconColor, .light), [1, 0, 0, 1])
  }
}
