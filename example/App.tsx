import React, { useState } from 'react';
import { ScrollView, StyleSheet, Text, useColorScheme } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { CenteredDemo } from './components/CenteredDemo';
import { ChatInputDemo } from './components/ChatInputDemo';
import { ColorfulDemo } from './components/ColorfulDemo';
import { DarkMinimalDemo } from './components/DarkMinimalDemo';
import { DualModeDemo } from './components/DualModeDemo';
import { EdgeHoverDemo } from './components/EdgeHoverDemo';
import { FacebookStyleDemo } from './components/FacebookStyleDemo';
import { InputDemo } from './components/InputDemo';
import { JsContractDemo } from './components/JsContractDemo';
import { OverflowScrollDemo } from './components/OverflowScrollDemo';
import { ThemeToggle } from './components/ThemeToggle';
import { TrayRenderingDemo } from './components/TrayRenderingDemo';
import { AndroidTrayRenderingDemo } from './components/AndroidTrayRenderingDemo';

export default function App() {
  const systemScheme = useColorScheme();
  const [dark, setDark] = useState(systemScheme === 'dark');

  const bg = dark ? '#121212' : '#F2F2F7';
  const subtitleColor = dark ? '#ABABAB' : '#6E6E73';
  const textColor = dark ? '#FFFFFF' : '#000000';

  return (
    <SafeAreaProvider>
      <SafeAreaView style={[styles.container, { backgroundColor: bg }]}>
        <ScrollView
          contentContainerStyle={styles.scrollContent}
          keyboardShouldPersistTaps="handled"
          showsVerticalScrollIndicator={false}
        >
          <Text style={[styles.title, { color: textColor }]}>expo-native-emojis-popup</Text>
          <Text style={[styles.subtitle, { color: subtitleColor }]}>
            Native emoji reaction popup demos
          </Text>

          <ThemeToggle dark={dark} onToggle={() => setDark((d) => !d)} />

          <OverflowScrollDemo dark={dark} />
          <DualModeDemo dark={dark} />
          <FacebookStyleDemo dark={dark} />
          <DarkMinimalDemo dark={dark} />
          <ColorfulDemo dark={dark} />
          <CenteredDemo dark={dark} />
          <JsContractDemo dark={dark} />
          <InputDemo dark={dark} />
          <TrayRenderingDemo dark={dark} />
          <AndroidTrayRenderingDemo dark={dark} />
          <EdgeHoverDemo dark={dark} />
          <ChatInputDemo dark={dark} />
        </ScrollView>
      </SafeAreaView>
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
  },
  scrollContent: {
    paddingBottom: 48,
    paddingHorizontal: 20,
    paddingTop: 24,
  },
  subtitle: {
    fontSize: 14,
    marginBottom: 20,
    marginTop: 4,
    textAlign: 'center',
  },
  title: {
    fontSize: 24,
    fontWeight: '700',
    textAlign: 'center',
  },
});
