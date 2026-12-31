"""Build all wallpapers or just chosen indices, e.g. python3 art/make.py 8 9 10 11.

For the boot animation use python3 art/boot.py --preview.
"""
import argparse
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

from PIL import Image

os.chdir(Path(__file__).resolve().parents[1])
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("indices", type=int, nargs="*", help="wallpaper numbers 0 to 11")
indices = parser.parse_args().indices or range(12)
if any(i not in range(12) for i in indices):
    parser.error("wallpaper numbers must be between 0 and 11")
W = 1080
with TemporaryDirectory() as tmp:
    lens = Path(tmp) / 'lens'
    subprocess.run(['g++', '-O3', '-ffast-math', 'art/lens.cpp', '-o', lens], check=True)
    for i in indices:
        raw = subprocess.check_output([lens, str(W), str(i)])
        pic = Image.frombytes('RGB', (W, W*20//9), raw)
        pic.save(f'src/Studio/res/drawable-nodpi/wall{i}.jpg', quality=93,
                 subsampling=0, optimize=i>=8)
