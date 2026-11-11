"""Offline parsers from Sony-PMCA-RE, on synthetic data."""
import io
import struct

import pytest

from a6k.pmca import spk, xpd
from a6k.pmca.backup import BackupFile, BackupHeader, PropertyTableEntryV4, SubsystemTableEntry
from a6k.pmca.firmware import datHeaderMagic, readDat


def test_spk_roundtrip():
    apk = b'PK\x03\x04' + bytes(range(256)) * 50
    packed = spk.dump(apk)
    assert spk.isSpk(packed)
    assert spk.parse(packed) == apk


def test_xpd_roundtrip():
    items = {'FILE_URL': 'https://localhost/app.spk', 'FILE_SIZE': '1234'}
    assert xpd.parse(xpd.dump(items)) == items
    assert len(xpd.calculateChecksum(b'data')) == 64


def test_firmware_dat_finds_fdat():
    body = b'x' * 100
    dat = datHeaderMagic + struct.pack('>I4s', 8, b'DATV') + b'12345678' + struct.pack('>I4s', len(body), b'FDAT') + body
    offset, size = readDat(io.BytesIO(dat))
    assert dat[offset:offset + size] == body


def test_firmware_dat_wrong_magic():
    with pytest.raises(Exception, match='magic'):
        readDat(io.BytesIO(b'\0' * 16))


def make_backup(props: dict[int, bytes], region: bytes = b'ILCE-6000_CE') -> io.BytesIO:
    """A BK4 Backup.bin with one subsystem holding fixed-size properties 0..n-1."""
    n = len(props)
    tables = SubsystemTableEntry.pack(numProperties=n, ptr=0)
    data_offset = BackupHeader.size + SubsystemTableEntry.size + n * PropertyTableEntryV4.size
    data = b''
    for i in range(n):
        value = props[i]
        tables += PropertyTableEntryV4.pack(attr=0, ptr=(len(value) << 24) | (data_offset + len(data)))
        data += value
    header = BackupHeader.pack(magic=0, cookie=0, writeComp=0, revision=b'BK4\0', numSubsystems=1,
                               numProperties=n, dataOffset=data_offset, dataSize=len(data), checksum=0,
                               id1=0, version=b'', region=region)
    blob = bytearray(header + tables + data)
    struct.pack_into('<I', blob, 0x20, sum(blob[:0x20] + blob[0x24:]))
    return io.BytesIO(bytes(blob))


def test_backup_read_write():
    f = make_backup({0: b'\x00\x1d\x32', 1: b'\x01'})
    b = BackupFile(f)
    assert b.getRegion() == 'ILCE-6000_CE'
    assert b.getProperty(0).data == b'\x00\x1d\x32'
    assert [i for i, _ in b.listProperties()] == [0, 1]

    b.setProperty(0, b'\x0d\x01\x00')
    b.updateChecksum()
    assert BackupFile(f).getProperty(0).data == b'\x0d\x01\x00'


def test_backup_bad_checksum():
    f = make_backup({0: b'\x01'})
    f.seek(0x20)
    f.write(b'\0\0\0\0')
    with pytest.raises(Exception, match='checksum'):
        BackupFile(f)
