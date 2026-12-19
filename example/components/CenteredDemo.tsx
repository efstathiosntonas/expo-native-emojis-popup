import React from 'react';
import type { NativeReactionPopupStyle } from 'expo-native-emojis-popup';
import { DemoCard } from './DemoCard';
import { EMOJI_ITEMS } from './demoParams';

function buildStyle(isDark: boolean): NativeReactionPopupStyle {
  return {
    backdropColor: '#000000',
    backdropOpacity: isDark ? 0.5 : 0.35,
    backgroundColor: isDark ? '#2C2C2E' : '#F5F5F5',
    borderRadius: 24,
    elevation: 10,
    emojiFontSize: 26,
    gap: 6,
    hoverLabelBackgroundColor: isDark ? '#FFFFFFDD' : '#333333',
    hoverLabelBorderRadius: 8,
    hoverLabelColor: isDark ? '#000000' : '#FFFFFF',
    hoverLabelFontSize: 13,
    hoverLabelPaddingHorizontal: 10,
    hoverLabelPaddingVertical: 5,
    hoverScale: 1.8,
    hoverTranslationY: 48,
    itemSize: 44,
    paddingHorizontal: 10,
    paddingVertical: 8,
    shadowColor: '#000000',
    shadowOffsetY: 6,
    shadowOpacity: isDark ? 0.4 : 0.2,
    shadowRadius: 16,
  };
}

export function CenteredDemo({ dark }: { dark: boolean }) {
  return (
    <DemoCard
      dark={dark}
      description="The popup is centered in the screen’s safe area. Great for comment-level reactions."
      title="Centered on Screen"
      id="centered"
      params={{
        animation: {
          emojiPopScale: 1.2,
          itemStaggerMs: 30,
          openDurationMs: 300,
          trayInitialScale: 0.8,
        },
        centerOnScreen: true,
        haptics: { onOpen: true, onSelect: true },
        items: EMOJI_ITEMS,
        style: buildStyle(dark),
      }}
      triggerColor="#7E80B6"
      triggerLabel="🎯  Tap Me"
    />
  );
}
