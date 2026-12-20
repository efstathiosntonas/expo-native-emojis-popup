// Argent's two-finger injection leaves pointers down; stopping the app and a status-bar tap release them.
import { execFileSync } from 'node:child_process';

const serial = process.env.ARGENT_DEVICE_ID;
const adb = (...args) => execFileSync('adb', [...(serial ? ['-s', serial] : []), ...args], { encoding: 'utf8' });
adb('shell', 'am', 'force-stop', 'expo.modules.nativeemojispopup.example');
await new Promise((resolve) => setTimeout(resolve, 1000));
const width = Number(adb('shell', 'wm', 'size').match(/(\d+)x\d+\s*$/)[1]);
adb('shell', 'input', 'tap', String(Math.round(width / 2)), '12');
