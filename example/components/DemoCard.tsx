import React, { useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { EmojisPopup, EmojisPopupModule } from 'expo-native-emojis-popup';
import type {
  DragSelectEvent,
  NativeReactionPopupItem,
  NativeReactionPopupResult,
} from 'expo-native-emojis-popup';
import type { DemoParams } from './demoParams';
import { sharedStyles } from './sharedStyles';

interface DemoCardProps {
  dark: boolean;
  description: string;
  id: string;
  mode?: 'tap' | 'drag' | 'both';
  params: DemoParams;
  title: string;
  triggerColor: string;
  triggerLabel: string;
}

function formatResult(
  result: Exclude<NativeReactionPopupResult, { type: 'dismiss' }>,
  items: NativeReactionPopupItem[],
  source?: 'tap' | 'drag'
) {
  const suffix = source ? ` (${source})` : '';
  if (result.type === 'plus') return `Plus tapped${suffix}`;
  const item = items.find((item) => item.id === result.id);
  return item ? `${item.emoji}  ${item.emoji_name}${suffix}` : `${result.id}${suffix}`;
}

export function DemoCard({
  dark,
  description,
  id,
  mode = 'tap',
  params,
  title,
  triggerColor,
  triggerLabel,
}: DemoCardProps) {
  const [resultLabel, setResultLabel] = useState('No selection yet');
  const [error, setError] = useState<string | null>(null);
  const popupParams = { ...params, anchorId: `${id}-anchor` };
  const dragEnabled = mode !== 'tap';

  function handleResult(result: NativeReactionPopupResult, source: 'tap' | 'drag') {
    setError(null);
    if (result.type !== 'dismiss') {
      setResultLabel(formatResult(result, params.items, mode === 'both' ? source : undefined));
    }
  }

  async function showPopup() {
    try {
      handleResult(await EmojisPopupModule.show(popupParams), 'tap');
    } catch (cause) {
      const message = cause instanceof Error ? cause.message : String(cause);
      setError(`Could not open reactions. ${message}`);
    }
  }

  function handleDragSelect({ nativeEvent }: DragSelectEvent) {
    handleResult({ type: 'select', id: nativeEvent.id }, 'drag');
  }

  const cardBg = dark ? '#1C1C1E' : '#FFFFFF';
  const resultBg = dark ? '#2C2C2E' : '#F0F0F5';
  const subtitleColor = dark ? '#ABABAB' : '#6E6E73';
  const textColor = dark ? '#FFFFFF' : '#000000';

  return (
    <View style={[sharedStyles.card, { backgroundColor: cardBg }]}>
      <Text style={[sharedStyles.cardTitle, { color: textColor }]}>{title}</Text>
      <Text style={[sharedStyles.cardDescription, { color: subtitleColor }]}>{description}</Text>

      <EmojisPopup
        anchorId={popupParams.anchorId}
        dragParams={dragEnabled ? popupParams : undefined}
        gestureMode={dragEnabled ? 'longPressDrag' : 'none'}
        onDragDismiss={() => setError(null)}
        onDragPlus={() => handleResult({ type: 'plus' }, 'drag')}
        onDragSelect={handleDragSelect}
        onTap={mode === 'both' ? showPopup : undefined}
      >
        <Pressable
          accessibilityLabel={`Open reactions for ${title}`}
          accessibilityRole="button"
          onAccessibilityTap={showPopup}
          onPress={({ nativeEvent }) => {
            // In drag mode the wrapper owns touches. Keyboard and accessibility
            // clicks arrive through Pressable without a touch stream.
            if (!dragEnabled || !nativeEvent.touches) void showPopup();
          }}
          style={({ pressed }) => [
            sharedStyles.triggerButton,
            { backgroundColor: triggerColor, opacity: pressed ? 0.85 : 1 },
          ]}
          testID={`${id}-trigger`}
        >
          <Text style={sharedStyles.triggerText}>{triggerLabel}</Text>
        </Pressable>
      </EmojisPopup>

      <View style={[sharedStyles.resultBox, { backgroundColor: resultBg }]}>
        <Text style={[sharedStyles.resultLabel, { color: subtitleColor }]}>Result</Text>
        <Text
          accessibilityLiveRegion="polite"
          style={[sharedStyles.resultValue, { color: textColor }]}
          testID={`${id}-result`}
        >
          {error ?? resultLabel}
        </Text>
      </View>
    </View>
  );
}
