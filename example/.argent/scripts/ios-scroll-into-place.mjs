import { drag, frameOf } from './ios-native.mjs';

// Scrolls the target's top edge to TARGET_Y (screen fraction) to the pixel, whatever demos surround it.
const id = process.env.TARGET_ID;
const targetY = Number(process.env.TARGET_Y);
if (!id || !(targetY >= 0 && targetY <= 1)) throw new Error('TARGET_ID and TARGET_Y are required');

let { frame, screen } = frameOf(id);
const goal = targetY * screen.height;
const move = (dy) => {
  drag(dy / screen.height);
  const next = frameOf(id).frame;
  const moved = next.y - frame.y;
  if (Math.abs(moved) < 0.5) throw new Error(`${id} stopped at y=${next.y}, wanted ${goal}`);
  frame = next;
  return moved;
};
// Drags are repeatable but lose some points to touch slop: learn it, and back off first when the rest is smaller.
let slop = 10;
for (let i = 0; i < 30 && Math.abs(goal - frame.y) >= 0.2; i++) {
  if (Math.abs(goal - frame.y) < 20) move(-Math.sign(goal - frame.y) * 70);
  const error = goal - frame.y;
  const finger = (Math.sign(error) * (Math.min(Math.abs(error), 600) + slop)) / 0.976;
  slop = Math.abs(finger) * 0.976 - Math.abs(move(finger));
}
if (Math.abs(goal - frame.y) >= 0.2) throw new Error(`${id} at y=${frame.y}, wanted ${goal}`);
globalThis.output[id] = { y: frame.y };
