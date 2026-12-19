import React from 'react';
import { DemoCard } from './DemoCard';
import { buildDragParams } from './demoParams';

export function FacebookStyleDemo({ dark }: { dark: boolean }) {
  return (
    <DemoCard
      dark={dark}
      description="Long press and drag to select. Large emojis, rounded tray, hover labels, plus button enabled."
      title="Facebook-style"
      id="facebook"
      mode="drag"
      params={buildDragParams(dark)}
      triggerColor="#1877F2"
      triggerLabel="👍  Long Press Me"
    />
  );
}
