"""Development commands for a camera on Wi-Fi with telnet (root, :23) and adb (:5555) up.

Ported from patch/otp.sh. Memory only: nothing here writes to flash.
"""
import re
import socket
import subprocess
import time
from pathlib import Path

from . import patches as patchdefs

APP_PKG = 'io.github.a6000.tweak'
APP_LIB = f'/android/data/lib/{APP_PKG}/lib'
DEV_POKE = '/data/local/tmp/pokemem'
# otp.sh ran the pushed copy as /data/local/tmp/pokemem from telnet; try both views.
DEV_POKE_VIEWS = (f'/android{DEV_POKE}', DEV_POKE)
DATA_DIR = '/android/data/local/a6000tweak'

# ActionOneTouchPlay vtable (0x451740) + 8, as stored in objects (v3.21 viewUnified2.so)
OTP_VPTR_OFF = 0x451748
OTP_LIB = '/usr/lib/viewUnified2.so'

TAG = '@@ '


class Camera:
    def __init__(self, host: str, wait: float = 4):
        self.host = host
        self.wait = wait
        self._poke: str | None = None

    def sh(self, command: str, wait: float | None = None) -> list[str]:
        """Runs a command over telnet; returns the lines it printed with the "@@ " tag.

        Commands spell the tag '@''@' so the echoed input line never matches.
        """
        with socket.create_connection((self.host, 23), timeout=10) as s:
            time.sleep(1)
            # Telnet line ends are CRLF; with a bare LF busybox telnetd runs the command but the
            # shell never sees `exit`, so the session (and its shell) stay alive on the camera.
            s.sendall(command.encode() + b'\r\n')
            time.sleep(self.wait if wait is None else wait)
            s.sendall(b'exit\r\n')
            data = b''
            s.settimeout(3)
            try:
                while chunk := s.recv(65536):
                    data += chunk
            except TimeoutError:
                pass
        data = re.sub(rb'\xff[\xfb-\xfe].|\xff\xfa.*?\xff\xf0', b'', data, flags=re.DOTALL)  # telnet options
        lines = data.decode(errors='replace').replace('\r', '').split('\n')
        return [line[len(TAG):] for line in lines if line.startswith(TAG)]

    def _first_existing(self, *paths: str) -> str | None:
        for path in paths:
            if self.sh(f"[ -f {path} ] && echo '@''@ ok'", 2) == ['ok']:
                return path
        return None

    def poke(self) -> str:
        """Path of pokemem on the camera: the installed app's copy, else a pushed dev copy."""
        if self._poke:
            return self._poke
        if path := self._first_existing(f'{APP_LIB}/libpokemem.so', *DEV_POKE_VIEWS):
            self._poke = path
            return path
        local = Path(patchdefs.REPO, 'build/apk/lib/armeabi/libpokemem.so')
        if not local.exists():
            raise SystemExit(f'{APP_PKG} is not installed and {local} is not built (run make)')
        subprocess.run(['adb', 'connect', f'{self.host}:5555'], capture_output=True, check=False)
        subprocess.run(['adb', '-s', f'{self.host}:5555', 'push', str(local), DEV_POKE], check=True, capture_output=True)
        subprocess.run(['adb', '-s', f'{self.host}:5555', 'shell', f'chmod 755 {DEV_POKE}'], check=True)
        if path := self._first_existing(*DEV_POKE_VIEWS):
            self._poke = path
            return path
        raise SystemExit(f'pushed {DEV_POKE} with adb but telnet cannot see it')

    def locate(self, lib: str) -> list[tuple[int, int]]:
        """(pid, base) of every process mapping lib r-xp at offset 0."""
        out = self.sh(f'for p in /proc/[0-9]*; do l=$(busybox grep "r-xp 00000000 .*{lib}$" $p/maps 2>/dev/null); '
                      '[ -n "$l" ] && echo "@""@ ${p#/proc/} ${l%%-*}"; done')
        return [(int(pid), int(base, 16)) for pid, base in (line.split() for line in out)]

    def read(self, pid: int, addr: int, n: int) -> str:
        out = self.sh(f"{self.poke()} {pid} {addr:#x} {n} 2>&1 | busybox sed 's/^/@''@ /'")
        return out[-1] if out else ''

    def write(self, pid: int, addr: int, expect: bytes, new: bytes) -> list[str]:
        return self.sh(f"{self.poke()} {pid} {addr:#x} {expect.hex()} {new.hex()} 2>&1 | busybox sed 's/^/@''@ /'")


def _one(cam: Camera, lib: str) -> tuple[int, int]:
    found = cam.locate(lib)
    if len(found) != 1:
        raise SystemExit(f'expected exactly one process mapping {lib}, got {found}')
    pid, base = found[0]
    print(f'{lib}: pid={pid} base={base:#x}')
    return pid, base


def check(cam: Camera) -> None:
    for p in patchdefs.load():
        pid, base = _one(cam, p.lib)
        cur = cam.read(pid, base + p.off, len(p.stock))
        state = {p.stock.hex(): 'stock', p.patched.hex(): 'patched'}.get(cur, 'UNEXPECTED (other firmware?)')
        print(f'  {p.name}: {cur} {state}')


def apply(cam: Camera, names: list[str], revert: bool = False) -> None:
    todo = [p for p in patchdefs.load() if not names or p.name in names]
    if names and len(todo) != len(names):
        raise SystemExit(f'unknown patch; have {[p.name for p in patchdefs.load()]}')
    for p in todo:
        pid, base = _one(cam, p.lib)
        frm, to = (p.patched, p.stock) if revert else (p.stock, p.patched)
        cur = cam.read(pid, base + p.off, len(p.stock))
        if cur == to.hex():
            print(f'  {p.name}: already {"stock" if revert else "patched"}')
            continue
        if cur != frm.hex():
            raise SystemExit(f'  {p.name}: unexpected bytes {cur}, not writing')
        cam.write(pid, base + p.off, frm, to)
        cur = cam.read(pid, base + p.off, len(p.stock))
        if cur != to.hex():
            raise SystemExit(f'  {p.name}: verify failed: {cur}')
        print(f'  {p.name}: {cur} {"stock" if revert else "patched"}')


def diag(cam: Camera) -> None:
    """Reads ActionOneTouchPlay's "already fired" flag from im.elf's heap.

    Run after powering on with HDMI connected, before any replug.
    """
    pid, base = _one(cam, OTP_LIB)
    poke = cam.poke()
    vptr = f'{base + OTP_VPTR_OFF:#x}'
    # The camera scans its writable anonymous regions in the background ([heap] first, where
    # small startup allocations live). This busybox has no awk, so regions come from sed.
    maps = f'/proc/{pid}/maps'
    heap = r"busybox sed -n 's/^\([0-9a-f]*-[0-9a-f]*\) rw-p 00000000 00:00 0 *\[heap\] *$/\1/p' " + maps
    anon = r"busybox sed -n 's/^\([0-9a-f]*-[0-9a-f]*\) rw-p 00000000 00:00 0 *$/\1/p' " + maps
    cam.sh(f'busybox rm -f /tmp/otpdiag; ( for r in $({heap}) $({anon}); do echo R $r; '
           f"{poke} {pid} scan 0x${{r%-*}} 0x${{r#*-}} {vptr} 2>&1 | busybox grep -E '^(HIT|ERR)'; done; echo END ) "
           "> /tmp/otpdiag 2>&1 & echo '@''@ started'", 3)
    print(f'scanning im.elf rw regions for vptr {vptr} (on camera, polling)')
    out: list[str] = []
    for _ in range(40):
        out = cam.sh("busybox sed 's/^/@''@ /' /tmp/otpdiag", 3)
        if 'END' in out:
            break
        print(f'\r  {sum(x.startswith("R ") for x in out)} regions done, '
              f'{sum(x.startswith("HIT") for x in out)} hits', end='', flush=True)
    print()
    if 'END' not in out:
        print('warning: scan still running after polling; rerun diag later')
    hits = [x for x in out if x.startswith(('HIT', 'ERR'))]
    print('\n'.join(hits))
    if not any(x.startswith('HIT') for x in hits):
        raise SystemExit('no ActionOneTouchPlay object found')
    # Object layout: +0 vptr, +4 ViewFunctionImplIf*, +8 fired flag (byte).
    for x in hits:
        if x.startswith('HIT'):
            _, addr, data = x.split()
            fired = data[16:18]
            note = 'OneTouchPlay ran (HDMI seen since boot)' if fired == '01' else 'OneTouchPlay has not fired'
            print(f'object {addr}: fired flag = {fired}  -> {note}')


def boot(cam: Camera) -> None:
    """Runs the installed app's power-on script now and prints its log."""
    cam.sh(f'/bin/busybox sh {APP_LIB}/libboot.so telnet', 3)
    log(cam)


def log(cam: Camera) -> None:
    print('\n'.join(cam.sh(f"busybox sed 's/^/@''@ /' {DATA_DIR}/boot.log {DATA_DIR}/boot.conf", 2)))


def shot(path: str, video: str = '/dev/video0') -> None:
    """Saves one frame of the camera's HDMI output from a UVC capture card."""
    # The card needs ~1 s of frames after opening before the picture is valid; keep the 30th.
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-f', 'v4l2', '-input_format', 'mjpeg',
                    '-video_size', '1920x1080', '-i', video, '-frames:v', '30', '-update', '1', '-y', path],
                   check=True)
    print(f'saved {path}')
