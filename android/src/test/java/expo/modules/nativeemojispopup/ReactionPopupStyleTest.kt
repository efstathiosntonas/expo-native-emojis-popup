package expo.modules.nativeemojispopup

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReactionPopupStyleTest {
  private val item = mapOf("id" to "👍", "emoji" to "👍", "emoji_name" to "Like")
  private val defaults = mapOf("anchorId" to "post", "items" to listOf(item))

  private fun parse(vararg options: Pair<String, Any?>) =
    ReactionPopupShowParams.fromMap(defaults + options)

  private fun assertInvalid(key: String, value: Any?) {
    val error = assertThrows("$key = $value", EmojisPopupException::class.java) {
      parse(key to value)
    }
    assertEquals("INVALID_PARAMS", error.code)
  }

  @Test fun onlyAnEmptyArrayUsesEmptyItemsError() {
    val missing = assertThrows(EmojisPopupException::class.java) {
      ReactionPopupShowParams.fromMap(defaults - "items")
    }
    assertEquals("INVALID_PARAMS", missing.code)
    assertInvalid("items", null)
    assertInvalid("items", "👍")
    assertInvalid("items", listOf(null))
    val empty = assertThrows(EmojisPopupException::class.java) { parse("items" to emptyList<Any>()) }
    assertEquals("EMPTY_ITEMS", empty.code)
  }

  @Test fun idsAreOpaqueAndLabelsAreTrimmed() {
    val params = parse(
      "anchorId" to " post ",
      "items" to listOf(item + mapOf("id" to " 1 ", "emoji_name" to " Like ")),
      "selectedId" to " 1 ",
      "plusAccessibilityLabel" to " More ",
    )
    assertEquals(" post ", params.anchorId)
    assertEquals(" 1 ", params.items.single().id)
    assertEquals(" 1 ", params.selectedId)
    assertEquals("Like", params.items.single().emojiName)
    assertEquals("More", params.plusAccessibilityLabel)
  }

  @Test fun idsAndItemFieldsRequireNonblankStrings() {
    assertInvalid("anchorId", " \n ")
    assertInvalid("selectedId", "\t")
    for (key in item.keys) {
      assertInvalid("items", listOf(item + (key to "   ")))
      assertInvalid("items", listOf(item + (key to 123)))
      assertInvalid("items", listOf(item - key))
    }
  }

  @Test fun optionalNullsUseDefaultsAndIncorrectTypesAreRejected() {
    val options = listOf("style", "animation", "haptics", "preferredPlacement", "selectedId", "plusAccessibilityLabel")
    assertEquals(parse(), parse(*options.map { it to null }.toTypedArray()))
    assertEquals(parse(), parse("style" to emptyMap<String, Any>(), "plusAccessibilityLabel" to "  "))
    for (key in options) assertInvalid(key, 1)
    assertInvalid("preferredPlacement", " above ")
    assertInvalid("showLabels", 1)
    assertInvalid("plusEnabled", 0)
    assertInvalid("haptics", mapOf("onSelect" to 2))
    assertInvalid("edgePadding", false)
    assertInvalid("style", mapOf("itemSize" to true))
    assertInvalid("animation", mapOf("itemStaggerMs" to true))
  }

  @Test fun durationsAreValidatedBeforeIntegerConversion() {
    for (key in listOf("itemStaggerMs", "openDurationMs")) {
      for (value in listOf(-1, -0.5, Int.MAX_VALUE + 1L, Double.NaN, Double.POSITIVE_INFINITY)) {
        assertInvalid("animation", mapOf(key to value))
      }
    }
    val animation = parse("animation" to mapOf("itemStaggerMs" to 0, "openDurationMs" to 250)).animation
    assertEquals(0L, animation.itemStaggerMs)
    assertEquals(250L, animation.openDurationMs)
  }

  @Test fun explicitAnimationScaleOverridesStyleFallback() {
    val style = "style" to mapOf("emojiPopScale" to 1.5)
    assertEquals(1.5f, parse(style).animation.emojiPopScale, 0f)
    val override = parse(style, "animation" to mapOf("emojiPopScale" to 2))
    assertEquals(2f, override.animation.emojiPopScale, 0f)
  }

  @Test fun invalidGeometryIsRejected() {
    assertInvalid("edgePadding", -1)
    for (key in listOf("gap", "itemSize", "paddingHorizontal", "paddingVertical")) {
      assertInvalid("style", mapOf(key to -1))
      assertInvalid("style", mapOf(key to Double.MAX_VALUE))
    }
    assertInvalid("style", mapOf("itemSize" to 0))
  }

  @Test fun derivedColorDefaultsFollowTheTrayAndItemColorsLikeIos() {
    val dark = parse().style
    assertEquals(ReactionPopupStyle(), dark)
    assertEquals(ReactionPopupStyle(), ReactionPopupStyle.fromMap(null))
    assertEquals(Color.argb(36, 255, 255, 255), dark.itemSelectedBackgroundColor)
    assertEquals(Color.argb(28, 255, 255, 255), dark.itemPressedBackgroundColor)
    assertEquals(Color.TRANSPARENT, dark.plusBackgroundColor)
    assertEquals(dark.itemPressedBackgroundColor, dark.plusPressedBackgroundColor)
    assertEquals(Color.parseColor("#AFAFAF"), dark.plusIconColor)

    val light = parse("style" to mapOf("backgroundColor" to "#FFFFFF")).style
    assertEquals(ReactionPopupStyle(backgroundColor = Color.WHITE), light)
    assertEquals(Color.argb(36, 0, 0, 0), light.itemSelectedBackgroundColor)
    assertEquals(Color.argb(28, 0, 0, 0), light.itemPressedBackgroundColor)
    assertEquals(Color.argb(153, 60, 60, 67), light.plusIconColor)

    val chips = parse(
      "style" to mapOf("itemBackgroundColor" to "#FFFFFF", "itemSelectedBackgroundColor" to "#00000050"),
    ).style
    assertEquals(Color.WHITE, chips.plusBackgroundColor)
    assertEquals(Color.argb(64, 0, 0, 0), chips.itemPressedBackgroundColor)
    assertEquals(chips.itemPressedBackgroundColor, chips.plusPressedBackgroundColor)

    val explicit = parse("style" to mapOf("plusBackgroundColor" to "#112233", "plusPressedBackgroundColor" to "#445566")).style
    assertEquals(Color.rgb(0x11, 0x22, 0x33), explicit.plusBackgroundColor)
    assertEquals(Color.rgb(0x44, 0x55, 0x66), explicit.plusPressedBackgroundColor)
  }

  @Test fun errorCodesUseTheirEnumNames() {
    for (code in EmojisPopupErrorCode.entries) {
      assertEquals(code.name, EmojisPopupException(code, "message").code)
    }
  }

  @Test fun hexColorsRequireCompleteRgbOrRgbaValues() {
    for (value in listOf("#12GG00", "##123", "12#3456", "+12345", "#ab cd0", "#12345", "#12345678x")) {
      assertInvalid("style", mapOf("backgroundColor" to value))
    }
    fun background(value: String) = parse("style" to mapOf("backgroundColor" to value)).style.backgroundColor
    val rgb = Color.rgb(0xaa, 0xbb, 0xcc)
    val rgba = Color.argb(0x88, 0xaa, 0xbb, 0xcc)
    assertEquals(rgb, background("#abc"))
    assertEquals(rgb, background(" AaBbCc "))
    assertEquals(rgba, background("aBc8"))
    assertEquals(rgba, background("#AABBCC88"))
  }
}
