from PIL import Image,ImageDraw,ImageFont
import io,subprocess,math,zipfile,os
from pathlib import Path
os.chdir(Path(__file__).resolve().parents[1])
subprocess.run(['g++','-O3','-ffast-math','art/lens.cpp','-o','work/lens'],check=True)
W=1080
for i in range(5):
    raw=subprocess.check_output(['work/lens',str(W),str(i)])
    pic=Image.frombytes('RGB',(W,W*20//9),raw)
    pic.save(f'src/Studio/res/drawable-nodpi/wall{i}.jpg',quality=93,subsampling=0)
font=ImageFont.truetype('/usr/share/fonts/inter/InterVariable.ttf',212)
font.set_variation_by_name('SemiBold')
# Android displays this centered frame on black, at the display's natural resolution.
with zipfile.ZipFile('work/bootanimation.zip','w',zipfile.ZIP_STORED) as z:
    z.writestr('desc.txt','720 400 30\nc 1 0 intro #000000\np 0 0 pulse #000000\n')
    for i in range(82):
        p=min(1.,i/26.)
        q=math.sin(math.pi*max(0,i-26)/56)**2
        f=1-(1-p)**3
        im=Image.new('RGB',(720,400))
        d=ImageDraw.Draw(im)
        d.text((360,185+int((1-f)*32)),'vOS',font=font,anchor='mm',fill=(int(f*(232-94*q)),int(f*(242-36*q)),int(255*f)))
        for j in range(3):
            a=0.5+.5*math.cos(2*math.pi*(i-26)/56-j*1.35)
            x=331+29*j
            d.ellipse((x-6,336,x+6,348),fill=tuple(int(f*(a*.62+.38)*col) for col in (115,193,255)))
        buf=io.BytesIO()
        im.save(buf,format='PNG')
        z.writestr(('intro' if i<26 else 'pulse')+f'/{i:03}.png',buf.getvalue())
