import pytest

from a6k import patches


def test_repo_patches_load():
    ps = {p.name: p for p in patches.load()}
    hdmi = ps['hdmi_onetouchplay']
    assert hdmi.default
    assert hdmi.lib == '/usr/lib/viewUnified2.so'
    assert hdmi.off == 0x17912C
    # Only the cbnz at +2 changes (73b9 -> 0ee0); the context bytes around it match.
    diff = [i for i in range(len(hdmi.stock)) if hdmi.stock[i] != hdmi.patched[i]]
    assert diff == [2, 3]


def test_parse_rejects_length_mismatch():
    with pytest.raises(ValueError, match='equal length'):
        patches.parse('name=x\nlib=/l\noff=0\nstock=0011\npatched=00\n')


def test_parse_rejects_bad_name():
    with pytest.raises(ValueError, match='bad patch name'):
        patches.parse('name=Bad-Name\nlib=/l\noff=0\nstock=00\npatched=01\n')


def test_parse_ignores_comments():
    [p] = patches.parse('# name=nope\nname=a_b\ntitle=T = x\nlib=/l\noff=0x10\nstock=00\npatched=01\n')
    assert (p.name, p.title, p.off, p.default) == ('a_b', 'T = x', 16, False)
