import React from 'react';
import type { NativeReactionPopupStyle } from 'expo-native-emojis-popup';
import { DemoCard } from './DemoCard';
import { EMOJI_ITEMS } from './demoParams';

function buildStyle(isDark: boolean): NativeReactionPopupStyle {
  return {
    backgroundColor: isDark ? '#3D1F2B' : '#FFF0F5',
    borderColor: '#FF69B4',
    borderRadius: 22,
    borderWidth: 2,
    elevation: 6,
    emojiFontSize: 22,
    gap: 4,
    hoverLabelBackgroundColor: isDark ? '#FFB6C1' : '#FF69B4',
    hoverLabelBorderRadius: 8,
    hoverLabelColor: isDark ? '#1A0A10' : '#FFFFFF',
    hoverLabelFontSize: 13,
    hoverLabelPaddingHorizontal: 10,
    hoverLabelPaddingVertical: 4,
    hoverScale: 2.0,
    hoverTranslationY: 56,
    itemBorderColor: isDark ? '#FF69B480' : '#FFB6C1',
    itemBorderRadius: 14,
    itemBorderWidth: 1.5,
    itemPressedBackgroundColor: '#FF69B4',
    itemSize: 40,
    paddingHorizontal: 8,
    paddingVertical: 8,
    plusBackgroundColor: isDark ? '#5C2D42' : '#FFB6C1',
    plusIconColor: isDark ? '#FF69B4' : '#FF1493',
    plusPressedBackgroundColor: '#FF69B4',
    shadowColor: '#FF1493',
    shadowOffsetY: 3,
    shadowOpacity: isDark ? 0.4 : 0.25,
    shadowRadius: 10,
  };
}

export function ColorfulDemo({ dark }: { dark: boolean }) {
  return (
    <DemoCard
      dark={dark}
      description="Vibrant pink borders, slow stagger animation, big pop scale. Plus button with custom colors."
      title="Colorful / Playful"
      id="colorful"
      params={{
        animation: {
          emojiPopScale: 1.35,
          itemStaggerMs: 40,
          openDurationMs: 350,
          trayInitialScale: 0.7,
        },
        haptics: { onOpen: true, onPlus: true, onSelect: true },
        items: EMOJI_ITEMS,
        plusAccessibilityLabel: 'Add custom reaction',
        plusEnabled: true,
        preferredPlacement: 'above',
        style: buildStyle(dark),
      }}
      triggerColor="#FF69B4"
      triggerLabel="🌈  Tap Me"
    />
  );
}
