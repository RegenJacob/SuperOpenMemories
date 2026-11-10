# Sony a6000 (ILCE-6000) firmware 3.21: HDMI → playback fix

## Goal and status
On fw 3.21 the camera jumps from live view to playback ("No memory card. Cannot play.") whenever HDMI output starts. **Fixed, persistent, no flash changes**: the `hdmifix` Android app re-applies a 2-byte patch to the running UI process after every power-on. Verified 2026-11-10 with an HDMI capture card: cold power-on, no app opened, start capture → stays in live view.

Open items:
- If HDMI starts within the first ~2 s after power-on, the patch may not be in place yet.

## Layout
| Path | What |
|---|---|
| `patch/patch_onetouchplay.py` | Patches a v3.21 `viewUnified2.so` file (sha256-checked) |
| `patch/pokemem.c` | Freestanding ARM tool: dump / verified write / scan another process's memory via `/proc/PID/mem` |
| `patch/otp.sh` | Host script over telnet: `check`, `apply`, `diag` (OneTouchPlay fired-flag), `shot FILE` (capture-card frame) |
| `hdmifix/` | Android 2.3 app that applies the patch on every power-on. `./build.sh` → `hdmifix.apk` |
| `hdmifix/prebuilt/libtweak.so` | From OpenMemories-Tweak (MIT), pulled off the camera. Provides root `Shell.nativeExec` |
| `fw_unpacked/` (ignored) | Decrypted/unpacked 3.21 firmware |
| `repos/` (ignored) | Reference repos: a6000-fw-decomp (nicolvus), sony-a6000-re, sony-a6000-firmware-research, Sony-PMCA-RE, OpenMemories-Tweak |
| `Update_ILCE6000V321.exe` etc. (ignored) | Sony updaters (6300/6500 kept for the TODO idea) |

## Root cause (`/usr/lib/viewUnified2.so`, v3.21, sha256 7fbfa853…5588)
- The `DefRootView` "AlwaysExec" event map dispatches at `0x177290`. **Event 84** runs actions 3, 16, 19.
- Action 19 is `DefRootView::ActionOneTouchPlay`: execute at `0x179120`, vtable `0x451740`, object = {vptr, impl*, fired flag byte}.
- The action reads `model/DISPLAY` param `0x12006007`. If the output type is 4 (HDMI) and the flag is clear, it injects key event `0x15070132` through `InputService::pushFilterEvent`. That key is almost certainly the Playback button, though no table names it. It sets the flag; the flag clears when the output isn't HDMI.
- This is not CEC-gated: CTRL FOR HDMI = Off still jumps.
- The injected key is ignored in menus and Android apps. Only live view reacts.
- Dead end: `ActionOpenPlayIfHdmiLineout` is never constructed.
- Boot checker list: `CheckerBootKey` (check @`0x172194`) → action #2 `ActionSinglePbViewOpen`. This is a separate path, not involved here.

**Patch:** file offset = vaddr `0x17912E`, `73 b9` (`cbnz r3`) → `0e e0` (`b 0x17914e`). Context bytes at `0x17912C`: stock `237a73b9fff7baff`, patched `237a0ee0fff7baff`. It skips only the key injection; the flag bookkeeping still runs.

## Firmware and update process
- **Updater exe:** fwtool.py can't parse the newer wrapper. Carve the DAT (magic `\x89UFU\r\n\x1a\n`, at exe offset `0x80242`), then run `fwtool unpack -f FirmwareData*.dat`. Tools live in `~/repos/_tools/sony/` (venv there).
- **FDAT:** CXD90014 crypter, model `0x41030035`, encrypted but **not signed**. The updater checks CRC32 + size per image in `0701_part_image_sum/part_image.sum` (verified locally), plus model/region and a **strictly higher version**.
- **Partitions:**
  - nflasha1 = factory updater, never rewritten (don't ship `loader_sum`)
  - nflasha3 = kernel
  - nflasha5 = WBI RAM snapshot
  - nflasha7 = rootfs
  - nflasha15 = `/usr` (ext2 read-only, LZPT/"TPZL" container, 2373 × 64 KiB blocks)
  - nflasha16 = Android system
  - nflasha17 = Android `/data` (vfat, writable, persists)
- The patch byte sits in ext2 offset `0x43E792E` = **LZPT block #1086** only.
- **Flash route (not used, assessed):** nicolvus's `a6000-fw-decomp/scripts/gui/build_nflasha15.py` + `build_package_nflasha15.py --base-tar <stock 3.21 firmware.tar> --version 3.22 --sin-wbi`, then flash with `pmca-console firmware`.
  - `--sin-wbi` (drop nflasha5) is mandatory: a modified `/usr` with Sony's snapshot never boots.
  - The hardware decompressor is stricter than software decoders: a bad recompress bricked their 3.25.
  - Recovery when the UI dies = open the camera, solder to SWD pads R4911/R4912, boot the nflasha1 updater.

## Camera runtime facts
- **UI process:** `im.elf` (root). It was pid 148 with `viewUnified2.so` at `0x1667c000` on every boot so far, but always look it up in `/proc/*/maps`.
- **Access:** only while OpenMemories-Tweak's network is on: telnet `:23` (root busybox 1.13 ash) and adb `:5555` (uid shell). It does not survive a power cycle.
  - busybox: call applets as `busybox X` (bare `md5sum`/`head` are missing). No `awk`, no `dd conv=notrunc`. Use `pokemem` for memory writes.
- **Power-on resumes a RAM snapshot.** Android is not booted: `SyncAndroidService :Resume`, same pids. So **BOOT_COMPLETED never fires**.
  - `/data/data` is a RAM disk. PackageManager re-registers every app from flash ("syncAppsFromFilesystemToRam") and re-broadcasts `PACKAGE_ADDED` per app plus Sony's `PackageManagerService.intent.action.ACTION_PACKAGE_LIST_ADDED`, about 1.9 s after power-on. hdmifix listens for these.
  - **Don't** `am broadcast` that list action by hand: it hung adb and dropped the camera off Wi-Fi.
- **Root from an app:** `com.github.ma1co.openmemories.tweak.Shell.nativeExec(cmd)` in `libtweak.so` runs `cmd` as root outside the chroot (Sony `shell_exec_async`). The class/package name must match the JNI symbol.
  - App libs as root sees them: `/android/data/lib/<pkg>/lib/`. `/data/data/<pkg>/lib` is a chroot-only symlink.
  - hdmifix log: `/data/local/tmp/hdmifix.log` (`/android/data/local/tmp/…` from root).

## Testing with the HDMI capture card
- `/dev/video0` (UVC, MJPEG 1080p). The camera sees "HDMI connected" **when a host starts streaming**, not when the cable goes in.
- The first ~2 frames are junk.
  - Gallery frames are ~45 KB JPEGs; live view is 50–250 KB.
- The jump to playback closes Tweak, so telnet/adb drop. Apply or read state **before** triggering.
- **Repro:** live view → `ffmpeg -f v4l2 -input_format mjpeg -video_size 1920x1080 -i /dev/video0 -t 20 -vf fps=1 f_%02d.jpg`.

## Build and deploy
- `hdmifix/build.sh`: javac → d8 `--min-api 10` → aapt2 → zip libs (`libpokemem.so`, `libotpboot.so` = `otp_boot.sh`, `libtweak.so`) → zipalign → apksigner **v1 only**. Needs `~/Android/Sdk` and `arm-none-eabi-gcc`.
- Install: `adb -s 10.0.10.107:5555 install -r hdmifix/hdmifix.apk`. Uninstall: `adb uninstall io.github.a6000.hdmifix`.
- Keep `hdmifix/debug.keystore`: upgrades must be signed with the same key.

## Environment gotchas
- Bare `python3` is a headroom shim that can fail silently. Use `/usr/bin/python3` (`-I` for firmware data).
- The rtk hook mangles long objdump output. Use `rtk proxy arm-none-eabi-objdump -M force-thumb …`.
- REA: only Hopper is configured. Set `hopper.startup_timeout_ms` ≈ 900000 for 5 MB ARM libs; the cold analysis takes ~4 min.
- Editor clang diagnostics on `pokemem.c` (r0/r7 register names) are host-only noise; it builds with arm-none-eabi-gcc.
