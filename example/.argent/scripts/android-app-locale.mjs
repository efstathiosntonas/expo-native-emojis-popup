import { execFileSync } from 'node:child_process';

// Sets the example's per-app locale; an RTL locale flips the window and decor direction.
const pkg = 'expo.modules.nativeemojispopup.example';
const serial = process.env.ARGENT_DEVICE_ID;
const locales = process.env.APP_LOCALES ?? '';
if (!serial) throw new Error('ARGENT_DEVICE_ID is not set');
if (!/^[A-Za-z0-9,-]*$/.test(locales)) throw new Error(`invalid APP_LOCALES: ${locales}`);
execFileSync('adb', ['-s', serial, 'shell', `cmd locale set-app-locales ${pkg} --locales '${locales}'`]);
const current = execFileSync('adb', ['-s', serial, 'shell', `cmd locale get-app-locales ${pkg}`]).toString().trim();
const expected = locales ? `[${locales}]` : '[]';
if (!current.endsWith(expected)) throw new Error(`expected app locales ${expected}, got: ${current}`);
globalThis.output.appLocales = locales || 'system';
