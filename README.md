# a6000 HDMI fix

On a Sony a6000 with firmware 3.21, starting HDMI output from live view throws the camera into playback ("No memory card. Cannot play."). This repo has a small fix that stops that.

## What it does
The camera's UI sends itself a fake Playback button press when HDMI output starts. The fix skips that one step by changing 2 bytes in the running UI program's memory. It **never writes to the camera's firmware or flash**. A small app re-applies it automatically after every power-on.

## Requirements
- ILCE-6000 on firmware **3.21**. The fix checks this and does nothing on other versions.
- [OpenMemories: Tweak](https://github.com/ma1co/OpenMemories-Tweak) installed. The fix uses it for root access.

## Install
1. Build the app: `cd hdmifix && ./build.sh` (needs the Android SDK and `arm-none-eabi-gcc`).
2. In Tweak, enable Wi-Fi and ADB, then connect: `adb connect <camera-ip>:5555`
3. `adb install -r hdmifix/hdmifix.apk`
4. Power-cycle the camera. That's it: no app needs to be opened.

To apply it immediately or see its log, open **HDMI Fix** from the camera's application menu.

## Uninstall
`adb uninstall io.github.a6000.hdmifix`, then power-cycle. The camera is back to stock.

## Known limits
- If HDMI starts in the first ~2 seconds after power-on, that first time may still jump to playback.
- Only tested on one camera.

## a6000 Tweak (in testing)
`app/` is a successor that replaces both HDMI Fix and OpenMemories-Tweak with one app. It is built from source here, with no prebuilt binaries. **It has not been tested on a camera yet**; until it has, use HDMI Fix above.

- Tweak's settings: recording limit, all languages, PAL/NTSC selector, protection, Wi-Fi/telnet/ADB.
- A **Boot** tab for things to do at every power-on without opening the app: start Wi-Fi, telnet or ADB, and memory patches like the HDMI fix. Each patch is on by default where noted and can be turned off without a power cycle.
- Build: `make` → `build/a6000tweak.apk` (Android SDK with NDK 26, `arm-none-eabi-gcc`). `make test` runs the host tests (needs `uv`).
- Install over USB with no other app needed: `uv run --project host a6k install -f build/a6000tweak.apk`. Or over Wi-Fi: `make install CAM=<camera-ip>`.
- Uninstall HDMI Fix and Tweak first. Tweak's settings live in the camera's settings store, so they stay.

`host/` holds `a6k`, the host-side tools: the USB app installer and updater shell from Sony-PMCA-RE, plus dev commands. See `host/README.md`.

Based on [OpenMemories-Tweak](https://github.com/ma1co/OpenMemories-Tweak), [OpenMemories-Platform](https://github.com/ma1co/OpenMemories-Platform) and [Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE) (MIT, ma1co), and AOSP adbd (Apache-2.0). Notices are in `third_party/LICENSES/`.

Use at your own risk. Technical details are in `CLAUDE.md`.
