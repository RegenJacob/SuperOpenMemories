# a6k

Host tools for the ILCE-6000. Run from the repo with `uv run --project host a6k ...`.

- **USB** (camera in MTP or mass-storage mode, libusb): `info`, `install -f app.apk`, `updatershell`, `firmware`, `gps`, `wifi`, `stream`, `serviceshell`. Vendored from [Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE) (MIT, `src/a6k/pmca`). It is Linux-only: the Windows/macOS drivers, GUI and app-list download were dropped.
- **Offline:** `apk2spk`, `spk2apk`, `print_backup`.
- **`cam`** (camera on Wi-Fi with telnet running): `check`, `apply`, `revert`, `diag`, `boot`, `log`, `shot`. These are the memory patches from `app/patches/` applied over telnet, plus HDMI capture-card frames.

On Linux, libusb needs access to the camera's USB device. Either run as root, or add a udev rule for vendor `054c`.
