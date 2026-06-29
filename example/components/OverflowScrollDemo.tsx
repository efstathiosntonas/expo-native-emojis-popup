import React, { useCallback, useState } from 'react';
import { Pressable, Text } from 'react-native';
import { EmojisPopup, EmojisPopupModule } from 'expo-native-emojis-popup';
import type {
  NativeReactionPopupItem,
  NativeReactionPopupStyle,
  ShowReactionPopupParams,
} from 'expo-native-emojis-popup';
import { DemoCard } from './DemoCard';
import { sharedStyles } from './sharedStyles';

// Long list so the tray overflows on every device (repro for issue #9).
const EMOJI_ITEMS: NativeReactionPopupItem[] = [
  { emoji: '\u{1F44D}', emoji_name: 'Like', id: 'like' },
  { emoji: '❤️', emoji_name: 'Love', id: 'love' },
  { emoji: '\u{1F602}', emoji_name: 'Haha', id: 'haha' },
  { emoji: '\u{1F62E}', emoji_name: 'Wow', id: 'wow' },
  { emoji: '\u{1F622}', emoji_name: 'Sad', id: 'sad' },
  { emoji: '\u{1F621}', emoji_name: 'Angry', id: 'angry' },
  { emoji: '\u{1F389}', emoji_name: 'Party', id: 'party' },
  { emoji: '\u{1F525}', emoji_name: 'Fire', id: 'fire' },
  { emoji: '\u{1F44F}', emoji_name: 'Clap', id: 'clap' },
  { emoji: '\u{1F64F}', emoji_name: 'Thanks', id: 'thanks' },
  { emoji: '\u{1F4AF}', emoji_name: 'Hundred', id: 'hundred' },
  { emoji: '\u{1F60D}', emoji_name: 'Heart Eyes', id: 'heart-eyes' },
  { emoji: '\u{1F914}', emoji_name: 'Thinking', id: 'thinking' },
  { emoji: '\u{1F60E}', emoji_name: 'Cool', id: 'cool' },
  { emoji: '\u{1F973}', emoji_name: 'Celebrate', id: 'celebrate' },
  { emoji: '\u{1F634}', emoji_name: 'Sleepy', id: 'sleepy' },
  { emoji: '\u{1F92F}', emoji_name: 'Mind Blown', id: 'mind-blown' },
  { emoji: '\u{1F62D}', emoji_name: 'Crying', id: 'crying' },
  { emoji: '\u{1F64C}', emoji_name: 'Raised Hands', id: 'raised-hands' },
  { emoji: '\u{1F4AA}', emoji_name: 'Strong', id: 'strong' },
  { emoji: '✨', emoji_name: 'Sparkles', id: 'sparkles' },
  { emoji: '\u{1F440}', emoji_name: 'Eyes', id: 'eyes' },
  { emoji: '\u{1F680}', emoji_name: 'Rocket', id: 'rocket' },
  { emoji: '\u{1F929}', emoji_name: 'Star Struck', id: 'star-struck' },
];

const ANCHOR_ID = 'overflow-scroll-anchor';

function buildStyle(isDark: boolean): NativeReactionPopupStyle {
  return {
    backdropColor: '#000000',
    backdropOpacity: isDark ? 0.5 : 0.2,
    backgroundColor: isDark ? '#242526' : '#FFFFFF',
    borderRadius: 28,
    elevation: 8,
    emojiFontSize: 26,
    gap: 4,
    hoverLabelBackgroundColor: isDark ? '#FFFFFFDD' : '#00000099',
    hoverLabelBorderRadius: 10,
    hoverLabelColor: isDark ? '#000000' : '#FFFFFF',
    hoverLabelFontSize: 12,
    hoverLabelPaddingHorizontal: 8,
    hoverLabelPaddingVertical: 4,
    hoverScale: 1.8,
    hoverTranslationY: 28,
    itemPressedBackgroundColor: isDark ? '#3A3B3C' : '#F0F0F0',
    itemSelectedBackgroundColor: isDark ? '#3A3B3C' : '#E8F0FE',
    itemSize: 44,
    paddingHorizontal: 10,
    paddingVertical: 10,
    plusBackgroundColor: isDark ? '#3A3B3C' : '#F0F0F0',
    plusIconColor: isDark ? '#B0B3B8' : '#65676B',
    plusPressedBackgroundColor: isDark ? '#4E4F50' : '#D8D8D8',
    shadowColor: '#000000',
    shadowOffsetY: 4,
    shadowOpacity: isDark ? 0.3 : 0.15,
    shadowRadius: 12,
  };
}

function buildDragParams(isDark: boolean): Omit<ShowReactionPopupParams, 'onOpen' | 'onClose'> {
  return {
    anchorId: ANCHOR_ID,
    animation: {
      emojiPopScale: 1.15,
      itemStaggerMs: 12,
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

type SectionResult =
  | { id: string; source: 'tap' | 'drag'; type: 'select' }
  | { source: 'tap' | 'drag'; type: 'plus' }
  | null;

function toLabel(result: SectionResult): string {
  if (!result) return 'No selection yet';
  const source = result.source === 'tap' ? '(tap)' : '(drag)';
  if (result.type === 'plus') return `Plus tapped ${source}`;
  const item = EMOJI_ITEMS.find((i) => i.id === result.id);
  return item ? `${item.emoji}  ${item.emoji_name} ${source}` : `${result.id} ${source}`;
}

interface OverflowScrollDemoProps {
  dark: boolean;
}

export function OverflowScrollDemo({ dark }: OverflowScrollDemoProps) {
  const [result, setResult] = useState<SectionResult>(null);

  const handleTap = useCallback(async () => {
    const res = await EmojisPopupModule.show({
      anchorId: ANCHOR_ID,
      animation: {
        emojiPopScale: 1.15,
        itemStaggerMs: 12,
        openDurationMs: 280,
        trayInitialScale: 0.85,
      },
      haptics: { onOpen: true, onPlus: true, onSelect: true },
      items: EMOJI_ITEMS,
      plusAccessibilityLabel: 'More reactions',
      plusEnabled: true,
      preferredPlacement: 'above',
      showLabels: true,
      style: buildStyle(dark),
    });

    if (res.type === 'select') {
      setResult({ id: res.id, source: 'tap', type: 'select' });
    } else if (res.type === 'plus') {
      setResult({ source: 'tap', type: 'plus' });
    }
  }, [dark]);

  const handleDragSelect = useCallback(
    (event: { nativeEvent: { id: string } }) => {
      setResult({ id: event.nativeEvent.id, source: 'drag', type: 'select' });
    },
    [],
  );

  const handleDragPlus = useCallback(() => {
    setResult({ source: 'drag', type: 'plus' });
  }, []);

  return (
    <DemoCard
      dark={dark}
      description={`${EMOJI_ITEMS.length} emojis — overflows the tray. Tap to open and finger-scroll, or long-press and drag to an edge to auto-scroll through every reaction.`}
      resultLabel={toLabel(result)}
      title="Overflow + Scroll (24 emojis)"
    >
      <EmojisPopup
        anchorId={ANCHOR_ID}
        dragParams={buildDragParams(dark)}
        gestureMode="longPressDrag"
        onDragDismiss={() => {/* keep last result visible on dismiss */}}
        onDragPlus={handleDragPlus}
        onDragSelect={handleDragSelect}
        onTap={handleTap}
      >
        <Pressable
          style={({ pressed }) => [
            sharedStyles.triggerButton,
            { backgroundColor: '#0EA5E9', opacity: pressed ? 0.85 : 1 },
          ]}
        >
          <Text style={sharedStyles.triggerText}>{'\u{1F60D}'}  Tap or Long Press</Text>
        </Pressable>
      </EmojisPopup>
    </DemoCard>
  );
}
