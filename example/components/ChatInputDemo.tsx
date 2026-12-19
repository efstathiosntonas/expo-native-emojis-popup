import React, { useState } from 'react';
import { StyleSheet, Text, TextInput, View } from 'react-native';
import { EmojisPopup } from 'expo-native-emojis-popup';
import { buildDragParams, EMOJI_ITEMS } from './demoParams';
import { sharedStyles } from './sharedStyles';

// Rows a chat would show above its focused input; ids are used by the Android e2e flows.
export function ChatInputDemo({ dark }: { dark: boolean }) {
  const [focused, setFocused] = useState(false);
  const [result, setResult] = useState('No selection yet');
  const base = buildDragParams(dark);

  function row(key: 'a' | 'b') {
    const anchorId = `chat-row-${key}`;
    const name = key.toUpperCase();
    return (
      <View style={styles.cell}>
        <EmojisPopup
          anchorId={anchorId}
          dragParams={{ ...base, anchorId, preferredPlacement: 'below' }}
          gestureMode="longPressDrag"
          onDragDismiss={() => setResult(`${name}: dismissed`)}
          onDragPlus={() => setResult(`${name}: plus`)}
          onDragSelect={({ nativeEvent }) => {
            const item = EMOJI_ITEMS.find((candidate) => candidate.id === nativeEvent.id);
            setResult(`${name}: ${item?.emoji_name ?? nativeEvent.id}`);
          }}
        >
          <View style={[styles.bubble, { backgroundColor: '#0EA5E9' }]} testID={`${anchorId}-trigger`}>
            <Text style={sharedStyles.triggerText}>Message {name}</Text>
          </View>
        </EmojisPopup>
      </View>
    );
  }

  const textColor = dark ? '#FFFFFF' : '#000000';
  return (
    <View style={[sharedStyles.card, { backgroundColor: dark ? '#1C1C1E' : '#FFFFFF' }]}>
      <Text style={[sharedStyles.cardTitle, { color: textColor }]}>Chat input</Text>
      <View style={styles.rows}>
        {row('a')}
        {row('b')}
      </View>
      <TextInput
        onBlur={() => setFocused(false)}
        onFocus={() => setFocused(true)}
        placeholder="Message"
        placeholderTextColor="#8E8E93"
        style={[styles.input, { color: textColor, borderColor: dark ? '#3A3A3C' : '#D1D1D6' }]}
        testID="chat-input"
      />
      <Text style={{ color: textColor }} testID="chat-focus">
        {focused ? 'Input focused' : 'Input blurred'}
      </Text>
      <Text style={[sharedStyles.resultValue, { color: textColor }]} testID="chat-result">
        {result}
      </Text>
      <View style={styles.keyboardRoom} />
    </View>
  );
}

const styles = StyleSheet.create({
  bubble: {
    borderRadius: 12,
    paddingHorizontal: 16,
    paddingVertical: 12,
  },
  cell: {
    flex: 1,
  },
  keyboardRoom: {
    height: 420,
  },
  input: {
    borderRadius: 10,
    borderWidth: 1,
    fontSize: 16,
    marginBottom: 8,
    marginTop: 12,
    paddingHorizontal: 12,
    paddingVertical: 10,
  },
  rows: {
    flexDirection: 'row',
    gap: 12,
  },
});
