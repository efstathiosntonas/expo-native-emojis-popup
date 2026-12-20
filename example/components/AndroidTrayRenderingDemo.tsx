import React from 'react';
import { DemoCard } from './DemoCard';

// Default tray with text-style glyphs and a long first label at the screen edge.
const ITEMS = [
  { emoji: '\u{2714}', emoji_name: 'Check mark with a long label', id: 'check' },
  { emoji: '\u{2764}', emoji_name: 'Text heart', id: 'text-heart' },
  { emoji: '\u{1F44D}', emoji_name: 'Like', id: 'like' },
  { emoji: '\u{1F602}', emoji_name: 'Haha', id: 'haha' },
  { emoji: '\u{1F62E}', emoji_name: 'Wow', id: 'wow' },
  { emoji: '\u{1F622}', emoji_name: 'Sad', id: 'sad' },
  { emoji: '\u{1F621}', emoji_name: 'Angry', id: 'angry' },
  { emoji: '\u{1F389}', emoji_name: 'Party', id: 'party' },
];

export function AndroidTrayRenderingDemo({ dark }: { dark: boolean }) {
  return (
    <DemoCard
      dark={dark}
      description="Library default style with text glyphs and a long first label near the screen edge."
      title="Android Default Tray Rendering"
      id="android-tray-rendering"
      mode="both"
      params={{ items: ITEMS, plusEnabled: true, preferredPlacement: 'above', showLabels: true }}
      triggerColor="#475569"
      triggerLabel="Text glyphs: tap or long press"
    />
  );
}
