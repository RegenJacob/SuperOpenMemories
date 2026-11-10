#!/usr/bin/env python3
"""Disable the HDMI hot-plug "One Touch Play" key injection in ILCE-6000 v3.21 viewUnified2.so.

DefRootView::ActionOneTouchPlay::execute (0x179120) pushes a synthetic key event
(0x15070132) the first time line-out becomes HDMI. Patching the `cbnz r3` that
guards the injection into an unconditional branch skips the injection while
keeping the "already fired" flag bookkeeping intact.
"""
import hashlib
import sys

ORIG_SHA256 = '7fbfa8539717ba3dca0cb5a82cf976b50a2b97443972fe321a064cbb09a75588'
PATCHES = [
    # (file offset, original bytes, patched bytes, description)
    (0x17912E, bytes.fromhex('73b9'), bytes.fromhex('0ee0'), 'cbnz r3,0x17914e -> b 0x17914e'),
]


def main(src, dst):
    data = bytearray(open(src, 'rb').read())
    digest = hashlib.sha256(data).hexdigest()
    if digest != ORIG_SHA256:
        sys.exit('unexpected input sha256 %s (expected v3.21 viewUnified2.so)' % digest)
    for off, orig, new, desc in PATCHES:
        if data[off:off + len(orig)] != orig:
            sys.exit('bytes at 0x%x do not match' % off)
        data[off:off + len(new)] = new
        print('patched 0x%x: %s' % (off, desc))
    open(dst, 'wb').write(data)
    print('wrote %s sha256=%s' % (dst, hashlib.sha256(data).hexdigest()))


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit('usage: %s viewUnified2.so viewUnified2.patched.so' % sys.argv[0])
    main(sys.argv[1], sys.argv[2])
