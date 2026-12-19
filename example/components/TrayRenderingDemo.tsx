import React from 'react';
import { View } from 'react-native';
import type { NativeReactionPopupItem } from 'expo-native-emojis-popup';
import { DemoCard } from './DemoCard';
import { EMOJI_ITEMS } from './demoParams';

const ITEMS: NativeReactionPopupItem[] = [
  { emoji: '\u2713', emoji_name: 'Check Mark In Plain Text Presentation Style', id: 'check' },
  { emoji: '\u2605', emoji_name: 'Black Star', id: 'star' },
  ...EMOJI_ITEMS,
];

const PARAMS = { items: ITEMS, plusAccessibilityLabel: 'More reactions', plusEnabled: true };

export function TrayRenderingDemo({ dark }: { dark: boolean }) {
  return (
    <>
      <DemoCard
        dark={dark}
        description="Default style, text-style glyphs and a long label on the edge item."
        id="tray-ltr"
        mode="both"
        params={PARAMS}
        title="Default Tray"
        triggerColor="#3A7D44"
        triggerLabel="Default Tray"
      />
      <View style={{ direction: 'rtl' }}>
        <DemoCard
          dark={dark}
          description="The same tray inside a right-to-left subtree."
          id="tray-rtl"
          mode="both"
          params={PARAMS}
          title="Right-to-Left Tray"
          triggerColor="#8E5A2B"
          triggerLabel="RTL Tray"
        />
      </View>
    </>
  );
}
