"""Memory patch definitions (app/patches/*.patch), shared with the app and root/boot.sh."""
from dataclasses import dataclass
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
PATCH_DIR = REPO / 'app' / 'patches'


@dataclass
class Patch:
    name: str
    title: str = ''
    default: bool = False
    lib: str = ''
    off: int = 0
    stock: bytes = b''
    patched: bytes = b''


def parse(text: str) -> list[Patch]:
    patches: list[Patch] = []
    for line in text.splitlines():
        key, sep, value = line.strip().partition('=')
        if not sep or key.startswith('#'):
            continue
        if key == 'name':
            patches.append(Patch(value))
        elif not patches:
            raise ValueError(f'{key}= before name=')
        elif key == 'title':
            patches[-1].title = value
        elif key == 'default':
            patches[-1].default = value == '1'
        elif key == 'lib':
            patches[-1].lib = value
        elif key == 'off':
            patches[-1].off = int(value, 0)
        elif key in ('stock', 'patched'):
            setattr(patches[-1], key, bytes.fromhex(value))
    for p in patches:
        if not p.name.replace('_', '').isalnum() or not p.name.islower():
            raise ValueError(f'bad patch name {p.name!r}')
        if not p.lib or not p.stock or len(p.stock) != len(p.patched):
            raise ValueError(f'{p.name}: need lib, and stock/patched of equal length')
    return patches


def load(directory: Path = PATCH_DIR) -> list[Patch]:
    return [p for f in sorted(directory.glob('*.patch')) for p in parse(f.read_text())]
