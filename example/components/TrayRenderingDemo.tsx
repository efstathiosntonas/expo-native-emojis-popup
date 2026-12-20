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
// Tight padding puts the hovered chip past the tray sides.
const EDGE_STYLE = {
  itemBackgroundColor: '#3A3B3C',
  paddingHorizontal: 2,
  plusBackgroundColor: '#5A5B5C',
};
const EDGE_PARAMS = { ...PARAMS, style: EDGE_STYLE };
const COMPACT_PARAMS = { ...EDGE_PARAMS, items: ITEMS.slice(0, 3) };

export function TrayRenderingDemo({ dark }: { dark: boolean }) {
  return (
    <>
      <DemoCard
        dark={dark}
        description="Every item with tight padding, so the tray scrolls and edge chips lift past its sides."
        id="tray-edge"
        mode="both"
        params={EDGE_PARAMS}
        title="Edge Hover Tray"
        triggerColor="#6B3FA0"
        triggerLabel="Edge Hover Tray"
      />
      <DemoCard
        dark={dark}
        description="Three items and the plus button fit without scrolling."
        id="tray-compact"
        mode="both"
        params={COMPACT_PARAMS}
        title="Compact Tray"
        triggerColor="#2B5F8E"
        triggerLabel="Compact Tray"
      />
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
