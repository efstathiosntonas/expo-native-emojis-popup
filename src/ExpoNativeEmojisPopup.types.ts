export type NativeReactionPopupItem = {
  id: string;
  emoji: string;
  emoji_name: string;
};

export type NativeReactionPopupPlacement = 'above' | 'below' | 'auto';

export type NativeReactionPopupHaptics = {
  onOpen?: boolean;
  onPlus?: boolean;
  onSelect?: boolean;
};

export type NativeReactionPopupAnimation = {
  emojiPopScale?: number;
  itemStaggerMs?: number;
  openDurationMs?: number;
  trayInitialScale?: number;
};

export type NativeReactionPopupStyle = {
  backgroundColor?: string;
  backdropColor?: string;
  backdropOpacity?: number;
  borderColor?: string;
  borderRadius?: number;
  borderWidth?: number;
  /** Android shadow elevation (set to 0 to disable the shadow). Sets z-position on iOS. */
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

export type ShowReactionPopupParams = {
  anchorId: string;
  items: NativeReactionPopupItem[];
  selectedId?: string | null;
  /** Center on both axes within the safe area, ignoring preferredPlacement. */
  centerOnScreen?: boolean;
  dismissOnBackdropPress?: boolean;
  dismissOnDragOut?: boolean;
  edgePadding?: number;
  plusEnabled?: boolean;
  plusAccessibilityLabel?: string;
  preferredPlacement?: NativeReactionPopupPlacement;
  haptics?: NativeReactionPopupHaptics;
  animation?: NativeReactionPopupAnimation;
  style?: NativeReactionPopupStyle;
  showLabels?: boolean;
  hideLabelsInSafeArea?: boolean;
  /** Runs after dispatch. Callback errors are logged and do not change the show promise. */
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

/** Fired when the user taps (press shorter than the long-press threshold)
 *  while gestureMode="longPressDrag". Use this to open the modal popup
 *  imperatively without relying on Pressable's onPress timing. */
export type TapEvent = {
  nativeEvent: Record<string, never>;
};
