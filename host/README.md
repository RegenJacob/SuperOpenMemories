# a6k

Host tools for the ILCE-6000. Run from the repo with `uv run --project host a6k ...`.

- **USB** (camera in MTP or mass-storage mode, libusb): `info`, `install -f app.apk`, `updatershell`, `firmware`, `guess_firmware`, `gps`, `wifi`, `stream`, `serviceshell`. Vendored from [Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE) (MIT, `src/a6k/pmca`). It is Linux-only: the Windows/macOS drivers, GUI and app-list download were dropped.
- **Offline:** `apk2spk`, `spk2apk`, `print_backup`.
- **`cam`** (camera on Wi-Fi with telnet running; give its address with `--host` or `CAM`): `check`, `apply`, `revert`, `diag`, `boot`, `log`, `shot`. These apply the memory patches from `app/patches/` over telnet. `shot` saves a frame from an HDMI capture card (UVC, `/dev/video0`) and needs `ffmpeg`.

On Linux, libusb needs access to the camera's USB device. Either run as root, or add a udev rule for vendor `054c`.

`src/a6k/pmca/data/certs/localtest.me.pem` includes a private key. It is upstream's public test certificate for the local fake app store that `install` runs, not a secret.
