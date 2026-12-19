import { requireNativeModule } from 'expo-modules-core';

import type {
  NativeReactionPopupCloseResult,
  NativeReactionPopupResult,
  ShowReactionPopupParams,
} from './ExpoNativeEmojisPopup.types';

interface NativeEmojisPopupModule {
  dismiss(): Promise<void>;
  show(
    params: Omit<ShowReactionPopupParams, 'onOpen' | 'onClose'>
  ): Promise<NativeReactionPopupResult>;
}

export interface EmojisPopupModuleType {
  dismiss(): Promise<void>;
  show(params: ShowReactionPopupParams): Promise<NativeReactionPopupResult>;
}

let cachedModule: NativeEmojisPopupModule | null = null;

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
    try {
      const pending = getModule().show(nativeParams);
      if (onOpen) void notify('onOpen', onOpen);
      result = await pending;
      return result;
    } finally {
      if (onClose) void notify('onClose', onClose, toCloseResult(result));
    }
  },
};

export default EmojisPopupModule;
