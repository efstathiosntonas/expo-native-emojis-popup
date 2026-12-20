import { frameOf } from './ios-native.mjs';

// Measures the open tray so drag steps target it by geometry instead of fixed points.
const triggerId = process.env.TRIGGER_ID;
const key = process.env.TARGETS_KEY;
const firstId = process.env.FIRST_ID;
if (!triggerId || !key || !firstId) throw new Error('TRIGGER_ID, TARGETS_KEY and FIRST_ID are required');

const { frame: trigger, screen } = frameOf(triggerId);
const first = frameOf(firstId);
const tray = first.ancestors.find((a) => a.className.endsWith('ReactionPopupContentView'))?.screenFrame;
if (!tray) throw new Error(`open the ${triggerId} tray first`);
const second = process.env.SECOND_ID ? frameOf(process.env.SECOND_ID).frame : null;

const nx = (v) => Math.round((v / screen.width) * 10000) / 10000;
const ny = (v) => Math.round((v / screen.height) * 10000) / 10000;
const cx = (f) => f.x + f.width / 2;
const cy = (f) => f.y + f.height / 2;
const triggerX = cx(trigger);
const triggerY = cy(trigger);
const rowY = cy(tray);
// 8 points inside a tray side is in its auto-scroll zone.
const left = tray.x + 8;
const right = tray.x + tray.width - 8;
const firstX = cx(first.frame);
// A backdrop point in the middle of the larger gap above or below the tray and its trigger.
const top = Math.min(tray.y, trigger.y);
const bottom = Math.max(tray.y + tray.height, trigger.y + trigger.height);
const backdropY = top > screen.height - bottom ? top / 2 : (bottom + screen.height) / 2;
globalThis.output[key] = {
  triggerX: nx(triggerX),
  triggerY: ny(triggerY),
  holdY: ny(triggerY - 1),
  rowY: ny(rowY),
  centerX: nx(cx(tray)),
  midY: ny((triggerY + rowY) / 2),
  leftX: nx(left),
  rightX: nx(right),
  midRightX: nx((triggerX + right) / 2),
  firstX: nx(firstX),
  midFirstX: nx((triggerX + firstX) / 2),
  ...(second && { secondX: nx(cx(second)), midSecondX: nx((triggerX + cx(second)) / 2) }),
  offY: ny(Math.min(triggerY + 100, screen.height - 40)),
  backdropX: 0.5,
  backdropY: ny(backdropY),
};
