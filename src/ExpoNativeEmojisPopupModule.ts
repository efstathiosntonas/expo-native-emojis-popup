import { requireNativeModule, type EventSubscription } from 'expo-modules-core';

import type {
  NativeReactionPopupCloseResult,
  NativeReactionPopupResult,
  ShowReactionPopupParams,
} from './ExpoNativeEmojisPopup.types';

interface NativeEmojisPopupModule {
  addListener(event: 'onOpen', listener: (event: { requestId: string }) => void): EventSubscription;
  dismiss(): Promise<void>;
  show(
    params: Omit<ShowReactionPopupParams, 'onOpen' | 'onClose'>,
    requestId: string | null
  ): Promise<NativeReactionPopupResult>;
}

export interface EmojisPopupModuleType {
  dismiss(): Promise<void>;
  show(params: ShowReactionPopupParams): Promise<NativeReactionPopupResult>;
}

let cachedModule: NativeEmojisPopupModule | null = null;
let lastRequestId = 0;

function getModule(): NativeEmojisPopupModule {
  if (cachedModule == null) {
    cachedModule = requireNativeModule<NativeEmojisPopupModule>('ExpoNativeEmojisPopup');
  }

  return cachedModule;
}

function toCloseResult(result: NativeReactionPopupResult): NativeReactionPopupCloseResult {
  if (result.type === 'select') {
    return { type: 'select', id: result.id, cancelled: false };
  }
  if (result.type === 'plus') {
    return { type: 'plus', cancelled: false };
  }
  return { type: 'dismiss', cancelled: true };
}

// A callback typed as returning void can still return a rejected promise.
async function notify<Args extends unknown[]>(
  name: 'onOpen' | 'onClose',
  callback: (...args: Args) => void,
  ...args: Args
) {
  try {
    await callback(...args);
  } catch (error) {
    console.error(`EmojisPopupModule.${name} failed`, error);
  }
}

const EmojisPopupModule: EmojisPopupModuleType = {
  dismiss() {
    return getModule().dismiss();
  },
  async show(params) {
    const { onOpen, onClose, ...nativeParams } = params;
    let result: NativeReactionPopupResult = { type: 'dismiss' };
    let opened: EventSubscription | undefined;
    try {
      const native = getModule();
      let requestId: string | null = null;
      if (onOpen) {
        const id = String(++lastRequestId);
        requestId = id;
        opened = native.addListener('onOpen', (event) => {
          if (event.requestId !== id) return;
          opened?.remove();
          opened = undefined;
          void notify('onOpen', onOpen);
        });
      }
      result = await native.show(nativeParams, requestId);
      return result;
    } finally {
      opened?.remove();
      if (onClose) void notify('onClose', onClose, toCloseResult(result));
    }
  },
};

export default EmojisPopupModule;
