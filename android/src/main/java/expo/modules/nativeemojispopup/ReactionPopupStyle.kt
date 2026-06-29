package expo.modules.nativeemojispopup

import android.graphics.Color
import expo.modules.kotlin.exception.CodedException

enum class EmojisPopupErrorCode(val value: String) {
  ANCHOR_NOT_FOUND("ANCHOR_NOT_FOUND"),
  ANCHOR_NOT_MEASURABLE("ANCHOR_NOT_MEASURABLE"),
  EMPTY_ITEMS("EMPTY_ITEMS"),
  INVALID_PARAMS("INVALID_PARAMS"),
  PRESENTATION_FAILED("PRESENTATION_FAILED"),
}

class EmojisPopupException(
  errorCode: EmojisPopupErrorCode,
  message: String,
) : CodedException(errorCode.value, message, null)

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
    fun fromMap(map: Map<String, Any?>): ReactionPopupItemPayload {
      val id = (map["id"] as? String)?.trim().orEmpty()
      val emoji = map["emoji"] as? String ?: ""
      val emojiName = (map["emoji_name"] as? String)?.trim().orEmpty()

      if (id.isEmpty() || emoji.isEmpty() || emojiName.isEmpty()) {
        throw EmojisPopupException(
          EmojisPopupErrorCode.INVALID_PARAMS,
          "Emojis popup items require non-empty id, emoji, and emoji_name.",
        )
      }

      return ReactionPopupItemPayload(
        id = id,
        emoji = emoji,
        emojiName = emojiName,
      )
    }
  }
}

data class ReactionPopupHaptics(
  val onOpen: Boolean = false,
  val onPlus: Boolean = false,
  val onSelect: Boolean = false,
) {
  companion object {
    fun fromMap(map: Map<String, Any?>?): ReactionPopupHaptics =
      ReactionPopupHaptics(
        onOpen = boolParam(map, "onOpen", false),
        onPlus = boolParam(map, "onPlus", false),
        onSelect = boolParam(map, "onSelect", false),
      )
  }
}

data class ReactionPopupAnimation(
  val emojiPopScale: Float = 1.12f,
  val itemStaggerMs: Long = 18L,
  val openDurationMs: Long = 180L,
  val trayInitialScale: Float = 0.96f,
) {
  companion object {
    fun fromMap(map: Map<String, Any?>?): ReactionPopupAnimation =
      ReactionPopupAnimation(
        emojiPopScale = floatParam(map, "emojiPopScale", 1.12f),
        itemStaggerMs = longParam(map, "itemStaggerMs", 18L),
        openDurationMs = longParam(map, "openDurationMs", 180L),
        trayInitialScale = floatParam(map, "trayInitialScale", 0.96f),
      )
  }
}

data class ReactionPopupStyle(
  val backgroundColor: Int = colorOrNull(null) ?: Color.parseColor("#1F1F1F"),
  val backdropColor: Int = colorOrNull(null) ?: Color.BLACK,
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
  val itemPressedBackgroundColor: Int = Color.argb(31, 255, 255, 255),
  val itemSelectedBackgroundColor: Int = Color.argb(36, 255, 255, 255),
  val itemSize: Float = 40f,
  val paddingHorizontal: Float = 12f,
  val paddingVertical: Float = 10f,
  val plusBackgroundColor: Int = Color.argb(20, 255, 255, 255),
  val plusIconColor: Int = Color.parseColor("#AFAFAF"),
  val plusPressedBackgroundColor: Int = Color.argb(41, 255, 255, 255),
  val shadowColor: Int = Color.BLACK,
  val hoverScale: Float = 1.6f,
  val hoverTranslationY: Float = 14f,
  val hoverLabelBackgroundColor: Int = Color.argb(192, 0, 0, 0),
  val hoverLabelBorderRadius: Float = 10f,
  val hoverLabelColor: Int = Color.WHITE,
  val hoverLabelFontSize: Float = 12f,
  val hoverLabelPaddingHorizontal: Float = 8f,
  val hoverLabelPaddingVertical: Float = 4f,
) {
  companion object {
    fun fromMap(map: Map<String, Any?>?): ReactionPopupStyle {
      val parsedEmojiFontSize = floatParam(map, "emojiFontSize", 26f)
      return ReactionPopupStyle(
        backgroundColor = colorParam(map, "backgroundColor", Color.parseColor("#1F1F1F")),
        backdropColor = colorParam(map, "backdropColor", Color.BLACK),
        backdropOpacity = floatParam(map, "backdropOpacity", 0.16f),
        borderColor = colorParam(map, "borderColor", Color.TRANSPARENT),
        borderRadius = floatParam(map, "borderRadius", 28f),
        borderWidth = floatParam(map, "borderWidth", 0f),
        elevation = floatParam(map, "elevation", 10f),
        emojiFontSize = parsedEmojiFontSize,
        gap = floatParam(map, "gap", 10f),
        itemBackgroundColor = colorParam(map, "itemBackgroundColor", Color.TRANSPARENT),
        itemBorderColor = colorParam(map, "itemBorderColor", Color.TRANSPARENT),
        itemBorderRadius = floatParam(map, "itemBorderRadius", 20f),
        itemBorderWidth = floatParam(map, "itemBorderWidth", 0f),
        itemPressedBackgroundColor =
          colorParam(map, "itemPressedBackgroundColor", Color.argb(31, 255, 255, 255)),
        itemSelectedBackgroundColor =
          colorParam(map, "itemSelectedBackgroundColor", Color.argb(36, 255, 255, 255)),
        itemSize = floatParam(map, "itemSize", parsedEmojiFontSize + 16f),
        paddingHorizontal = floatParam(map, "paddingHorizontal", 12f),
        paddingVertical = floatParam(map, "paddingVertical", 10f),
        plusBackgroundColor = colorParam(map, "plusBackgroundColor", Color.argb(20, 255, 255, 255)),
        plusIconColor = colorParam(map, "plusIconColor", Color.parseColor("#AFAFAF")),
        plusPressedBackgroundColor =
          colorParam(map, "plusPressedBackgroundColor", Color.argb(41, 255, 255, 255)),
        shadowColor = colorParam(map, "shadowColor", Color.BLACK),
        hoverScale = floatParam(map, "hoverScale", 1.6f),
        hoverTranslationY = floatParam(map, "hoverTranslationY", 14f),
        hoverLabelBackgroundColor =
          colorParam(map, "hoverLabelBackgroundColor", Color.argb(192, 0, 0, 0)),
        hoverLabelBorderRadius = floatParam(map, "hoverLabelBorderRadius", 10f),
        hoverLabelColor = colorParam(map, "hoverLabelColor", Color.WHITE),
        hoverLabelFontSize = floatParam(map, "hoverLabelFontSize", 12f),
        hoverLabelPaddingHorizontal = floatParam(map, "hoverLabelPaddingHorizontal", 8f),
        hoverLabelPaddingVertical = floatParam(map, "hoverLabelPaddingVertical", 4f),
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
      val anchorId = (map["anchorId"] as? String)?.trim().orEmpty()
      if (anchorId.isEmpty()) {
        throw EmojisPopupException(
          EmojisPopupErrorCode.INVALID_PARAMS,
          "Emojis popup requires a non-empty anchorId.",
        )
      }

      val rawItems = optionalDictionaryArray(map["items"], "items").orEmpty()
      if (rawItems.isEmpty()) {
        throw EmojisPopupException(
          EmojisPopupErrorCode.EMPTY_ITEMS,
          "Emojis popup requires at least one item.",
        )
      }

      return ReactionPopupShowParams(
        anchorId = anchorId,
        items = rawItems.map(ReactionPopupItemPayload::fromMap),
        selectedId = map["selectedId"] as? String,
        centerOnScreen = boolParam(map, "centerOnScreen", false),
        dismissOnBackdropPress = boolParam(map, "dismissOnBackdropPress", true),
        dismissOnDragOut = boolParam(map, "dismissOnDragOut", false),
        edgePadding = floatParam(map, "edgePadding", 12f),
        plusEnabled = boolParam(map, "plusEnabled", false),
        plusAccessibilityLabel = ((map["plusAccessibilityLabel"] as? String)?.trim())
          ?.takeIf { it.isNotEmpty() }
          ?: "More reactions",
        preferredPlacement = placementParam(map),
        showLabels = boolParam(map, "showLabels", true),
        hideLabelsInSafeArea = boolParam(map, "hideLabelsInSafeArea", true),
        haptics = ReactionPopupHaptics.fromMap(optionalDictionary(map["haptics"], "haptics")),
        animation = ReactionPopupAnimation.fromMap(optionalDictionary(map["animation"], "animation")),
        style = ReactionPopupStyle.fromMap(optionalDictionary(map["style"], "style")),
      )
    }
  }
}

private fun optionalDictionaryArray(value: Any?, key: String): List<Map<String, Any?>>? {
  if (value == null) {
    return null
  }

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

private fun colorOrNull(value: String?): Int? {
  val normalized = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val hex = normalized.removePrefix("#")
  // All inputs treated as RRGGBB or RRGGBBAA (matching iOS convention).
  // Color.parseColor expects #AARRGGBB, so we reorder when alpha is present.
  val expanded = when (hex.length) {
    3 -> "#FF${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
    4 -> "#${hex[3]}${hex[3]}${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
    6 -> "#FF$hex"
    8 -> "#${hex.substring(6, 8)}${hex.substring(0, 6)}"
    else -> return null
  }
  return runCatching { Color.parseColor(expanded) }.getOrNull()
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
  if (!asDouble.isFinite()) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a finite number.",
    )
  }
  return asDouble
}

private fun floatParam(map: Map<String, Any?>?, key: String, default: Float): Float =
  numberParam(map, key)?.toFloat() ?: default

private fun longParam(map: Map<String, Any?>?, key: String, default: Long): Long =
  numberParam(map, key)?.toLong() ?: default

private fun boolParam(map: Map<String, Any?>?, key: String, default: Boolean): Boolean {
  val value = map?.get(key) ?: return default
  return value as? Boolean
    ?: throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "$key must be a boolean.",
    )
}

private fun placementParam(map: Map<String, Any?>): ReactionPopupPlacement {
  val value = map["preferredPlacement"] ?: return ReactionPopupPlacement.AUTO
  if (value !is String) {
    throw EmojisPopupException(
      EmojisPopupErrorCode.INVALID_PARAMS,
      "preferredPlacement must be a string.",
    )
  }
  return ReactionPopupPlacement.from(value)
}
