const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { test } = require('node:test');
const { compileFunction } = require('node:vm');
const ts = require('typescript');

// Load the current source with a fake Expo bridge. No Metro server or device is needed.
const filename = require.resolve('../src/ExpoNativeEmojisPopupModule.ts');
const { outputText } = ts.transpileModule(readFileSync(filename, 'utf8'), {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
});
const loadModule = compileFunction(outputText, ['exports', 'require', 'console'], { filename });

function setup(show) {
  const exports = {};
  const errors = [];
  const listeners = new Set();
  const native = {
    show: (...args) => show(...args),
    addListener(name, listener) {
      const entry = { name, listener };
      listeners.add(entry);
      return { remove: () => listeners.delete(entry) };
    },
    emit(name, event) {
      for (const entry of [...listeners]) if (entry.name === name) entry.listener(event);
    },
    get listenerCount() {
      return listeners.size;
    },
  };
  loadModule(exports, () => ({ requireNativeModule: () => native }), {
    error: (_, error) => errors.push(error),
  });
  return { popup: exports.default, errors, native };
}

const params = { anchorId: 'target', items: [{ id: 'a', emoji: '👍', emoji_name: 'Like' }] };

for (const result of [{ type: 'select', id: 'a' }, { type: 'plus' }, { type: 'dismiss' }]) {
  test(`dispatch, native open and close are ordered for ${result.type}`, async () => {
    const calls = [];
    const { popup, native } = setup(async (nativeParams, requestId) => {
      calls.push(nativeParams);
      await new Promise(setImmediate);
      native.emit('onOpen', { requestId });
      return result;
    });
    const pending = popup.show({
      ...params,
      onOpen: () => calls.push('open'),
      onClose: (value) => calls.push(value),
    });
    assert.deepEqual(calls, [params]);
    assert.equal(await pending, result);
    assert.deepEqual(calls, [params, 'open', { ...result, cancelled: result.type === 'dismiss' }]);
    assert.equal(native.listenerCount, 0);
  });
}

test('a rejected show never opens and delivers one close', async () => {
  const failure = Object.assign(new Error('Missing anchor'), { code: 'ANCHOR_NOT_FOUND' });
  const { popup, errors, native } = setup(() => Promise.reject(failure));
  const opened = [];
  const closed = [];
  const pending = popup.show({
    ...params,
    onOpen() {
      opened.push('open');
    },
    onClose(value) {
      closed.push(value);
      throw new Error('close');
    },
  });
  await assert.rejects(pending, (error) => error === failure);
  await new Promise(setImmediate);
  assert.deepEqual(opened, []);
  assert.deepEqual(closed, [{ type: 'dismiss', cancelled: true }]);
  assert.deepEqual(
    errors.map((error) => error.message),
    ['close']
  );
  assert.equal(native.listenerCount, 0);
});

test('a throwing onOpen is logged and keeps the result', async () => {
  const result = { type: 'plus' };
  const { popup, errors, native } = setup(async (_, requestId) => {
    native.emit('onOpen', { requestId });
    return result;
  });
  const pending = popup.show({
    ...params,
    onOpen() {
      throw new Error('open');
    },
  });
  assert.equal(await pending, result);
  assert.deepEqual(
    errors.map((error) => error.message),
    ['open']
  );
});

test('each show only opens for its own native request', async () => {
  const requests = [];
  const { popup, native } = setup(
    (_, requestId) => new Promise((resolve) => requests.push({ requestId, resolve }))
  );
  const opened = [];
  const first = popup.show({ ...params, onOpen: () => opened.push('first') });
  const second = popup.show({ ...params, onOpen: () => opened.push('second') });
  assert.equal(requests.length, 2);
  assert.notEqual(requests[0].requestId, requests[1].requestId);
  native.emit('onOpen', { requestId: requests[1].requestId });
  native.emit('onOpen', { requestId: requests[1].requestId });
  await new Promise(setImmediate);
  assert.deepEqual(opened, ['second']);
  requests.forEach(({ resolve }) => resolve({ type: 'dismiss' }));
  await Promise.all([first, second]);
  assert.deepEqual(opened, ['second']);
  assert.equal(native.listenerCount, 0);
});

test('without onOpen no request ID or listener is used', async () => {
  const calls = [];
  const { popup, native } = setup(async (...args) => {
    calls.push(args);
    return { type: 'dismiss' };
  });
  await popup.show(params);
  assert.deepEqual(calls, [[params, null]]);
  assert.equal(native.listenerCount, 0);
});

test('async callback rejections are reported separately from successful selection', async () => {
  const result = { type: 'select', id: 'a' };
  const { popup, errors, native } = setup(async (_, requestId) => {
    native.emit('onOpen', { requestId });
    return result;
  });
  const fail = async () => {
    throw new Error('observer');
  };
  assert.equal(await popup.show({ ...params, onOpen: fail, onClose: fail }), result);
  await new Promise(setImmediate);
  assert.equal(errors.length, 2);
});

test('a synchronous dispatch failure closes without an open notification', async () => {
  const { popup, native } = setup(() => {
    throw new Error('bridge unavailable');
  });
  const calls = [];
  await assert.rejects(
    popup.show({ ...params, onOpen: () => calls.push('open'), onClose: (r) => calls.push(r) }),
    /bridge unavailable/
  );
  assert.deepEqual(calls, [{ type: 'dismiss', cancelled: true }]);
  assert.equal(native.listenerCount, 0);
});
