"""Font development checks. Requires fontTools and freetype-py."""
from itertools import product
from pathlib import Path
from tempfile import TemporaryDirectory
import freetype
from clock_font import DEST, generate

with TemporaryDirectory() as work:
    test=Path(work)/DEST.name
    generate(test)
    assert test.read_bytes()==DEST.read_bytes(), 'regenerate VosClock.ttf'
face=freetype.Face(str(DEST))
face.set_pixel_sizes(0,200)
assert [axis.tag for axis in face.get_variation_info().axes]==['wght','wdth','ROND','slnt']
tested=0
for weight,width,rounded,slant in product((74,133,200,400,600,800),(25,35,43,83,100,120,151),(0,100),(-10,0)):
    face.set_var_design_coords([weight,width,rounded,slant])
    ink=[]
    for letter in '0123456789:':
        assert face.get_char_index(ord(letter))!=0
        face.load_char(letter)
        glyph=face.glyph
        assert glyph.bitmap_left>=0
        assert glyph.bitmap_left+glyph.bitmap.width<=(glyph.advance.x>>6)+1
        assert 0<glyph.bitmap_top<=163
        assert glyph.bitmap.rows<=165
        assert max(glyph.bitmap.buffer)>220
        ink.append(glyph.advance.x)
        tested+=1
    assert len(set(ink[:10]))==1
    if width<=120:
        assert (4*ink[0]+ink[10])*74/200/64<320
print(tested,'glyphs within bounds, tabular advances, AOD and single-row width OK')
