"""Cross-check the packaged catalog and vOS boot frames against the build inputs."""
from pathlib import Path
import json
import re
import struct
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def verify_clock():
    for asset in ("assets/VosClock.ttf", "assets/VosSystemClock.ttf"):
        font = (ROOT / 'src/Common' / asset).read_bytes()
        for package in ('Home', 'Studio'):
            with zipfile.ZipFile(ROOT / f'work/vOS{package}.apk') as apk:
                if apk.read(asset) != font:
                    raise ValueError(f'Clock typeface mismatch in {package}')
    print('Home and Studio contain the matching outline and SystemUI clock fonts')


def verify_catalog():
    wallpapers = {p.name: p for p in (ROOT / 'src/Studio/res/drawable-nodpi').glob('wall*.jpg')}
    examples = {p.name: p for p in (ROOT / 'themes').glob('*.vts')}
    with zipfile.ZipFile(ROOT / 'work/vOSStudio.apk') as apk:
        images = {Path(p).name: p for p in apk.namelist()
                  if re.fullmatch(r'res/drawable-nodpi(?:-v\d+)?/wall\d+\.jpg', p)}
        if not wallpapers or images.keys() != wallpapers.keys():
            raise ValueError('Wallpaper catalog mismatch')
        for name, file in wallpapers.items():
            if apk.read(images[name]) != file.read_bytes():
                raise ValueError(name)
        assets = {Path(p).name: p for p in apk.namelist() if p.endswith('.vts')}
        if not examples or assets.keys() != examples.keys():
            raise ValueError('VTS catalog mismatch')
        for name, file in examples.items():
            raw = apk.read(assets[name])
            if raw != file.read_bytes() or f"wall{json.loads(raw)['wallpaper']}.jpg" not in images:
                raise ValueError(name)
    print(f'Studio matches {len(wallpapers)} wallpapers and {len(examples)} VTS files')


def verify_boot():
    original = ROOT / 'art/bootanimation.zip'
    if (ROOT / 'work/bootanimation.zip').read_bytes() != original.read_bytes():
        raise ValueError('Stale boot animation')
    with zipfile.ZipFile(original) as z:
        if z.testzip() is not None or any(i.compress_type != zipfile.ZIP_STORED for i in z.infolist()):
            raise ValueError('Invalid boot archive')
        header, *parts = z.read('desc.txt').decode('ascii').splitlines()
        width, height, fps = map(int, header.split())
        if min(width, height, fps) <= 0 or not parts:
            raise ValueError(header)
        total = 0
        for line in parts:
            folder = line.split()[3] + '/'
            files = [p for p in z.namelist() if p.startswith(folder) and p.endswith('.png')]
            if not files or files != sorted(set(files)):
                raise ValueError(f'Inconsistent frame order in {folder}')
            trim = folder + 'trim.txt'
            rects = (z.read(trim).decode('ascii').splitlines() if trim in z.namelist()
                     else [f'{width}x{height}+0+0'] * len(files))
            for name, rect in zip(files, rects, strict=True):
                match = re.fullmatch(r'(\d+)x(\d+)\+(\d+)\+(\d+)', rect)
                if not match:
                    raise ValueError(rect)
                w, h, x, y = map(int, match.groups())
                image = z.read(name)
                if (image[:8] != b'\x89PNG\r\n\x1a\n' or struct.unpack('>II', image[16:24]) != (w, h)
                        or w + x > width or h + y > height):
                    raise ValueError(f'{name} does not fit {rect}')
            total += len(files)
    print(f'Boot archive and frame bounds OK, {total} frames at {fps} fps')


if __name__ == '__main__':
    verify_clock()
    verify_catalog()
    verify_boot()
