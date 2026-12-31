"""Build the wallpapers. For the boot animation use python3 art/boot.py --preview."""
from PIL import Image
import os
import subprocess
from pathlib import Path
os.chdir(Path(__file__).resolve().parents[1])
Path('work').mkdir(exist_ok=True)
subprocess.run(['g++','-O3','-ffast-math','art/lens.cpp','-o','work/lens'],check=True)
W=1080
for i in range(8):
    raw=subprocess.check_output(['work/lens',str(W),str(i)])
    pic=Image.frombytes('RGB',(W,W*20//9),raw)
    pic.save(f'src/Studio/res/drawable-nodpi/wall{i}.jpg',quality=93,subsampling=0)
