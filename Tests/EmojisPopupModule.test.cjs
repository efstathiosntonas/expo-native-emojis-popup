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
  loadModule(exports, () => ({ requireNativeModule: () => ({ show }) }), {
    error: (_, error) => errors.push(error),
  });
  return { popup: exports.default, errors };
}

const params = { anchorId: 'target', items: [{ id: 'a', emoji: '👍', emoji_name: 'Like' }] };

for (const result of [{ type: 'select', id: 'a' }, { type: 'plus' }, { type: 'dismiss' }]) {
  test(`dispatch, open and close are ordered for ${result.type}`, async () => {
    const calls = [];
    const { popup } = setup(async (nativeParams) => {
      calls.push(nativeParams);
      return result;
    });
    const pending = popup.show({
      ...params,
      onOpen: () => calls.push('open'),
      onClose: (value) => calls.push(value),
    });
    assert.deepEqual(calls, [params, 'open']);
    assert.equal(await pending, result);
    assert.deepEqual(calls, [params, 'open', { ...result, cancelled: result.type === 'dismiss' }]);
  });
}

test('throwing callbacks preserve a native rejection and deliver one close', async () => {
  const failure = Object.assign(new Error('Missing anchor'), { code: 'ANCHOR_NOT_FOUND' });
  const { popup, errors } = setup(() => Promise.reject(failure));
  const closed = [];
  const pending = popup.show({
    ...params,
    onOpen() {
      throw new Error('open');
    },
    onClose(value) {
      closed.push(value);
      throw new Error('close');
    },
  });
  await assert.rejects(pending, (error) => error === failure);
  assert.deepEqual(closed, [{ type: 'dismiss', cancelled: true }]);
  assert.deepEqual(
    errors.map((error) => error.message),
    ['open', 'close']
  );
});

test('async callback rejections are reported separately from successful selection', async () => {
  const result = { type: 'select', id: 'a' };
  const { popup, errors } = setup(async () => result);
  const fail = async () => {
    throw new Error('observer');
  };
  assert.equal(await popup.show({ ...params, onOpen: fail, onClose: fail }), result);
  await new Promise(setImmediate);
  assert.equal(errors.length, 2);
});

test('a synchronous dispatch failure closes without an open notification', async () => {
  const { popup } = setup(() => {
    throw new Error('bridge unavailable');
  });
  const calls = [];
  await assert.rejects(
    popup.show({ ...params, onOpen: () => calls.push('open'), onClose: (r) => calls.push(r) }),
    /bridge unavailable/
  );
  assert.deepEqual(calls, [{ type: 'dismiss', cancelled: true }]);
});
