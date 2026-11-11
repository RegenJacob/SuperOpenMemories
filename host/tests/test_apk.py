"""The binary manifest reader, on the apk this repo builds (skipped before `make`)."""
from pathlib import Path

import pytest

from a6k.patches import REPO
from a6k.pmca.apk import ApkParser

APK = REPO / 'build' / 'a6000tweak.apk'


@pytest.mark.skipif(not APK.exists(), reason='run make first')
def test_built_apk_manifest():
    with open(APK, 'rb') as f:
        apk = ApkParser(f)
        assert apk.getPackageName() == 'io.github.a6000.tweak'
        assert apk.getVersionCode() >= 1
        assert apk.getVersionName()
        assert apk.getMinSdkVersion() == 10
        assert len(apk.getCert()) > 100


def test_cli_help(capsys, monkeypatch):
    from a6k import cli
    monkeypatch.setattr('sys.argv', ['a6k', '--help'])
    with pytest.raises(SystemExit):
        cli.main()
    assert 'cam' in capsys.readouterr().out


def test_cli_imports_usb_commands():
    # Catches broken imports in the vendored code without a camera attached.
    from a6k.pmca.commands import usb
    assert Path(usb.dataDir, 'certs', 'localtest.me.pem').exists()
    assert usb.getFdat('ILCE-6000')
