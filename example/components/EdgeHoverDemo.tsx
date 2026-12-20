import React from 'react';
import { DemoCard } from './DemoCard';
import { buildDragParams, EMOJI_ITEMS } from './demoParams';

// Tray that fits the screen, with item and plus chips that grow past its sides on hover.
export function EdgeHoverDemo({ dark }: { dark: boolean }) {
  const params = buildDragParams(dark);
  return (
    <DemoCard
      dark={dark}
      description="Long press and drag to the first item or the plus button. The hovered chip grows past the tray's sides and must draw in full."
      title="Edge Hover"
      id="edge-hover"
      mode="both"
      params={{
        ...params,
        items: EMOJI_ITEMS.slice(0, 5),
        style: { ...params.style, itemBackgroundColor: dark ? '#3A3B3C' : '#F0F0F0' },
      }}
      triggerColor="#0F766E"
      triggerLabel="👈 👉  Tap or Long Press"
    />
  );
}
