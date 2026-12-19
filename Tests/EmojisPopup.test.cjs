const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { test } = require('node:test');
const { compileFunction } = require('node:vm');
const ts = require('typescript');

// Render the wrapper once with stub hooks and capture the native view's props.
const filename = require.resolve('../src/EmojisPopup.tsx');
const { outputText } = ts.transpileModule(readFileSync(filename, 'utf8'), {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    target: ts.ScriptTarget.ES2022,
    jsx: ts.JsxEmit.React,
  },
});
const loadComponent = compileFunction(outputText, ['exports', 'require', 'console', '__DEV__'], {
  filename,
});

const NativeView = 'EmojisPopupWrapper';
const React = {
  createElement: (type, props, ...children) => ({ type, props: { ...props, children } }),
  useCallback: (callback) => callback,
  useEffect: (effect) => effect(),
  useMemo: (factory) => factory(),
};
React.default = React;

function render(props, { dev = true } = {}) {
  const exports = {};
  const warnings = [];
  const modules = {
    react: React,
    'expo-modules-core': { requireNativeViewManager: () => NativeView },
  };
  loadComponent(exports, (name) => modules[name], { warn: (message) => warnings.push(message) }, dev);
  const element = exports.EmojisPopup({ anchorId: 'row', children: 'child', ...props });
  assert.equal(element.type, NativeView);
  return { native: element.props, warnings };
}

const items = [{ id: 'a', emoji: '👍', emoji_name: 'Like' }];

test('dragParams receive the anchorId prop when they omit it', () => {
  const { native, warnings } = render({ dragParams: { items }, gestureMode: 'longPressDrag' });
  assert.deepEqual(native.dragParams, { items, anchorId: 'row' });
  assert.deepEqual(warnings, []);
});

test('a stale dragParams.anchorId is replaced and reported in development', () => {
  const dragParams = { anchorId: 'old', items };
  const { native, warnings } = render({ dragParams, gestureMode: 'longPressDrag' });
  assert.deepEqual(native.dragParams, { anchorId: 'row', items });
  assert.equal(dragParams.anchorId, 'old');
  assert.equal(warnings.length, 1);
  assert.match(warnings[0], /'old'.*'row'/);
});

test('dragParams are only sent in longPressDrag mode', () => {
  assert.equal(render({ dragParams: { items } }).native.dragParams, undefined);
  assert.equal(render({ dragParams: { items }, gestureMode: 'none' }).native.dragParams, undefined);
});

const errorEvent = { nativeEvent: { code: 'EMPTY_ITEMS', message: 'items must contain at least one reaction' } };

test('native dragParams errors reach onDragParamsError', () => {
  const received = [];
  const { native, warnings } = render({
    dragParams: { items: [] },
    gestureMode: 'longPressDrag',
    onDragParamsError: (event) => received.push(event),
  });
  native.onDragParamsError(errorEvent);
  assert.deepEqual(received, [errorEvent]);
  assert.deepEqual(warnings, []);
});

test('unhandled dragParams errors warn in development only', () => {
  const dev = render({ dragParams: { items: [] }, gestureMode: 'longPressDrag' });
  dev.native.onDragParamsError(errorEvent);
  assert.equal(dev.warnings.length, 1);
  assert.match(dev.warnings[0], /'row'.*EMPTY_ITEMS.*at least one reaction/);

  const release = render({ dragParams: { items: [] }, gestureMode: 'longPressDrag' }, { dev: false });
  release.native.onDragParamsError(errorEvent);
  assert.deepEqual(release.warnings, []);
});
