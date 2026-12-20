/** Use nonblank strings for all three fields. Native builds trim the display name. */
export type NativeReactionPopupItem = {
  id: string;
  emoji: string;
  emoji_name: string;
};

/** 'above' is an alias of 'auto': above the anchor when it fits, otherwise below. */
export type NativeReactionPopupPlacement = 'above' | 'below' | 'auto';

export type NativeReactionPopupHaptics = {
  /** Tick each time a drag moves onto another item. Defaults to false. */
  onHover?: boolean;
  onOpen?: boolean;
  onPlus?: boolean;
  onSelect?: boolean;
};

/** Keep itemStaggerMs and openDurationMs between 0 and 2,147,483,647 ms inclusive. */
export type NativeReactionPopupAnimation = {
  emojiPopScale?: number;
  itemStaggerMs?: number;
  openDurationMs?: number;
  trayInitialScale?: number;
};

/**
 * Use hex colors (RGB, RGBA, RRGGBB or RRGGBBAA, with an optional leading #).
 * Use a positive itemSize and nonnegative gap, paddingHorizontal and paddingVertical.
 */
export type NativeReactionPopupStyle = {
  backgroundColor?: string;
  backdropColor?: string;
  backdropOpacity?: number;
  borderColor?: string;
  borderRadius?: number;
  borderWidth?: number;
  /** Android shadow elevation (0 disables the shadow). Positive values set z-position on iOS. */
  elevation?: number;
  emojiFontSize?: number;
  emojiPopScale?: number;
  gap?: number;
  itemBackgroundColor?: string;
  itemBorderColor?: string;
  itemBorderRadius?: number;
  itemBorderWidth?: number;
  itemPressedBackgroundColor?: string;
  itemSelectedBackgroundColor?: string;
  itemSize?: number;
  paddingHorizontal?: number;
  paddingVertical?: number;
  plusBackgroundColor?: string;
  plusIconColor?: string;
  plusPressedBackgroundColor?: string;
  /** Shadow color on iOS and Android API 28 and later. */
  shadowColor?: string;
  /** iOS only. */
  shadowOffsetX?: number;
  /** iOS only. */
  shadowOffsetY?: number;
  /** iOS only. */
  shadowOpacity?: number;
  /** iOS only. */
  shadowRadius?: number;
  hoverScale?: number;
  hoverTranslationY?: number;
  hoverLabelBackgroundColor?: string;
  hoverLabelBorderRadius?: number;
  hoverLabelColor?: string;
  hoverLabelFontSize?: number;
  hoverLabelPaddingHorizontal?: number;
  hoverLabelPaddingVertical?: number;
};

/**
 * Use nonblank IDs. Newer native builds preserve surrounding whitespace in IDs.
 * Older builds may trim it. Use numbers that remain finite as 32-bit floats.
 */
export type ShowReactionPopupParams = {
  /** Must match a mounted EmojisPopup anchor, even when centering the tray. */
  anchorId: string;
  /** Provide at least one reaction. */
  items: NativeReactionPopupItem[];
  /** Use the exact item ID. Omit this option or pass null for no selection. */
  selectedId?: string | null;
  /**
   * Newer native builds center the tray on both axes within the safe area
   * and ignore preferredPlacement. Older builds center horizontally and use
   * the anchor and preferredPlacement to position the tray vertically.
   */
  centerOnScreen?: boolean;
  dismissOnBackdropPress?: boolean;
  dismissOnDragOut?: boolean;
  /** Use a nonnegative distance from the safe area edges. */
  edgePadding?: number;
  plusEnabled?: boolean;
  plusAccessibilityLabel?: string;
  /** Defaults to 'auto'. 'above' behaves exactly like 'auto'. */
  preferredPlacement?: NativeReactionPopupPlacement;
  haptics?: NativeReactionPopupHaptics;
  animation?: NativeReactionPopupAnimation;
  style?: NativeReactionPopupStyle;
  showLabels?: boolean;
  hideLabelsInSafeArea?: boolean;
  /** Runs once native has presented the popup, never when show() rejects. Callback errors are logged. */
  onOpen?: () => void;
  /** Runs once, with a cancelled dismissal on failure. Callback errors are logged separately. */
  onClose?: (result: NativeReactionPopupCloseResult) => void;
};

export type NativeReactionPopupCloseResult =
  | { type: 'select'; id: string; cancelled: false }
  | { type: 'plus'; cancelled: false }
  | { type: 'dismiss'; cancelled: true };

export type NativeReactionPopupResult =
  | { type: 'select'; id: string }
  | { type: 'plus' }
  | { type: 'dismiss' };

export type NativeReactionPopupErrorCode =
  | 'ANCHOR_NOT_FOUND'
  | 'ANCHOR_NOT_MEASURABLE'
  | 'EMPTY_ITEMS'
  | 'INVALID_PARAMS'
  | 'PRESENTATION_FAILED';

export type DragSelectEvent = {
  nativeEvent: { id: string };
};

export type DragPlusEvent = {
  nativeEvent: Record<string, never>;
};

export type DragDismissEvent = {
  nativeEvent: Record<string, never>;
};

/** A press shorter than the long-press threshold in longPressDrag mode. */
export type TapEvent = {
  nativeEvent: Record<string, never>;
};

/** Native rejected dragParams, so long-press stays off until they are valid. */
export type DragParamsErrorEvent = {
  nativeEvent: { code: NativeReactionPopupErrorCode; message: string };
};

/** The wrapper sets anchorId to its own prop, so it may be omitted here. */
export type EmojisPopupDragParams = Omit<
  ShowReactionPopupParams,
  'anchorId' | 'onOpen' | 'onClose'
> & {
  anchorId?: string;
};
