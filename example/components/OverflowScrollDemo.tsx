import React from 'react';
import { DemoCard } from './DemoCard';
import { buildDragParams, EMOJI_ITEMS } from './demoParams';

// Long list so the tray overflows on every device (repro for issue #9).
const OVERFLOW_ITEMS = [
  ...EMOJI_ITEMS,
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

export function OverflowScrollDemo({ dark }: { dark: boolean }) {
  const params = buildDragParams(dark);
  return (
    <DemoCard
      dark={dark}
      description={`${OVERFLOW_ITEMS.length} emojis — overflows the tray. Tap to open and finger-scroll, or long-press and drag to an edge to auto-scroll through every reaction.`}
      title="Overflow + Scroll (24 emojis)"
      id="overflow-scroll"
      mode="both"
      params={{
        ...params,
        animation: { ...params.animation, itemStaggerMs: 12 },
        items: OVERFLOW_ITEMS,
        style: {
          ...params.style,
          backdropColor: '#000000',
          backdropOpacity: dark ? 0.5 : 0.2,
          emojiFontSize: 26,
          gap: 4,
          hoverScale: 1.8,
          hoverTranslationY: 28,
          itemSize: 44,
          paddingHorizontal: 10,
          paddingVertical: 10,
        },
      }}
      triggerColor="#0EA5E9"
      triggerLabel="😍  Tap or Long Press"
    />
  );
}
