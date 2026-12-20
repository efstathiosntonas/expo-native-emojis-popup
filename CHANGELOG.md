# Changelog

## [1.2.0](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.1.5...v1.2.0) (2026-12-20)

### Features

* New `haptics.onHover` option plays a tick each time a drag moves onto another item. It is off by default. ([#20](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/20))
* New `onDragParamsError` prop on `EmojisPopup` reports invalid `dragParams` with the same `{ code, message }` as `show()` rejections. Without a handler, development builds log a warning. ([#20](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/20))
* `EmojisPopup` now passes its `anchorId` into `dragParams`, so you no longer need to repeat it there. ([#20](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/20))

### Bug Fixes

* `onOpen` now runs after the popup is on screen, and it never runs when `show()` rejects. ([#20](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/20))
* Hovered items at the edge of a scrolling tray are no longer clipped. ([#17](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/17), [#19](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/19))
* Default colours now contrast with the tray background, the hover label stays inside the safe area, and the tray mirrors for right-to-left languages on both platforms. ([#17](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/17), [#19](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/19))
* On iOS, Escape and the VoiceOver escape gesture dismiss the tray, and VoiceOver focus returns to the anchor. The tray stays clear of the keyboard, ignores taps until it has opened, and no longer polls 30 times a second while idle. ([#17](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/17), [#18](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/18), [#23](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/23))
* On Android, emoji size no longer scales with the system font size. Elevation, strokes, open timing and edge auto-scroll speed now match iOS. ([#19](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/19))
* On Android, an open tray no longer takes focus from a text field, and Back and Escape still dismiss it. TalkBack treats the tray as a modal. The tray stays clear of the keyboard, a hold allows 20dp of drift as on iOS, a second finger cannot open a second tray, and a long press right after a tray closes opens a new one. ([#21](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/21))

### Example

* New demos and e2e flows for tray rendering, edge hover, right-to-left layout, font scale and chat input. ([#17](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/17), [#19](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/19), [#21](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/21), [#22](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/22), [#23](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/23))

### Upgrading

Rebuild your iOS and Android apps to pick up the native fixes. Three behaviour changes:

* `onOpen` runs slightly later, once the popup is on screen.
* The hover haptic is now off by default. Set `haptics: { onHover: true }` to keep it.
* Invalid `dragParams` log a warning in development builds when no `onDragParamsError` handler is set.

## [1.1.5](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.1.4...v1.1.5) (2026-12-19)

### Bug Fixes

* Keep the hovered emoji and its label aligned with the finger as the tray moves or scrolls. Center the tray on both axes within the safe area when `centerOnScreen` is enabled. ([#14](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/14), [#15](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/15))
* Prevent a dismissed popup from sending a stale event to a recycled list row or changing the next popup’s selection. ([#14](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/14), [#15](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/15))
* On iOS, keep emoji previews visible during the entrance animation and avoid cancelling other touches on the same React Native surface. ([#10](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/10), [#11](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/11), [#12](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/12), [#14](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/14))
* On Android, recognize stationary long presses and prevent duplicate gestures in nested wrappers. Back and Escape dismiss the tray before its containing modal. ([#15](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/15))
* Preserve the native result or error from `show()` when `onOpen` or `onClose` throws or returns a rejected promise. Callback failures are logged separately. ([#13](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/13))

### Example

* Updated all six demos and added Android regression coverage for taps, long presses, drag selection, scrolling and dismissal. ([#16](https://github.com/efstathiosntonas/expo-native-emojis-popup/pull/16))

### Upgrading

Rebuild your iOS and Android apps to pick up the native fixes. Use nonblank IDs and match them exactly, including any surrounding whitespace.

## [1.1.4](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.1.3...v1.1.4) (2026-06-29)

### Bug Fixes

* contain emoji overflow within the popup and keep items reachable ([#9](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/9)) ([49e411c](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/49e411cfc69b7f9426946635d6b5365fbf8141af))

## [1.1.3](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.1.2...v1.1.3) (2026-06-29)

### Bug Fixes

* **android:** avoid re-removing overlay from detach cleanup ([06a34e4](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/06a34e4aee2c89438aa053c07ddaca38950e54f5))
* **android:** fall back to the opposite side when preferred placement does not fit ([2e5af0d](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/2e5af0d357bc41962ca1f2ed3ff3a905bb6df46e))
* **android:** invalidate hover hit-rects when the emoji row scrolls ([884e1ff](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/884e1ff53e4b47d56ab3c2ffba1b7f86e5edf908))
* **android:** only enter drag state after the popup is presented ([f5fbc50](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/f5fbc50226235a4e817983c2b3e0afa964f805a9))
* **android:** read currentActivity on the main thread ([1c3d72a](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/1c3d72a71bcffd097d70cc2847084af78b934e26))
* **android:** reject invalid style, animation, and placement params ([6f05473](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/6f0547314bc0f6587b2f431b04d238cc05ef2717))
* **android:** render item pressed color via a single selection mechanism ([31b0115](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/31b0115354394f9970f0339b658642dadc7617ab))
* **android:** resolve hung show() promise and Activity leak on overlay detach ([41b6e87](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/41b6e87438dd735dbb7e2638a129f3d491c3b921))
* guard drag-to-tap callbacks against a stale overlay ([9d1580e](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/9d1580eaa45d91a5fe9224dd3b05b481da38c84e))
* **ios:** align BELOW placement tie-break with above/auto ([2003efd](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/2003efd0e44fe6052e29b6874dc43adb9febd89a))
* **ios:** cancel the deferred entrance animation on dismiss ([3a94343](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/3a9434363e457d679289383673d0caa22df0e5ff))
* **js:** avoid double onClose when success callback throws ([0933c8d](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/0933c8daec6b178b1e6ed426c5caf46f9a721a4c))
* keep onOpen and onClose symmetric when native show() rejects ([cb16e4d](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/cb16e4dd3050b29285d77f61c6b995e38c25838c))

### Style

* apply prettier formatting to ExpoNativeEmojisPopupModule ([6132261](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/6132261efd1b19a2c27a422500ec49f3db1ec44e))

## [1.1.2](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.1.1...v1.1.2) (2026-05-09)

### Bug Fixes

* **android:** harden reaction popup dismissal ([#8](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/8)) ([d2a6f44](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/d2a6f44b481ac08efc9ad8e2fe9143952537f721))

## [1.1.1](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.1.0...v1.1.1) (2026-05-02)

### Bug Fixes

* **android:** prevent popup overlay freeze ([dfe26c9](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/dfe26c9fdaf1b934884abfbc3eaff8fe3fc573b3))

## [1.1.0](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.0.6...v1.1.0) (2026-04-09)

### Features

* add onTap native event for longPressDrag mode ([#6](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/6)) ([24f51fc](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/24f51fca720fc9d4054bb0b59f8ed93c7ec161d9))

## [1.0.6](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.0.5...v1.0.6) (2026-04-09)

### Bug Fixes

* single-tap on longPressDrag popup opens then immediately closes ([#5](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/5)) ([2dca211](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/2dca211f89ed0f9dac7f8480173d4ea38c9fb560))

### Chores

* bump /example to expo@55, new Arch ([961da22](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/961da2278c4725c8c0f584cc9ec4a333dd65cfd3))

## [1.0.5](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.0.4...v1.0.5) (2026-04-08)

### Chores

* hide labels on safe area clipping ([#4](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/4)) ([341c74c](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/341c74c1a9b003b483c15a75ee45b6cfe35ac379))

## [1.0.4](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.0.3...v1.0.4) (2026-04-08)

## [1.0.3](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.0.2...v1.0.3) (2026-04-06)

### Bug Fixes

* restate [@unchecked](https://github.com/unchecked) Sendable conformance on EmojisPopupError ([#3](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/3)) ([1067cd0](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/1067cd03d71f5bec30aaee6aff8bd582ec514b35))

## [1.0.2](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/v1.0.1...v1.0.2) (2026-04-06)

### Bug Fixes

* clamp hover label to safe area when popup is near top of screen ([#2](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/2)) ([5537933](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/5537933d43661db29a0f2f2487b9136b16a2b3e0))

### Refactoring

* split App.tsx god component into atomic example components ([#1](https://github.com/efstathiosntonas/expo-native-emojis-popup/issues/1)) ([265d777](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/265d777cfb4f436e1c4bfa529086f1c71effbbca))

### Documentation

* refactor `anchorId` definition on declarative usage example ([950d66a](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/950d66ac9c5a86618cb7fae45233d24110b9f493))

## [1.0.1](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/1.0.0...v1.0.1) (2026-04-06)

### Chores

* added `showLabels` prop for on longpress, defaults to true ([0d91bb2](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/0d91bb2390c4f3b5d566164a946dfb6f8af1c34b))

## 1.0.0 (2026-04-06)

### Chores

* added demonstration videos ([404be08](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/404be083bc8854d54d9bd70a1a12a3e26633f316))
* initial commit ([c7a9f07](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/c7a9f0737917dd6da71be6fc3c68f39fe40b5910))
* remove hook from .release-it.json ([f914806](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/f914806c51318aee865954679aa599f27bdc98c4))

## [1.0.1](https://github.com/efstathiosntonas/expo-native-emojis-popup/compare/1.0.0...v1.0.1) (2026-04-06)

### Chores

* added `showLabels` prop for on longpress, defaults to true ([0d91bb2](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/0d91bb2390c4f3b5d566164a946dfb6f8af1c34b))

## 1.0.0 (2026-04-06)

### Chores

* added demonstration videos ([404be08](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/404be083bc8854d54d9bd70a1a12a3e26633f316))
* initial commit ([c7a9f07](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/c7a9f0737917dd6da71be6fc3c68f39fe40b5910))
* remove hook from .release-it.json ([f914806](https://github.com/efstathiosntonas/expo-native-emojis-popup/commit/f914806c51318aee865954679aa599f27bdc98c4))
