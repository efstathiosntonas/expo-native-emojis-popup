import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// Measures elements by id or label; ABOVE_KEYBOARD scrolls one to sit just above the open keyboard.
const serial = process.env.ARGENT_DEVICE_ID;
const key = process.env.TARGETS_KEY;
const above = process.env.ABOVE_KEYBOARD;
const bottomPadDp = Number(process.env.BOTTOM_PAD_DP ?? 0);
const offsetsDp = (process.env.OFFSETS_DP ?? '').split(',').filter(Boolean).map(Number);
if (!serial) throw new Error('ARGENT_DEVICE_ID is not set');
if (!key || !process.env.TARGETS) throw new Error('TARGETS and TARGETS_KEY are required');
const specs = process.env.TARGETS.split(',').map((spec) => {
  const [name, selector] = spec.split('=');
  const [kind, ...rest] = selector.split(':');
  if (!['id', 'text'].includes(kind)) throw new Error(`bad selector: ${spec}`);
  return { name, kind, value: rest.join(':') };
});

const exampleDir = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const argent = (...args) =>
  execFileSync('npx', ['argent', 'run', ...args, '--udid', serial], { cwd: exampleDir, stdio: ['ignore', 'pipe', 'ignore'] }).toString();
const shell = (...args) => execFileSync('adb', ['-s', serial, 'shell', ...args]).toString();
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

const [width, height] = shell('wm', 'size').trim().split('\n').pop().match(/(\d+)x(\d+)/).slice(1).map(Number);
const density = Number(shell('wm', 'density').trim().split('\n').pop().match(/(\d+)\s*$/)[1]) / 160;
const dpX = density / width;
const dpY = density / height;
const round = (v) => Math.round(v * 1000) / 1000;
const escapeRe = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

const box = (line) => {
  const rect = line.match(/\(([\d.]+),([\d.]+),([\d.]+),([\d.]+)\)/);
  if (rect) {
    const [x, y, w, h] = rect.slice(1).map(Number);
    return { x: x + w / 2, y: y + h / 2, top: y, bottom: y + h };
  }
  const point = line.match(/@\(([\d.]+),([\d.]+)\)/);
  if (!point) throw new Error(`no frame in: ${line.trim()}`);
  return { x: +point[1], y: +point[2], top: +point[2], bottom: +point[2] };
};

function measure() {
  const raw = argent('describe', '--raw', '--json');
  const lines = JSON.parse(raw.slice(raw.indexOf('{'))).description.split('\n');
  const found = {};
  for (const { name, kind, value } of specs) {
    const re = kind === 'id' ? new RegExp(`id="${escapeRe(value)}"`) : new RegExp(`^\\s*\\S+ "${escapeRe(value)}"`);
    const line = lines.find((l) => re.test(l));
    if (!line) throw new Error(`${name}: nothing with ${kind} "${value}" on screen`);
    found[name] = box(line);
  }
  return found;
}

// The IME window's touchable region starts at the keyboard's top edge.
async function keyboardTop() {
  for (let i = 0; i < 20; i++) {
    const dump = shell('dumpsys', 'window', 'InputMethod');
    const region = dump.match(/touchable region=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)/);
    if (/isVisible=true/.test(dump) && region && +region[2] > 0) return +region[2] / height;
    await sleep(250);
  }
  throw new Error('the keyboard is not open');
}

let found = measure();
const result = {};
if (above) {
  if (!found[above]) throw new Error(`ABOVE_KEYBOARD names no target: ${above}`);
  const kbTop = await keyboardTop();
  const slop = 8 * dpY;
  // Aim for a 12dp gap; a few dp either way still leaves no room for a tray below.
  const gap = () => (kbTop - (found[above].bottom + bottomPadDp * dpY)) / dpY;
  for (let i = 0; i < 6 && Math.abs(gap() - 12) > 5; i++) {
    const move = Math.max(-0.25, Math.min(0.25, (gap() - 12) * dpY));
    const fromY = Math.min(0.3, kbTop - 0.3);
    const toY = fromY + move + Math.sign(move) * slop;
    const events = [
      { type: 'Down', x: 0.5, y: round(fromY) },
      { type: 'Move', x: 0.5, y: round(toY), delayMs: 300 },
      { type: 'Move', x: 0.5, y: round(toY), delayMs: 400 },
      { type: 'Up', x: 0.5, y: round(toY), delayMs: 50 },
    ];
    argent('gesture-custom', '--events-json', JSON.stringify(events), '--interpolate', '12');
    await sleep(500);
    found = measure();
  }
  if (Math.abs(gap() - 12) > 5) throw new Error(`could not place ${above} above the keyboard (gap ${gap().toFixed(1)}dp)`);
  result.keyboardTop = round(kbTop);
}
for (const [name, b] of Object.entries(found)) {
  result[`${name}X`] = round(b.x);
  result[`${name}Y`] = round(b.y);
  result[`${name}Top`] = round(b.top);
  result[`${name}Bottom`] = round(b.bottom);
  for (const dp of offsetsDp) result[`${name}XPlus${dp}`] = round(b.x + dp * dpX);
}
globalThis.output[key] = result;
