"""Runs app/root/boot.sh on the host against a fake /proc and a fake pokemem.

"$B applet ..." runs through a fake busybox that only offers the camera's applets and then runs
the host's tool. The camera runs busybox 1.13 ash; we test with whichever POSIX shells are installed.
"""
import shutil
import subprocess

import pytest

from a6k import patches

REPO = patches.REPO
BASE = 0x1667C000
HDMI = next(p for p in patches.load() if p.name == 'hdmi_onetouchplay')
SITE = BASE + HDMI.off

FAKE_POKEMEM = r'''#!/bin/sh
# pokemem PID ADDR LEN | pokemem PID ADDR EXPECT NEW, with memory in $MEM/<decimal addr>
f="$MEM/$2"
if [ $# -eq 3 ]; then cat "$f"; exit; fi
cur=$(cat "$f")
echo "before: $cur"
[ "$cur" = "$3" ] || { echo "ERR: current bytes do not match EXPECT, not writing"; exit 1; }
echo "$4" > "$f"
echo "after:  $4"
echo OK
'''

# Applets in the camera's /bin/busybox (v1.13.4, from fw 3.21 nflasha7). No head, tr, awk or ps.
CAMERA_APPLETS = ['[', '[[', 'ash', 'basename', 'bunzip2', 'bzcat', 'cat', 'chgrp', 'chmod', 'chown', 'chroot', 'cmp', 'cp', 'cpio', 'cut', 'date', 'dd', 'dirname', 'dmesg', 'echo', 'egrep', 'env', 'expr', 'false', 'fgrep', 'freeramdisk', 'ftpget', 'ftpput', 'fuser', 'getty', 'grep', 'gunzip', 'gzip', 'halt', 'ifconfig', 'insmod', 'kill', 'killall', 'klogd', 'ln', 'logger', 'login', 'ls', 'lsmod', 'md5sum', 'mkdir', 'mkfifo', 'mknod', 'mktemp', 'modprobe', 'mount', 'mv', 'pidof', 'ping', 'ping6', 'pivot_root', 'poweroff', 'pwd', 'readlink', 'reboot', 'rm', 'rmdir', 'rmmod', 'route', 'sed', 'sfdisk', 'sh', 'sha1sum', 'sleep', 'sort', 'stty', 'swapoff', 'swapon', 'switch_root', 'sync', 'syslogd', 'tail', 'tar', 'taskset', 'telnet', 'telnetd', 'test', 'touch', 'true', 'umount', 'uname', 'uniq', 'usleep', 'vconfig', 'wc', 'xargs', 'zcat']

FAKE_BUSYBOX = f'''#!/bin/sh
case " {' '.join(CAMERA_APPLETS)} " in
  *" $1 "*) exec "$@" ;;
esac
echo "$1: applet not found" >&2
echo "$1" >> "$MISSING"
exit 127
'''

SHELLS = [s for s in (['dash'], ['busybox', 'ash'], ['bash', '--posix']) if shutil.which(s[0])]


@pytest.fixture(params=SHELLS, ids=lambda s: s[0])
def cam(request, tmp_path):
    lib = tmp_path / 'lib'
    lib.mkdir()
    shutil.copy(REPO / 'app/root/boot.sh', lib / 'libboot.so')
    (lib / 'libpatches.so').write_text(''.join(f.read_text() for f in sorted((REPO / 'app/patches').glob('*.patch'))))
    poke = lib / 'libpokemem.so'
    poke.write_text(FAKE_POKEMEM)
    poke.chmod(0o755)
    bb = tmp_path / 'busybox'
    bb.write_text(FAKE_BUSYBOX)
    bb.chmod(0o755)
    missing = tmp_path / 'missing'
    (tmp_path / 'mem').mkdir()
    proc = tmp_path / 'proc' / '148'
    proc.mkdir(parents=True)
    (proc / 'maps').write_text(f'{BASE:08x}-16b00000 r-xp 00000000 1f:0e 1234       /usr/lib/viewUnified2.so\n')
    (tmp_path / 'proc' / '1').mkdir()
    (tmp_path / 'proc' / '1' / 'maps').write_text('00008000-00010000 r-xp 00000000 1f:0e 1 /sbin/init\n')

    class Cam:
        data = tmp_path / 'data'

        def mem(self, value: bytes | None = None) -> str:
            f = tmp_path / 'mem' / str(SITE)
            if value is not None:
                f.write_text(value.hex() + '\n')
            return f.read_text().strip()

        def conf(self, text: str) -> None:
            self.data.mkdir(exist_ok=True)
            (self.data / 'boot.conf').write_text(text)

        def run(self) -> dict[str, str]:
            env = {'PATH': '/usr/bin:/bin', 'BUSYBOX': str(bb), 'A6K_DIR': str(self.data), 'MISSING': str(missing),
                   'A6K_PROC': str(tmp_path / 'proc'), 'A6K_WAIT': '1', 'MEM': str(tmp_path / 'mem')}
            subprocess.run([*request.param, str(lib / 'libboot.so'), 'test'], env=env, check=True, timeout=30)
            assert not missing.exists(), f'boot.sh used applets the camera lacks: {missing.read_text().split()}'
            status = (self.data / 'status').read_text()
            return dict(line.split('=', 1) for line in status.split())

        def log(self) -> str:
            return (self.data / 'boot.log').read_text()

    return Cam()


def test_applies_by_default_then_idempotent(cam):
    cam.mem(HDMI.stock)
    assert cam.run() == {'hdmi_onetouchplay': 'patched'}
    assert cam.mem() == HDMI.patched.hex()
    assert 'pid 148 base 0x1667c000 -> patched' in cam.log()

    assert cam.run() == {'hdmi_onetouchplay': 'patched'}
    assert cam.log().count('-> patched') == 1


def test_disabled_reverts(cam):
    cam.mem(HDMI.patched)
    cam.conf('wifi=1\npatch_hdmi_onetouchplay=0\n')
    assert cam.run() == {'hdmi_onetouchplay': 'stock'}
    assert cam.mem() == HDMI.stock.hex()


def test_disabled_and_stock_does_nothing(cam):
    cam.mem(HDMI.stock)
    cam.conf('patch_hdmi_onetouchplay=0\n')
    assert cam.run() == {'hdmi_onetouchplay': 'stock'}
    assert '->' not in cam.log()


def test_unexpected_bytes_left_alone(cam):
    cam.mem(bytes(8))
    assert cam.run() == {'hdmi_onetouchplay': 'mismatch'}
    assert cam.mem() == '00' * 8
    assert 'other firmware' in cam.log()


def test_lib_not_mapped(cam, tmp_path):
    shutil.rmtree(tmp_path / 'proc' / '148')
    assert cam.run() == {'hdmi_onetouchplay': 'nolib'}
    assert 'not mapped' in cam.log()


@pytest.mark.parametrize('script', ['boot.sh', 'watch.sh'])
def test_root_scripts_use_camera_applets(script):
    import re
    text = (REPO / 'app/root' / script).read_text()
    used = set(re.findall(r'\$B (\w+)', text))
    assert used, 'no $B applet calls found'
    assert used <= set(CAMERA_APPLETS), f'{script} uses applets the camera lacks: {sorted(used - set(CAMERA_APPLETS))}'
