import React, { useMemo, useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { EmojisPopup, EmojisPopupModule } from 'expo-native-emojis-popup';
import type { EmojisPopupDragParams, ShowReactionPopupParams } from 'expo-native-emojis-popup';
import { EMOJI_ITEMS } from './demoParams';
import { sharedStyles } from './sharedStyles';

const ANCHOR_ID = 'contract-anchor';

// Exercises the JS contract: implicit dragParams.anchorId, dragParams errors and onOpen timing.
export function JsContractDemo({ dark }: { dark: boolean }) {
  const [valid, setValid] = useState(true);
  const [result, setResult] = useState('No selection yet');
  const [error, setError] = useState('No dragParams error');
  const [log, setLog] = useState<string[]>([]);

  const dragParams = useMemo<EmojisPopupDragParams>(
    () => ({ items: valid ? EMOJI_ITEMS : [], preferredPlacement: 'below' }),
    [valid]
  );

  async function show(anchorId: string) {
    const entries: string[] = [];
    const push = (entry: string) => {
      entries.push(entry);
      setLog([...entries]);
    };
    const params: ShowReactionPopupParams = {
      anchorId,
      items: EMOJI_ITEMS,
      preferredPlacement: 'below',
      onOpen: () => push('open'),
      onClose: (closed) => push(`close:${closed.type}`),
    };
    setLog([]);
    try {
      push(`resolve:${(await EmojisPopupModule.show(params)).type}`);
    } catch (cause) {
      push(`reject:${(cause as { code?: string }).code ?? 'unknown'}`);
    }
  }

  const cardBg = dark ? '#1C1C1E' : '#FFFFFF';
  const textColor = dark ? '#FFFFFF' : '#000000';
  const button = [sharedStyles.triggerButton, { backgroundColor: '#0F766E', marginTop: 8 }];

  return (
    <View style={[sharedStyles.card, { backgroundColor: cardBg }]}>
      <Text style={[sharedStyles.cardTitle, { color: textColor }]}>JS contract</Text>
      <EmojisPopup
        anchorId={ANCHOR_ID}
        dragParams={dragParams}
        gestureMode="longPressDrag"
        onDragParamsError={({ nativeEvent }) => setError(`${nativeEvent.code}: ${nativeEvent.message}`)}
        onDragSelect={({ nativeEvent }) => setResult(`drag:${nativeEvent.id}`)}
        onTap={() => void show(ANCHOR_ID)}
      >
        <View style={button} testID="contract-trigger">
          <Text style={sharedStyles.triggerText}>Contract trigger</Text>
        </View>
      </EmojisPopup>
      <Pressable
        onPress={() => {
          setError('No dragParams error');
          setValid((value) => !value);
        }}
        style={button}
        testID="contract-invalid-toggle"
      >
        <Text style={sharedStyles.triggerText}>{valid ? 'Make dragParams invalid' : 'Make dragParams valid'}</Text>
      </Pressable>
      <Pressable onPress={() => void show('contract-missing')} style={button} testID="contract-missing-show">
        <Text style={sharedStyles.triggerText}>Show on a missing anchor</Text>
      </Pressable>
      <Text style={{ color: textColor, marginTop: 8 }} testID="contract-result">{result}</Text>
      <Text style={{ color: textColor, marginTop: 4 }} testID="contract-error">{error}</Text>
      <Text style={{ color: textColor, marginTop: 4 }} testID="contract-log">{log.join(' > ') || 'No show() calls'}</Text>
    </View>
  );
}
