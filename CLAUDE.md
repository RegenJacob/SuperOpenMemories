# Sony a6000 (ILCE-6000) firmware 3.21: HDMI → playback fix

## Goal and status
On fw 3.21 the camera jumps from live view to playback ("No memory card. Cannot play.") whenever HDMI output starts. **Fixed, persistent, no flash changes**: the `hdmifix` Android app re-applies a 2-byte patch to the running UI process after every power-on. Verified 2026-11-10 with an HDMI capture card: cold power-on, no app opened, start capture → stays in live view.

**In progress (2026-11-10): `app/` replaces hdmifix and OpenMemories-Tweak.** It is one app (`io.github.a6000.tweak`) with Tweak's features plus power-on actions: Wi-Fi/telnet/ADB flags and memory patches from `app/patches/`. 2026-11-10: installed on the camera next to hdmifix and upstream Tweak. It launches; the Info, Region and Developer tabs and the boot patch work. Not yet checked: our `adbd`, the Wi-Fi/telnet/ADB power-on flags after a power cycle, and the backup write paths (Video/Region/Protection switches). Keep `hdmifix/` until those pass. Plan: `~/.claude/plans/i-want-to-port-melodic-puddle.md`.

Open items:
- If HDMI starts within the first ~2 s after power-on, the patch may not be in place yet.
- Camera canary for the new native code (our `libtweak.so`, `libadbd.so`), then the full checklist in the plan.
- Not ported: Tweak's root protection fallback for Japanese-only (J1) cameras; PMCA-RE's GitHub app list and Sony market client.

## Layout
| Path | What |
|---|---|
| `Makefile` | `make` → `build/a6000tweak.apk`; `install`, `test`, `lint`, `ci`, `stubs` |
| `app/` | The app. Java in `src/`, JNI in `jni/tweak.c`, root power-on script `root/boot.sh`, patch definitions `patches/*.patch` |
| `native/pokemem.c` | Freestanding ARM tool: dump / verified write / scan another process's memory via `/proc/PID/mem` |
| `native/stubs/*.syms`, `mkstubs.py` | Export lists of the camera's Android libc/libcutils/libosal_uipc; the build links against stubs made from them |
| `native/compat.h`, `crt0.S` | Restore Android 2.3 bionic behaviour that NDK 26 headers/crt dropped |
| `native/adbd/` | Vendored AOSP 2.3 adbd sources (Apache-2.0) |
| `host/` | Python package `a6k` (uv): vendored Sony-PMCA-RE USB tools + `a6k cam` (replaces `patch/otp.sh`) + tests |
| `third_party/LICENSES/` | Upstream license notices |
| `patch/patch_onetouchplay.py` | Patches a v3.21 `viewUnified2.so` file (sha256-checked) |
| `patch/otp.sh` | Old host script over telnet; superseded by `a6k cam` |
| `hdmifix/` | Old single-purpose app (prebuilt upstream `libtweak.so`); superseded by `app/` once camera-tested |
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

## Hardware
Source: https://openmemories.readthedocs.io/hardware.html
- **SoC:** CXD90014 "Musashi" (BIONZ X, 4× Cortex-A5). It runs Linux and µITRON, and has an on-chip SA DSP that runs "sabin" programs. The same SoC is in the ILCE-7, RX100M3 and ILCE-6500.
- **Power IC:** "Darwin" MB9AF004BGL (Cortex-M3). It boots the SoC and runs the RTC.
- **DFE:** "Regulus" CXD90027 (ARM core inside, firmware in `dfe.bin`).
- DRAM and NAND are stacked on the SoC as one package (PoP).

## Camera runtime facts
- **UI process:** `im.elf` (root). It was pid 148 with `viewUnified2.so` at `0x1667c000` on every boot so far, but always look it up in `/proc/*/maps`.
- **Access:** only while OpenMemories-Tweak's network is on: telnet `:23` (root busybox 1.13 ash) and adb `:5555` (uid shell). It does not survive a power cycle.
  - busybox 1.13.4: call applets as `busybox X`. It has **no `head`, `tr`, `awk` or `ps`** (full list in `host/tests/test_boot_sh.py`, which enforces it for `boot.sh`). No `dd conv=notrunc`. Use `pokemem` for memory writes.
- **Power-off suspends; power-on resumes.** Android is not booted (`SyncAndroidService :Resume: im_type=N`, same pids), so **BOOT_COMPLETED never fires**.
  - At power-off (`SyncAndroidService.SUSPEND`) app processes are killed and `wpa_supplicant` exits, but the camera's Linux side keeps running: im.elf, root processes and root `logcat` keep going (uptime continues). **Memory patches in im.elf persist across power cycles.**
  - `im_type=8` (only the first power-on after an app install/upgrade): PackageManager re-registers every app ("syncAppsFromFilesystemToRam") and broadcasts `PACKAGE_ADDED` per app plus Sony's `PackageManagerService.intent.action.ACTION_PACKAGE_LIST_ADDED`, about 1.9 s in.
  - `im_type=4` (every normal power-on): **no broadcast an app can receive** until the app menu opens (`com.android.server.DAConnectionManagerService.BootCompleted`). The app's root `watch.sh` follows logcat for `:Resume:` and sends `io.github.a6000.tweak.POWER_ON`; Wi-Fi/telnet/ADB are up ~20 s after power-on, in live view (verified 2026-11-10).
  - `/data/data` is a RAM disk (SharedPreferences are lost).
  - **Don't** `am broadcast` the package-list action by hand: it hung adb and dropped the camera off Wi-Fi.
- **The CPU can't run NEON/VFP code from apps.** Executing it kills the process; the camera then drops to live view and Wi-Fi goes down, which looks like a camera reset. Build camera code with `-mfloat-abi=soft -mfpu=none` (the Makefile does).
- **Camera busybox 1.13.4** (`/bin/busybox`, nflasha7) has no `head`, `tr`, `awk` or `ps`, and its `grep -x`/`-F` don't work. The full applet list is in `host/tests/test_boot_sh.py`.
- **Telnet clients must send CRLF.** With bare LF the shell never sees `exit` and stays alive; repeated probes leaked 150+ shells. Port-probing :23 (`</dev/tcp/…/23`) leaks one shell per probe.
- **Sony's root command runner** (`shell_exec_async`) appears to run one command at a time, so background (`&`) anything slow.
- **Root from an app:** Sony's `shell_exec_async` sends an OSAL message (`0x94020A`, payload `0x940005` + command, ≤255 bytes) to a root daemon that runs the command outside the chroot. It is fire-and-forget. Backup.bin access uses OSAL messages too (`0x3E014D` backup, `0x3E0166` backup_senser). Layouts are from OpenMemories-Platform; our C version is `app/jni/tweak.c`.
  - App libs as root sees them: `/android/data/lib/<pkg>/lib/`. `/data/data/<pkg>/lib` is a chroot-only symlink.
  - New app data: `/android/data/local/a6000tweak/` (`boot.conf`, `boot.log`, `status`). `boot.conf` is written via root shells. `boot.log` is shared: `boot.sh` (root) and the app's `BootReceiver` both append, and the app's Logs tab shows it. hdmifix log: `/android/data/local/tmp/hdmifix.log`.

## Testing with the HDMI capture card
- `/dev/video0` (UVC, MJPEG 1080p). The camera sees "HDMI connected" **when a host starts streaming**, not when the cable goes in.
- The first ~2 frames are junk.
  - Gallery frames are ~45 KB JPEGs; live view is 50–250 KB.
- The jump to playback closes Tweak, so telnet/adb drop. Apply or read state **before** triggering.
- **Repro:** live view → `ffmpeg -f v4l2 -input_format mjpeg -video_size 1920x1080 -i /dev/video0 -t 20 -vf fps=1 f_%02d.jpg`.

## Build and deploy
- `make`: aapt2 (res + R.java) → javac → d8 `--min-api 10` → zip with `lib/armeabi/` (`libtweak.so`, `libadbd.so`, `libpokemem.so`, `libboot.so` = `boot.sh`, `libwatch.so` = `watch.sh`, `libpatches.so` = all `.patch` files) → zipalign → apksigner **v1 only**. Needs `~/Android/Sdk` (build-tools, a platform, NDK 26), `arm-none-eabi-gcc`, and `uv` for tests.
- **Camera native code:** NDK clang with `--target=armv7a-linux-androideabi9 -mfloat-abi=soft -mfpu=none`, `-nostdlib`, linked against `build/stubs/*.so` generated from `native/stubs/*.syms`. Any symbol the camera's 2.3 bionic lacks is a link error.
  - **No NEON/VFP:** the NDK's armv7a default emits NEON even for inlined `memset`, and it kills the app on the camera. Check with `llvm-objdump -d` that our `.so` files contain no `v*` instructions.
  - Executables must be non-PIE (`-no-pie`), with `native/crt0.S` as the entry point (Gingerbread's `__libc_init` structors differ).
  - Shared libs use `--hash-style=sysv --no-rosegment -z norelro`.
  - `native/compat.h` (force-included) maps `signal`→`bsd_signal` and the plain `FD_*` macros.
  - adbd links the camera's own `libcutils.so`.
- Install: `make install` (`CAM=ip`). On a fresh camera use USB: `uv run --project host a6k install -f build/a6000tweak.apk`. Uninstall: `adb uninstall io.github.a6000.tweak`.
- Keep `app/debug.keystore` (and `hdmifix/debug.keystore`): upgrades must be signed with the same key.
- Adding a memory patch = a new `app/patches/<name>.patch` (format documented in `hdmi_onetouchplay.patch`). `boot.sh` applies or reverts it per `boot.conf`, and the Boot tab lists it automatically.

## Environment gotchas
- Bare `python3` is a headroom shim that can fail silently. Use `/usr/bin/python3` (`-I` for firmware data).
- The rtk hook mangles long objdump output. Use `rtk proxy arm-none-eabi-objdump -M force-thumb …`.
- REA: only Hopper is configured. Set `hopper.startup_timeout_ms` ≈ 900000 for 5 MB ARM libs; the cold analysis takes ~4 min.
- Editor clang diagnostics on `pokemem.c` (r0/r7 register names) and `tweak.c` (`jni.h` not found) are host-only noise; the Makefile builds them.
- The rtk hook can swallow output or silently drop `cd` in `cd X && …` chains. Use absolute paths, `/usr/bin/grep`, or `rtk proxy`.
