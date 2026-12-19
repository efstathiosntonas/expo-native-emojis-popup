import React from 'react';
import type { NativeReactionPopupStyle } from 'expo-native-emojis-popup';
import { DemoCard } from './DemoCard';
import { EMOJI_ITEMS } from './demoParams';

function buildStyle(isDark: boolean): NativeReactionPopupStyle {
  return {
    backdropColor: '#000000',
    backdropOpacity: isDark ? 0.5 : 0.25,
    backgroundColor: '#1F1F1F',
    borderRadius: 14,
    elevation: 4,
    emojiFontSize: 22,
    gap: 4,
    hoverLabelBackgroundColor: '#FFFFFF22',
    hoverLabelBorderRadius: 6,
    hoverLabelColor: '#FFFFFFDD',
    hoverLabelFontSize: 11,
    hoverLabelPaddingHorizontal: 6,
    hoverLabelPaddingVertical: 3,
    hoverScale: 1.6,
    hoverTranslationY: 40,
    itemSize: 38,
    paddingHorizontal: 10,
    paddingVertical: 8,
    shadowColor: '#000000',
    shadowOffsetY: 2,
    shadowOpacity: isDark ? 0.4 : 0.1,
    shadowRadius: 6,
  };
}

export function DarkMinimalDemo({ dark }: { dark: boolean }) {
  return (
    <DemoCard
      dark={dark}
      description="Sleek dark tray, smaller emojis, subtle shadow. No plus button. Standard tap trigger."
      title="Dark Minimal"
      id="dark"
      params={{
        animation: {
          emojiPopScale: 1.05,
          itemStaggerMs: 20,
          openDurationMs: 220,
          trayInitialScale: 0.9,
        },
        haptics: { onOpen: true, onSelect: true },
        items: EMOJI_ITEMS,
        preferredPlacement: 'above',
        style: buildStyle(dark),
      }}
      triggerColor="#1F1F1F"
      triggerLabel="🖤  Tap Me"
    />
  );
}
