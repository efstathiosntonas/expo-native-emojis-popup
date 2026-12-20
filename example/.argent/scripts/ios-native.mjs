import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const udid = process.env.ARGENT_DEVICE_ID;
if (!udid) throw new Error('ARGENT_DEVICE_ID is not set');
const exampleDir = resolve(dirname(fileURLToPath(import.meta.url)), '../..');

function argent(tool, args) {
  const raw = execFileSync('npx', ['argent', 'run', tool, '--udid', udid, '--args', JSON.stringify(args), '--json'], {
    cwd: exampleDir,
    stdio: ['ignore', 'pipe', 'ignore'],
  }).toString();
  return JSON.parse(raw.slice(raw.indexOf('{')));
}

// Frames in points of the visible view with this accessibility identifier, plus the window size.
export function frameOf(identifier) {
  const result = argent('native-find-views', {
    bundleId: 'expo.modules.nativeemojispopup.example',
    identifier,
    includeChildren: false,
  });
  if (result.status !== 'ok') throw new Error(`native-find-views: ${result.status}`);
  const match = result.matches.find((m) => !m.hidden && m.alpha > 0);
  if (!match) throw new Error(`no visible view with id "${identifier}"`);
  const ancestors = match.ancestors ?? [];
  const window = ancestors.find((a) => a.className === 'UIWindow') ?? ancestors[0];
  return { frame: match.screenFrame, ancestors, screen: window.screenFrame };
}

// A no-fling drag at the right margin; dy is the finger travel as a fraction of the screen height.
export function drag(dy) {
  argent('gesture-swipe', {
    fromX: 0.97,
    toX: 0.97,
    fromY: 0.5 - dy / 2,
    toY: 0.5 + dy / 2,
    durationMs: 600,
    momentum: false,
  });
}
