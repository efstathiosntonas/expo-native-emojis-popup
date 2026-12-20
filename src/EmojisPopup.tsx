import React, { useCallback, useEffect, useMemo } from 'react';

import { requireNativeViewManager } from 'expo-modules-core';

import type {
  DragDismissEvent,
  DragParamsErrorEvent,
  DragPlusEvent,
  DragSelectEvent,
  EmojisPopupDragParams,
  ShowReactionPopupParams,
  TapEvent
} from './ExpoNativeEmojisPopup.types';

export type EmojisPopupProps = {
  anchorId: string;
  children: React.ReactElement;
  dragParams?: EmojisPopupDragParams;
  gestureMode?: 'none' | 'longPressDrag';
  onDragDismiss?: (event: DragDismissEvent) => void;
  /** Without a handler, development builds log a warning instead. */
  onDragParamsError?: (event: DragParamsErrorEvent) => void;
  onDragPlus?: (event: DragPlusEvent) => void;
  onDragSelect?: (event: DragSelectEvent) => void;
  /** A short tap in longPressDrag mode, e.g. to open the popup with show(). */
  onTap?: (event: TapEvent) => void;
};

type NativeViewProps = Omit<
  EmojisPopupProps,
  'children' | 'dragParams' | 'onDragParamsError'
> & {
  collapsable?: boolean;
  children?: React.ReactNode;
  dragParams?: Omit<ShowReactionPopupParams, 'onOpen' | 'onClose'>;
  onDragParamsError: (event: DragParamsErrorEvent) => void;
};

let cachedView: React.ComponentType<NativeViewProps> | null = null;

function getNativeView() {
  if (cachedView == null) {
    cachedView =
      requireNativeViewManager<NativeViewProps>(
        'EmojisPopupWrapper'
      );
  }

  return cachedView;
}

export function EmojisPopup({
  anchorId,
  children,
  dragParams,
  gestureMode = 'none',
  onDragDismiss,
  onDragParamsError,
  onDragPlus,
  onDragSelect,
  onTap
}: EmojisPopupProps) {
  const NativeView = getNativeView();
  const dragEnabled = gestureMode === 'longPressDrag';
  const staleAnchorId = dragParams?.anchorId;

  const nativeDragParams = useMemo(
    () => (dragEnabled && dragParams ? { ...dragParams, anchorId } : undefined),
    [anchorId, dragEnabled, dragParams]
  );

  useEffect(() => {
    if (__DEV__ && staleAnchorId != null && staleAnchorId !== anchorId) {
      console.warn(
        `EmojisPopup: dragParams.anchorId '${staleAnchorId}' is ignored; the anchorId prop '${anchorId}' is used.`
      );
    }
  }, [anchorId, staleAnchorId]);

  const handleDragParamsError = useCallback(
    (event: DragParamsErrorEvent) => {
      if (onDragParamsError) {
        onDragParamsError(event);
      } else if (__DEV__) {
        const { code, message } = event.nativeEvent;
        console.warn(
          `EmojisPopup '${anchorId}': long-press is off because dragParams are invalid (${code}): ${message}`
        );
      }
    },
    [anchorId, onDragParamsError]
  );

  return (
    <NativeView
      anchorId={anchorId}
      collapsable={false}
      dragParams={nativeDragParams}
      gestureMode={gestureMode}
      onDragDismiss={onDragDismiss}
      onDragParamsError={handleDragParamsError}
      onDragPlus={onDragPlus}
      onDragSelect={onDragSelect}
      onTap={onTap}
    >
      {children}
    </NativeView>
  );
}
