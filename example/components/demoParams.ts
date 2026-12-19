import type {
  NativeReactionPopupItem,
  NativeReactionPopupStyle,
  ShowReactionPopupParams,
} from 'expo-native-emojis-popup';

export type DemoParams = Omit<ShowReactionPopupParams, 'anchorId' | 'onOpen' | 'onClose'>;

export const EMOJI_ITEMS: NativeReactionPopupItem[] = [
  { emoji: '\u{1F44D}', emoji_name: 'Like', id: 'like' },
  { emoji: '\u2764\uFE0F', emoji_name: 'Love', id: 'love' },
  { emoji: '\u{1F602}', emoji_name: 'Haha', id: 'haha' },
  { emoji: '\u{1F62E}', emoji_name: 'Wow', id: 'wow' },
  { emoji: '\u{1F622}', emoji_name: 'Sad', id: 'sad' },
  { emoji: '\u{1F621}', emoji_name: 'Angry', id: 'angry' },
];

function buildStyle(isDark: boolean): NativeReactionPopupStyle {
  return {
    backgroundColor: isDark ? '#242526' : '#FFFFFF',
    borderRadius: 28,
    elevation: 8,
    emojiFontSize: 28,
    gap: 2,
    hoverLabelBackgroundColor: isDark ? '#FFFFFFDD' : '#00000099',
    hoverLabelBorderRadius: 10,
    hoverLabelColor: isDark ? '#000000' : '#FFFFFF',
    hoverLabelFontSize: 12,
    hoverLabelPaddingHorizontal: 8,
    hoverLabelPaddingVertical: 4,
    hoverScale: 2.4,
    hoverTranslationY: 64,
    itemPressedBackgroundColor: isDark ? '#3A3B3C' : '#F0F0F0',
    itemSelectedBackgroundColor: isDark ? '#3A3B3C' : '#E8F0FE',
    itemSize: 46,
    paddingHorizontal: 8,
    paddingVertical: 8,
    plusBackgroundColor: isDark ? '#3A3B3C' : '#F0F0F0',
    plusIconColor: isDark ? '#B0B3B8' : '#65676B',
    plusPressedBackgroundColor: isDark ? '#4E4F50' : '#D8D8D8',
    shadowColor: '#000000',
    shadowOffsetY: 4,
    shadowOpacity: isDark ? 0.3 : 0.15,
    shadowRadius: 12,
  };
}

export function buildDragParams(isDark: boolean): DemoParams {
  return {
    animation: {
      emojiPopScale: 1.15,
      itemStaggerMs: 25,
      openDurationMs: 280,
      trayInitialScale: 0.85,
    },
    haptics: { onOpen: true, onPlus: true, onSelect: true },
    items: EMOJI_ITEMS,
    plusAccessibilityLabel: 'More reactions',
    plusEnabled: true,
    preferredPlacement: 'above',
    showLabels: true,
    style: buildStyle(isDark),
  };
}
