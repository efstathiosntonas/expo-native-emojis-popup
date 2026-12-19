package expo.modules.nativeemojispopup

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import expo.modules.kotlin.exception.CodedException

private const val DEFAULT_POP_SCALE = 1.12f
private fun defaultItemSize(emojiFontSize: Float) = emojiFontSize + 16f

internal fun isLightColor(color: Int): Boolean {
  val opaque = ColorUtils.setAlphaComponent(color, 255)
  return ColorUtils.calculateContrast(Color.BLACK, opaque) > ColorUtils.calculateContrast(Color.WHITE, opaque)
}

internal fun contrastingTextColor(background: Int): Int =
  if (isLightColor(background)) Color.BLACK else Color.WHITE

private fun defaultSelectedBackground(trayColor: Int) =
  ColorUtils.setAlphaComponent(contrastingTextColor(trayColor), 36)

private fun defaultPressedBackground(selectedColor: Int) =
  ColorUtils.setAlphaComponent(selectedColor, (Color.alpha(selectedColor) * 0.8f).toInt())

private fun defaultPlusIconColor(trayColor: Int) =
  if (isLightColor(trayColor)) Color.argb(153, 60, 60, 67) else Color.parseColor("#AFAFAF")

enum class EmojisPopupErrorCode {
  ANCHOR_NOT_FOUND,
  ANCHOR_NOT_MEASURABLE,
  EMPTY_ITEMS,
  INVALID_PARAMS,
  PRESENTATION_FAILED,
}

class EmojisPopupException(
  errorCode: EmojisPopupErrorCode,
  message: String,
) : CodedException(errorCode.name, message, null)

enum class ReactionPopupPlacement {
  ABOVE,
  BELOW,
  AUTO,
  ;

  companion object {
    fun from(value: String?): ReactionPopupPlacement =
      when (value) {
        null, "auto" -> AUTO
        "above" -> ABOVE
        "below" -> BELOW
        else ->
          throw EmojisPopupException(
            EmojisPopupErrorCode.INVALID_PARAMS,
            "preferredPlacement must be one of auto, above, or below.",
          )
      }
  }
}

data class ReactionPopupItemPayload(
  val id: String,
  val emoji: String,
  val emojiName: String,
) {
  companion object {
    fun fromMap(map: Map<String, Any?>): ReactionPopupItemPayload =
      ReactionPopupItemPayload(
        id = requiredString(map, "id"),
        emoji = requiredString(map, "emoji"),
        emojiName = requiredString(map, "emoji_name").trim(),
      )
  }
}

data class ReactionPopupHaptics(
  val onHover: Boolean = false,
  val onOpen: Boolean = false,
  val onPlus: Boolean = false,
  val onSelect: Boolean = false,
) {
  companion object {
    private val defaults = ReactionPopupHaptics()

    fun fromMap(map: Map<String, Any?>?): ReactionPopupHaptics =
      if (map == null) defaults else ReactionPopupHaptics(
        onHover = boolParam(map, "onHover", defaults.onHover),
        onOpen = boolParam(map, "onOpen", defaults.onOpen),
        onPlus = boolParam(map, "onPlus", defaults.onPlus),
        onSelect = boolParam(map, "onSelect", defaults.onSelect),
      )
  }
}

data class ReactionPopupAnimation(
  val emojiPopScale: Float = DEFAULT_POP_SCALE,
  val itemStaggerMs: Long = 18L,
  val openDurationMs: Long = 180L,
  val trayInitialScale: Float = 0.96f,
) {
  companion object {
    private val defaults = ReactionPopupAnimation()

    fun fromMap(
      map: Map<String, Any?>?,
      stylePopScale: Float = defaults.emojiPopScale,
    ): ReactionPopupAnimation =
      ReactionPopupAnimation(
        emojiPopScale = floatParam(map, "emojiPopScale", stylePopScale),
        itemStaggerMs = durationParam(map, "itemStaggerMs", defaults.itemStaggerMs),
        openDurationMs = durationParam(map, "openDurationMs", defaults.openDurationMs),
        trayInitialScale = floatParam(map, "trayInitialScale", defaults.trayInitialScale),
      )
  }
}

data class ReactionPopupStyle(
  val backgroundColor: Int = Color.parseColor("#1F1F1F"),
  val backdropColor: Int = Color.BLACK,
  val backdropOpacity: Float = 0.16f,
  val borderColor: Int = Color.TRANSPARENT,
  val borderRadius: Float = 28f,
  val borderWidth: Float = 0f,
  val elevation: Float = 10f,
  val emojiFontSize: Float = 26f,
  val gap: Float = 10f,
  val itemBackgroundColor: Int = Color.TRANSPARENT,
  val itemBorderColor: Int = Color.TRANSPARENT,
  val itemBorderRadius: Float = 20f,
  val itemBorderWidth: Float = 0f,
  val itemSelectedBackgroundColor: Int = defaultSelectedBackground(backgroundColor),
  val itemPressedBackgroundColor: Int = defaultPressedBackground(itemSelectedBackgroundColor),
  val itemSize: Float = defaultItemSize(emojiFontSize),
  val paddingHorizontal: Float = 12f,
  val paddingVertical: Float = 10f,
  val plusBackgroundColor: Int = itemBackgroundColor,
  val plusIconColor: Int = defaultPlusIconColor(backgroundColor),
  val plusPressedBackgroundColor: Int = itemPressedBackgroundColor,
  val shadowColor: Int = Color.BLACK,
  val hoverScale: Float = 1.6f,
  val hoverTranslationY: Float = 14f,
  val hoverLabelBackgroundColor: Int = Color.argb(192, 0, 0, 0),
  val hoverLabelBorderRadius: Float = 10f,
  val hoverLabelColor: Int = Color.WHITE,
  val hoverLabelFontSize: Float = 12f,
  val hoverLabelPaddingHorizontal: Float = 8f,
  val hoverLabelPaddingVertical: Float = 4f,
  val emojiPopScale: Float = DEFAULT_POP_SCALE,
) {
  companion object {
    private val defaults = ReactionPopupStyle()

    fun fromMap(map: Map<String, Any?>?): ReactionPopupStyle {
      // These iOS-only fields still follow the shared style input contract.
      numberParam(map, "shadowOffsetX")
      numberParam(map, "shadowOffsetY")
      numberParam(map, "shadowOpacity")
      numberParam(map, "shadowRadius")

      val parsedEmojiFontSize = floatParam(map, "emojiFontSize", defaults.emojiFontSize)
      val itemSize = floatParam(map, "itemSize", defaultItemSize(parsedEmojiFontSize))
      if (itemSize <= 0f) {
        throw EmojisPopupException(EmojisPopupErrorCode.INVALID_PARAMS, "itemSize must be positive.")
      }
      val backgroundColor = colorParam(map, "backgroundColor", defaults.backgroundColor)
      val itemBackgroundColor = colorParam(map, "itemBackgroundColor", defaults.itemBackgroundColor)
      val itemSelectedBackgroundColor =
        colorParam(map, "itemSelectedBackgroundColor", defaultSelectedBackground(backgroundColor))
      val itemPressedBackgroundColor =
        colorParam(map, "itemPressedBackgroundColor", defaultPressedBackground(itemSelectedBackgroundColor))
      return ReactionPopupStyle(
        backgroundColor = backgroundColor,
        backdropColor = colorParam(map, "backdropColor", defaults.backdropColor),
        backdropOpacity = floatParam(map, "backdropOpacity", defaults.backdropOpacity),
        borderColor = colorParam(map, "borderColor", defaults.borderColor),
        borderRadius = floatParam(map, "borderRadius", defaults.borderRadius),
        borderWidth = floatParam(map, "borderWidth", defaults.borderWidth),
        elevation = floatParam(map, "elevation", defaults.elevation),
        emojiFontSize = parsedEmojiFontSize,
        emojiPopScale = floatParam(map, "emojiPopScale", defaults.emojiPopScale),
        gap = nonnegativeParam(map, "gap", defaults.gap),
        itemBackgroundColor = itemBackgroundColor,
        itemBorderColor = colorParam(map, "itemBorderColor", defaults.itemBorderColor),
        itemBorderRadius = floatParam(map, "itemBorderRadius", defaults.itemBorderRadius),
        itemBorderWidth = floatParam(map, "itemBorderWidth", defaults.itemBorderWidth),
        itemPressedBackgroundColor = itemPressedBackgroundColor,
        itemSelectedBackgroundColor = itemSelectedBackgroundColor,
        itemSize = itemSize,
        paddingHorizontal = nonnegativeParam(map, "paddingHorizontal", defaults.paddingHorizontal),
        paddingVertical = nonnegativeParam(map, "paddingVertical", defaults.paddingVertical),
        plusBackgroundColor = colorParam(map, "plusBackgroundColor", itemBackgroundColor),
        plusIconColor = colorParam(map, "plusIconColor", defaultPlusIconColor(backgroundColor)),
        plusPressedBackgroundColor =
          colorParam(map, "plusPressedBackgroundColor", itemPressedBackgroundColor),
        shadowColor = colorParam(map, "shadowColor", defaults.shadowColor),
        hoverScale = floatParam(map, "hoverScale", defaults.hoverScale),
        hoverTranslationY = floatParam(map, "hoverTranslationY", defaults.hoverTranslationY),
        hoverLabelBackgroundColor =
          colorParam(map, "hoverLabelBackgroundColor", defaults.hoverLabelBackgroundColor),
        hoverLabelBorderRadius = floatParam(map, "hoverLabelBorderRadius", defaults.hoverLabelBorderRadius),
        hoverLabelColor = colorParam(map, "hoverLabelColor", defaults.hoverLabelColor),
        hoverLabelFontSize = floatParam(map, "hoverLabelFontSize", defaults.hoverLabelFontSize),
        hoverLabelPaddingHorizontal =
          floatParam(map, "hoverLabelPaddingHorizontal", defaults.hoverLabelPaddingHorizontal),
        hoverLabelPaddingVertical =
          floatParam(map, "hoverLabelPaddingVertical", defaults.hoverLabelPaddingVertical),
      )
    }
  }
}

data class ReactionPopupShowParams(
  val anchorId: String,
  val items: List<ReactionPopupItemPayload>,
  val selectedId: String?,
  val centerOnScreen: Boolean,
  val dismissOnBackdropPress: Boolean,
  val dismissOnDragOut: Boolean,
  val edgePadding: Float,
  val plusEnabled: Boolean,
  val plusAccessibilityLabel: String,
  val preferredPlacement: ReactionPopupPlacement,
  val showLabels: Boolean,
  val hideLabelsInSafeArea: Boolean,
  val haptics: ReactionPopupHaptics,
  val animation: ReactionPopupAnimation,
  val style: ReactionPopupStyle,
) {
  companion object {
    fun fromMap(map: Map<String, Any?>): ReactionPopupShowParams {
      val anchorId = requiredString(map, "anchorId")
      val rawItems = dictionaryArray(map["items"], "items")
      if (rawItems.isEmpty()) {
        throw EmojisPopupException(
          EmojisPopupErrorCode.EMPTY_ITEMS,
          "Emojis popup requires at least one item.",
        )
      }

      val style = ReactionPopupStyle.fromMap(optionalDictionary(map["style"], "style"))
      return ReactionPopupShowParams(
        anchorId = anchorId,
        items = rawItems.map(ReactionPopupItemPayload::fromMap),
        selectedId = map["selectedId"]?.let { requiredString(map, "selectedId") },
        centerOnScreen = boolParam(map, "centerOnScreen", false),
        dismissOnBackdropPress = boolParam(map, "dismissOnBackdropPress", true),
        dismissOnDragOut = boolParam(map, "dismissOnDragOut", false),
        edgePadding = nonnegativeParam(map, "edgePadding", 12f),
        plusEnabled = boolParam(map, "plusEnabled", false),
        plusAccessibilityLabel = optionalString(map, "plusAccessibilityLabel")?.trim()
          ?.takeIf { it.isNotEmpty() }
          ?: "More reactions",
        preferredPlacement = ReactionPopupPlacement.from(optionalString(map, "preferredPlacement")),
        showLabels = boolParam(map, "showLabels", true),
        hideLabelsInSafeArea = boolParam(map, "hideLabelsInSafeArea", true),
        haptics = ReactionPopupHaptics.fromMap(optionalDictionary(map["haptics"], "haptics")),
        animation = ReactionPopupAnimation.fromMap(
          optionalDictionary(map["animation"], "animation"),
          style.emojiPopScale,
        ),
        style = style,
      )
    }
  }
}

private fun optionalString(map: Map<String, Any?>, key: String): String? {
  val value = map[key] ?: return null
  return value as? String
    ?: throw EmojisPopupException(EmojisPopupErrorCode.INVALID_PARAMS, "$key must be a string.")
}

private fun requiredString(map: Map<String, Any?>, key: String): String =
  optionalString(map, key)?.takeUnless { it.isBlank() }
    ?: throw EmojisPopupException(EmojisPopupErrorCode.INVALID_PARAMS, "$key must be a nonblank string.")

private fun dictionaryArray(value: Any?, key: String): List<Map<String, Any?>> {
  if (value !is List<*>) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be an array of objects.",
    )
  }

  return value.mapIndexed { index, item ->
    optionalDictionary(item, "$key[$index]")
      ?: throw EmojisPopupException(
        EmojisPopupErrorCode.INVALID_PARAMS,
        "$key[$index] must be an object.",
      )
  }
}

private fun optionalDictionary(value: Any?, key: String): Map<String, Any?>? {
  if (value == null) {
    return null
  }

  if (value !is Map<*, *>) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be an object.",
    )
  }

  return buildMap {
    value.forEach { (entryKey, entryValue) ->
      val stringKey = entryKey as? String
        ?: throw EmojisPopupException(
          EmojisPopupErrorCode.INVALID_PARAMS,
          "$key must contain only string keys.",
        )
      put(stringKey, entryValue)
    }
  }
}

private fun colorOrNull(value: String): Int? {
  val hex = value.trim().removePrefix("#")
  if (hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
  // Inputs are RRGGBB(AA) as on iOS; parseColor wants AARRGGBB.
  val expanded = when (hex.length) {
    3 -> "#FF${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
    4 -> "#${hex[3]}${hex[3]}${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
    6 -> "#FF$hex"
    8 -> "#${hex.substring(6, 8)}${hex.substring(0, 6)}"
    else -> return null
  }
  return Color.parseColor(expanded)
}

private fun colorParam(map: Map<String, Any?>?, key: String, default: Int): Int {
  val value = map?.get(key) ?: return default
  if (value !is String) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a hex color string.",
    )
  }
  return colorOrNull(value)
    ?: throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a valid hex color string.",
    )
}

private fun numberParam(map: Map<String, Any?>?, key: String): Double? {
  val value = map?.get(key) ?: return null
  val number = value as? Number
    ?: throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a number.",
    )
  val asDouble = number.toDouble()
  if (!asDouble.toFloat().isFinite()) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a finite number.",
    )
  }
  return asDouble
}

private fun floatParam(map: Map<String, Any?>?, key: String, default: Float): Float =
  numberParam(map, key)?.toFloat() ?: default

private fun nonnegativeParam(map: Map<String, Any?>?, key: String, default: Float): Float {
  val number = numberParam(map, key) ?: return default
  if (number < 0) {
    throw EmojisPopupException(EmojisPopupErrorCode.INVALID_PARAMS, "$key must be nonnegative.")
  }
  return number.toFloat()
}

private fun durationParam(map: Map<String, Any?>?, key: String, default: Long): Long {
  val number = numberParam(map, key) ?: return default
  if (number < 0 || number > Int.MAX_VALUE) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be between 0 and ${Int.MAX_VALUE} milliseconds.",
    )
  }
  return number.toLong()
}

private fun boolParam(map: Map<String, Any?>?, key: String, default: Boolean): Boolean {
  val value = map?.get(key) ?: return default
  return value as? Boolean
    ?: throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a boolean.",
    )
}
