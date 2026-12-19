import React, { useRef, useState } from 'react';
import { Animated, Pressable, Text, TextInput, View } from 'react-native';
import { EmojisPopup, EmojisPopupModule } from 'expo-native-emojis-popup';
import { buildDragParams } from './demoParams';
import { sharedStyles } from './sharedStyles';

const ANCHOR_ID = 'input-anchor';

export function InputDemo({ dark }: { dark: boolean }) {
  const [result, setResult] = useState('No selection yet');
  const opacity = useRef(new Animated.Value(1)).current;

  async function showPopup() {
    try {
      const promise = EmojisPopupModule.show({
        ...buildDragParams(dark),
        anchorId: ANCHOR_ID,
        dismissOnBackdropPress: false,
        preferredPlacement: 'below',
      });
      // The open popup must survive its anchor fading out.
      Animated.timing(opacity, { duration: 200, toValue: 0, useNativeDriver: true }).start();
      const next = await promise;
      setResult(next.type === 'select' ? `Selected ${next.id}` : next.type);
    } catch (cause) {
      setResult(`Error: ${cause instanceof Error ? cause.message : String(cause)}`);
    } finally {
      opacity.setValue(1);
    }
  }

  const cardBg = dark ? '#1C1C1E' : '#FFFFFF';
  const resultBg = dark ? '#2C2C2E' : '#F0F0F5';
  const subtitleColor = dark ? '#ABABAB' : '#6E6E73';
  const textColor = dark ? '#FFFFFF' : '#000000';

  return (
    <View style={[sharedStyles.card, { backgroundColor: cardBg }]}>
      <Text style={[sharedStyles.cardTitle, { color: textColor }]}>Keyboard + Escape</Text>
      <Text style={[sharedStyles.cardDescription, { color: subtitleColor }]}>
        Opens below its anchor but stays above the keyboard. The backdrop does not close it;
        Escape does. A hidden copy shares the anchor ID.
      </Text>
      <TextInput
        placeholder="Type a message"
        placeholderTextColor={subtitleColor}
        style={{ color: textColor, fontSize: 16, marginBottom: 12, paddingVertical: 8 }}
        testID="input-field"
      />
      <Animated.View style={{ alignSelf: 'flex-start', opacity }}>
        <EmojisPopup anchorId={ANCHOR_ID}>
          <Pressable
            accessibilityRole="button"
            onPress={showPopup}
            style={[sharedStyles.triggerButton, { backgroundColor: '#10B981' }]}
            testID="input-trigger"
          >
            <Text style={sharedStyles.triggerText}>⌨️  Open Below</Text>
          </Pressable>
        </EmojisPopup>
      </Animated.View>
      <View pointerEvents="none" style={{ height: 0, opacity: 0, overflow: 'hidden' }}>
        <EmojisPopup anchorId={ANCHOR_ID}>
          <View style={{ height: 44, width: 120 }} />
        </EmojisPopup>
      </View>
      <View style={[sharedStyles.resultBox, { backgroundColor: resultBg }]}>
        <Text style={[sharedStyles.resultLabel, { color: subtitleColor }]}>Result</Text>
        <Text style={[sharedStyles.resultValue, { color: textColor }]} testID="input-result">
          {result}
        </Text>
      </View>
      {/* Room to scroll the trigger above the keyboard. */}
      <View style={{ height: 190 }} />
    </View>
  );
}
