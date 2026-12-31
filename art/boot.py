#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Original vOS startup. Run python3 art/boot.py [--preview] with Pillow and NumPy.

Android centers the compact canvas on both native displays. The optional silent
1080×2400 preview also requires ffmpeg. No external images or fonts are used.
"""
import argparse
import io
import math
from pathlib import Path
import subprocess
from zipfile import ZIP_STORED, ZipFile, ZipInfo

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
W, H, FPS = 864, 960, 60
INTRO, LOOP = 246, 108
LIMIT = 8_000_000
DESC = f"{W} {H} {FPS}\nc 1 0 part0 #000000\np 0 0 part1 #000000\n"
WIDTH, CENTER = 288, 80
Y, X = np.indices((CENTER*2, WIDTH), dtype=np.float32)
X -= WIDTH/2-.5
Y -= CENTER-.5


def trace(path):
    """Sample a sequence of line and cubic Bézier segments."""
    points = [path[0]]
    for seg in path[1:]:
        if len(seg) == 2:
            points.append(seg)
            continue
        a, b = points[-1]
        c, d, e, f, g, h = seg
        for i in range(1, 49):
            t = i/48
            u = 1-t
            points.append((u**3*a+3*u*u*t*c+3*u*t*t*e+t**3*g,
                           u**3*b+3*u*u*t*d+3*u*t*t*f+t**3*h))
    return np.array(points)


def glyph(path):
    """Oversample custom letter contours to retain subpixel detail."""
    scale = 8
    mask = Image.new("L", (WIDTH*scale, CENTER*2*scale))
    points = (trace(path)+(WIDTH/2, CENTER))*scale
    ImageDraw.Draw(mask).polygon([tuple(p) for p in points], fill=255)
    return mask.resize((WIDTH, CENTER*2), Image.Resampling.LANCZOS)


# Original vOS wordmark, with optical overshoot on the curved letters.
V = glyph([(-133,-24),(-117.5,-24),(-96.5,34.5),(-75.5,-24),(-60,-24),
           (-88.5,50),(-104.5,50)])
outer = np.clip((1-np.hypot((X+6)/48, Y/52))*50+.5, 0, 1)
inner = np.clip((np.hypot((X+6)/33, Y/38.5)-1)*36+.5, 0, 1)
O = Image.fromarray((outer*inner*255).round().astype('uint8'))
S = glyph([(131,-23),(116,-23),(115,-33,106,-39,92,-39),
           (79,-39,70,-33,70,-24),(70,-15,77,-12,96,-8),
           (119,-3,133,3,133,22),(133,41,117,52,93,52),
           (68,52,53,40,52,20),(67,20),(68,32,78,39,94,39),
           (108,39,118,33,118,23),(118,13,110,10,90,6),
           (68,1,55,-6,55,-23),(55,-40,70,-52,92,-52),
           (115,-52,130,-41,131,-23)])
# The first half of the palette is cobalt through ice. The second half is a
# neutral ramp, used by the white launch tile and v. No frame-local quantization.
def palette():
    stops = [
        (0,(0,0,0)), (36,(14,35,111)), (80,(29,74,225)),
        (92,(37,90,254)), (110,(78,157,255)), (127,(250,253,255)),
        (128,(0,0,0)), (255,(250,251,255)),
    ]
    values, colors = zip(*stops)
    return np.stack([np.interp(np.arange(256), values, channel)
                     for channel in np.array(colors).T], axis=-1).round().astype('uint8')


PALETTE = palette().tobytes()
TAU = math.tau
LOGO = (V, Image.fromarray(np.maximum(np.asarray(O), np.asarray(S))))
TILE_V = V.crop((6,46,89,136)).resize((118,128),Image.Resampling.LANCZOS)
LOOP_BOX = (160,8,704,744)
TRIM = "544x736+160+8\n"


def ease(x):
    v = min(1.,max(0.,x))
    return v*v*(3-2*v)


def tile(pixels,x,y,size,angle,light,alpha=1.,neutral=False):
    """Anti-aliased rounded quad. Evaluate the distance field in a local tile."""
    if size < .1 or alpha <= .001:
        return
    radius = .32*size
    x += W/2-.5
    y += H/2-.5
    border = math.ceil(size*.65+1)
    left,right = max(0,int(x)-border), min(W,int(x)+border+1)
    top,bottom = max(0,int(y)-border), min(H,int(y)+border+1)
    if left>=right or top>=bottom:
        return
    xx = np.arange(left,right,dtype='float32')[None,:]-x
    yy = np.arange(top,bottom,dtype='float32')[:,None]-y
    co,si = math.cos(angle),math.sin(angle)
    dx = np.maximum(0,abs(co*xx+si*yy)-size*.5+radius)
    dy = np.maximum(0,abs(co*yy-si*xx)-size*.5+radius)
    coverage = np.clip(radius+.5-np.hypot(dx,dy),0,1)
    intensity = (coverage*(light*alpha)).round().astype('uint8')
    valid = intensity>0
    region = pixels[top:bottom,left:right]
    level = intensity[valid] + (128 if neutral else 0)
    region[valid] = np.maximum(region[valid],level)


def mark(pixels,elapsed):
    """The letters rise through a short blurred transition under the orbit."""
    for i, mask in enumerate(LOGO):
        reveal = ease((elapsed-3.08-.055*i)/.73)
        if not reveal:
            continue
        shape = mask if reveal == 1 else mask.filter(ImageFilter.GaussianBlur(4*(1-reveal)))
        y = H//2+172-CENTER+round(38*(1-reveal))
        x = (W-mask.width)//2
        region = pixels[y:y+mask.height,x:x+mask.width]
        data = (np.asarray(shape,'float32')*(reveal*(127 if i==0 else 94)/255)).round().astype('uint8')
        valid = data>0
        region[valid] = data[valid]+(128 if i==0 else 0)


def opening(pixels,t):
    # The v dissolves first. Two opposing halves of the constellation emerge
    # from the same tile, then release five smaller lights each.
    split = ease((t-.72)/.53)
    scale = 194 - 121*split
    angle = .76*ease((t-.59)/.66)
    for sign in (-1,1):
        radius = split*75
        tile(pixels, sign*radius*math.cos(angle), sign*radius*math.sin(angle),
             scale, angle, 127, ease((t+.05)/.21), True)
    amount = 1-ease((t-.29)/.42)
    if amount:
        alpha = np.asarray(TILE_V,dtype='float32')*(amount/255)
        peak = 127*ease((t+.05)/.21)
        x, y = W//2-TILE_V.width//2, H//2-TILE_V.height//2-4
        region = pixels[y:y+TILE_V.height,x:x+TILE_V.width]
        region[:] = 128+np.rint((1-alpha)*peak).astype('uint8')


def orbit(pixels,t,phase):
    lift = -200*ease((t-2.95)/.98)
    for layer,(count,distance,width,offset) in enumerate((
        (24,237,19,.25), (12,202,36,.50), (12,157,55,0.)
    )):
        for i in range(count):
            angle = TAU*(i+offset)/count
            pitch = angle + .12*math.sin(angle*3+phase)
            # Waves move along the rows. No discrete jump at the loop boundary.
            emphasis = (.5+.5*math.cos(pitch-phase+.55*layer))**3
            afterglow = (.5+.5*math.cos(2*pitch+phase-.53*layer))**4
            shine = 89 + 9*emphasis + 3*afterglow
            size = width*(.994+.018*emphasis)
            rotation = angle+.12*math.sin(angle*2+phase)*.34
            if layer == 2:
                side = i//6
                order = i%6
                delay = .054*order
                spread = ease((t-1.25-delay)/.88)
                drift = (.76 + side*math.pi + (TAU-.76)*ease((t-1.25)/1.08)
                         + order*TAU/12*ease((t-1.25)/.87))
                radius = 75 + (distance-75)*spread + (19-7*order)*math.sin(spread*math.pi)
                size = 73+(size-73)*ease((t-1.25-delay)/.52)
                if order:
                    size *= ease((t-1.25-delay)/.26)*(.41+.59*ease((t-1.67)/.42))
                rotation += (1-spread)*(.76-angle) + TAU*spread
                # A white front runs along the inner tiles, leaving blue behind.
                wave = 2.26+i*.052
                blue = ease((t-wave)/.26)
                if blue == 0:
                    tile(pixels,radius*math.cos(drift),lift+radius*math.sin(drift),
                         size,rotation,127-22*ease((t-1.95)/.29)*ease((wave-t)/.17),neutral=True)
                    continue
                shine = 127+(shine-127)*blue
                size *= 1+.08*math.sin(math.pi*blue)
                angle = drift
            else:
                start = 1.38+.19*(1-layer)+.21*math.cos(angle*2)+.04*math.sin(angle*5)
                progress = ease((t-start)/1.01)
                if not progress:
                    continue
                radius = distance + (400-56*layer)*(1-progress)**2
                angle -= (1-progress)*(1.65+.37*layer)
                rotation -= 3.5*(1-progress)
                size *= .68+.32*progress
                shine *= ease(progress/.36)*ease((W/2-abs(radius*math.cos(angle))-width)/70)
                shine *= ease((H/2-abs(radius*math.sin(angle))-width)/70)
            tile(pixels,radius*math.cos(angle),lift+radius*math.sin(angle),size,rotation,shine)


def draw(frame):
    t = (frame+INTRO)/FPS
    phase = TAU*(frame%LOOP)/LOOP
    pixels = np.zeros((H,W),dtype='uint8')
    if t<1.25:
        opening(pixels,t)
    else:
        orbit(pixels,t,phase)
        mark(pixels,t)
    image = Image.frombytes('P',(W,H),pixels.tobytes())
    image.putpalette(PALETTE)
    return image


def build():
    if draw(0).tobytes()!=draw(LOOP).tobytes() or draw(-1).tobytes()!=draw(LOOP-1).tobytes():
        raise ValueError("Loop endpoint mismatch")
    output = io.BytesIO()
    with ZipFile(output,'w',compression=ZIP_STORED) as z:
        z.writestr(ZipInfo("desc.txt"),DESC)
        for part,count in enumerate((INTRO,LOOP)):
            if part:
                z.writestr(ZipInfo("part1/trim.txt"),TRIM*LOOP)
            for n in range(count):
                frame = draw(n-INTRO if part==0 else n)
                if part:
                    frame = frame.crop(LOOP_BOX)
                buf = io.BytesIO()
                frame.save(buf,format="PNG",compress_level=7)
                z.writestr(ZipInfo(f"part{part}/{n:04}.png"),buf.getvalue())
    raw = output.getvalue()
    if len(raw) >= LIMIT:
        raise ValueError(f"Boot ZIP too large, {len(raw)} bytes")
    with ZipFile(output) as z:
        if z.testzip() is not None or any(i.compress_type!=ZIP_STORED for i in z.infolist()):
            raise ValueError("Stored ZIP check failed")
    (ROOT/"art/bootanimation.zip").write_bytes(raw)
    print(f"{INTRO} intro + {LOOP} loop frames, {FPS} fps, {len(raw)} bytes")


def preview():
    target = ROOT/"previews/Boot.mp4"
    target.parent.mkdir(exist_ok=True)
    with ZipFile(ROOT/"art/bootanimation.zip") as z, subprocess.Popen([
        'ffmpeg','-hide_banner','-loglevel','error','-y','-f','rawvideo',
        '-pix_fmt','rgb24','-s',f'{W}x{H}','-framerate',str(FPS),'-i','-',
        '-vf','pad=1080:2400:(ow-iw)/2:(oh-ih)/2:black',
        '-an','-c:v','libx264','-threads','4','-pix_fmt','yuv420p','-preset','veryfast','-crf','15',
        '-movflags','+faststart',str(target)
    ],stdin=subprocess.PIPE) as encoder:
        for part in ('part0','part1','part1'):
            for name in z.namelist():
                if name.startswith(part+'/') and name.endswith(".png"):
                    img = Image.open(io.BytesIO(z.read(name))).convert('RGB')
                    if part == 'part1':
                        canvas = Image.new("RGB",(W,H))
                        canvas.paste(img,LOOP_BOX)
                        img = canvas
                    encoder.stdin.write(img.tobytes())
        encoder.stdin.close()
        if encoder.wait():
            raise RuntimeError("Preview encoding failed")


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--preview',action='store_true',help='also render previews/Boot.mp4')
    args=parser.parse_args()
    build()
    if args.preview:
        preview()
