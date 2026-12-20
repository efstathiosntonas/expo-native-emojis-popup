import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// Measures the open tray so drag steps target it by geometry instead of device-specific points.
const serial = process.env.ARGENT_DEVICE_ID;
const triggerId = process.env.TRIGGER_ID;
const key = process.env.TARGETS_KEY;
const itemLabel = process.env.ITEM;
if (!serial) throw new Error('ARGENT_DEVICE_ID is not set');
if (!triggerId || !key) throw new Error('TRIGGER_ID and TARGETS_KEY are required');

const exampleDir = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const raw = execFileSync('npx', ['argent', 'run', 'describe', '--udid', serial], { cwd: exampleDir, stdio: ['ignore', 'pipe', 'ignore'] }).toString();
const lines = JSON.parse(raw.slice(raw.indexOf('{'))).description.split('\n');

const box = (line) => {
  const point = line.match(/@\(([\d.]+),([\d.]+)\)/);
  if (point) return { x: +point[1], y: +point[2], w: 0, h: 0 };
  const rect = line.match(/\(([\d.]+),([\d.]+),([\d.]+),([\d.]+)\)/);
  if (!rect) throw new Error(`no frame in: ${line.trim()}`);
  const [x, y, w, h] = rect.slice(1).map(Number);
  return { x: x + w / 2, y: y + h / 2, w, h, left: x, top: y };
};
const round = (v) => Math.round(v * 1000) / 1000;

const trigger = lines.find((l) => l.includes(`id="${triggerId}"`));
const backdrop = lines.findIndex((l) => l.includes('"Dismiss reactions"'));
if (!trigger || backdrop < 0) throw new Error(`open the ${triggerId} tray first`);
const viewportLine = lines.slice(backdrop).find((l) => l.includes('ScrollView'));
const items = lines.slice(backdrop).filter((l) => l.includes('value="') && l.includes('[clickable]'));
if (!items.length) throw new Error('tray items not found');

const t = box(trigger);
const first = box(items[0]);
const last = box(items[items.length - 1]);
// A tray that fits has no scrollable viewport in the tree, so span its item centres instead.
const xs = items.map((l) => box(l).x);
const step = items.length > 1 ? (Math.max(...xs) - Math.min(...xs)) / (items.length - 1) : 0.1;
const v = viewportLine
  ? box(viewportLine)
  : { x: (Math.min(...xs) + Math.max(...xs)) / 2, y: first.y, w: Math.max(...xs) - Math.min(...xs) + step, h: step, left: Math.min(...xs) - step / 2, top: first.y - step / 2 };
// A finger 2% of the screen inside a viewport edge is in the auto-scroll zone on any width.
const left = v.left + 0.02;
const right = v.left + v.w - 0.02;
const item = itemLabel && items.find((l) => l.includes(`"${itemLabel}"`));
if (itemLabel && !item) throw new Error(`tray item not found: ${itemLabel}`);
const picked = item ? box(item) : first;
globalThis.output[key] = {
  itemX: round(picked.x),
  midItemX: round((t.x + picked.x) / 2),
  triggerX: round(t.x),
  triggerY: round(t.y),
  holdY: round(t.y - 0.001),
  rowY: round(v.y),
  midY: round((t.y + v.y) / 2),
  leftX: round(left),
  rightX: round(right),
  midLeftX: round((t.x + left) / 2),
  midRightX: round((t.x + right) / 2),
  firstX: round(first.x),
  midFirstX: round((t.x + first.x) / 2),
  lastX: round(last.x),
  midLastX: round((t.x + last.x) / 2),
  backdropX: 0.5,
  backdropY: round(v.top > 0.25 ? v.top / 2 + 0.05 : v.top + v.h + 0.15),
};
