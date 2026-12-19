import React from 'react';
import { DemoCard } from './DemoCard';
import { buildDragParams } from './demoParams';

export function DualModeDemo({ dark }: { dark: boolean }) {
  const params = buildDragParams(dark);
  return (
    <DemoCard
      dark={dark}
      description="Tap for instant popup. Long press and drag to select without lifting your finger. Same button, both interactions."
      title="Dual Mode (tap + long-press drag)"
      id="dual-mode"
      mode="both"
      params={{
        ...params,
        style: {
          ...params.style,
          backdropColor: '#000000',
          backdropOpacity: dark ? 0.5 : 0.2,
        },
      }}
      triggerColor="#7C3AED"
      triggerLabel="👍  Tap or Long Press"
    />
  );
}
