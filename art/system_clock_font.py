"""Build the Android FlexClock variant of vOS Clock with COLRv1 highlights."""
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.colorLib.builder import buildCOLR, buildCPAL
from fontTools.ttLib.tables.otTables import PaintFormat as PF, CompositeMode
from fontTools.varLib.builder import buildVarRegionList, buildVarData, buildVarStore

ASSETS = Path(__file__).resolve().parents[1] / 'src/Common/assets'
DEST = ASSETS/'VosSystemClock.ttf'


def generate(dest=DEST):
    font=TTFont(ASSETS/'VosClock.ttf',recalcTimestamp=False)
    # FlexClock knows four axes. Use two narrow ranges close to the straight
    # and round endpoints to blend between the two finishes. Endpoints are solid.
    regions=buildVarRegionList([{'ROND':(0,.08,.23)}, {'ROND':(.77,.92,1)}],
                               [a.axisTag for a in font['fvar'].axes])
    deltas=[]
    def delta(value):
        index=len(deltas)
        deltas.append([value,value])
        return index
    for _ in range(6):
        delta(0)
    def gradient(stops):
        colors=[]
        for offset,alpha in stops:
            index=delta(0)
            delta(round((alpha-1)*16384))
            colors.append(dict(StopOffset=offset,PaletteIndex=0xffff,Alpha=1,VarIndexBase=index))
        return dict(Format=PF.PaintVarLinearGradient,
                    x0=0,y0=800,x1=46,y1=0,x2=800,y2=846,VarIndexBase=0,
                    ColorLine=dict(Extend='pad',ColorStop=colors))
    def ink(palette,alpha):
        return dict(Format=PF.PaintVarSolid,PaletteIndex=palette,Alpha=0,
                    VarIndexBase=delta(round(alpha*16384)))
    def glyph(name,paint):
        return dict(Format=PF.PaintGlyph,Glyph=name,Paint=paint)
    def rim(name,paint,dx,dy):
        path=glyph(name,dict(Format=PF.PaintSolid,PaletteIndex=0,Alpha=1))
        clip=dict(Format=PF.PaintTranslate,Paint=path,dx=dx,dy=dy)
        return dict(Format=PF.PaintComposite,SourcePaint=glyph(name,paint),
                    CompositeMode=CompositeMode.SRC_OUT,BackdropPaint=clip)
    body=gradient([(0,.99),(.05,.87),(.21,.56),(.38,.72),(.52,.38),
                   (.66,.52),(.85,.32),(.97,.71),(1,.97)])
    highlight=ink(0,.96)
    edge=ink(1,.66)
    shadow=ink(2,.52)
    colors={}
    for name in ['d'+str(i) for i in range(10)]+['colon']:
        layers=[glyph(name,body),rim(name,shadow,-10,11),
                rim(name,edge,-5,4),rim(name,highlight,6,-7)]
        colors[name]=dict(Format=PF.PaintColrLayers,Layers=layers)
    font['CPAL']=buildCPAL([[(1.,1.,1.,1.),(.70,.89,1.,1.),(.18,.29,.45,1.)]])
    font['COLR']=buildCOLR(colors,version=1,glyphMap=font.getReverseGlyphMap(),
                          varStore=buildVarStore(regions,[buildVarData([0,1],deltas)]))
    font.save(dest)
    print(dest.name, dest.stat().st_size, 'bytes')


if __name__=='__main__':
    generate()
