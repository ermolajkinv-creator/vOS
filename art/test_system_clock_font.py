"""Verify the shipped FlexClock font with fontTools, without touching the assets."""

import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from fontTools.ttLib import TTFont
from fontTools.ttLib.tables.otTables import CompositeMode, PaintFormat as PF
from fontTools.varLib.varStore import VarStoreInstancer

if __package__:
    from .system_clock_font import ASSETS, DEST, generate
else:
    from system_clock_font import ASSETS, DEST, generate


STOPS = ((0, .99), (.05, .87), (.21, .56), (.38, .72), (.52, .38),
         (.66, .52), (.85, .32), (.97, .71), (1, .97))
RIMS = ((2, -10, 11, .52), (1, -5, 4, .66), (0, 6, -7, .96))
F2DOT14 = 1 << 14


class SystemClockTest(unittest.TestCase):
    def test_reproducible_build(self):
        with TemporaryDirectory() as work:
            output = Path(work) / DEST.name
            generate(output)
            self.assertTrue(output.read_bytes() == DEST.read_bytes(),
                            "Run art/system_clock_font.py to regenerate VosSystemClock.ttf")

    def test_metrics_and_outlines(self):
        with TTFont(ASSETS / "VosClock.ttf") as base, TTFont(DEST) as font:
            self.assertEqual(set(font.keys()), set(base.keys()) | {"COLR", "CPAL"})
            # Compare the full outlines and variable metrics, including gvar and HVAR.
            for tag in base.reader.keys():
                a, b = base.getTableData(tag), font.getTableData(tag)
                if tag == "head":  # checkSumAdjustment changes when adding tables.
                    a, b = a[:8] + a[12:], b[:8] + b[12:]
                self.assertTrue(a == b, f"Unexpected changes to {tag}")
            self.assertEqual(font.getGlyphOrder(), base.getGlyphOrder())
            self.assertEqual(font.getBestCmap(), base.getBestCmap())
            self.assertEqual(font["hmtx"].metrics, base["hmtx"].metrics)

    def test_layers_and_variable_alpha(self):
        with TTFont(DEST) as font:
            table = font["COLR"].table
            self.assertEqual(table.Version, 1)
            self.assertIsNone(table.VarIndexMap)  # Paint indices address VarStore directly.
            self.assertEqual(len(font["CPAL"].palettes[0]), 3)
            cmap = font.getBestCmap()
            names = [cmap[ord(c)] for c in "0123456789:"]
            self.assertEqual(len(set(names)), 11)
            records = table.BaseGlyphList.BaseGlyphPaintRecord
            self.assertCountEqual([r.BaseGlyph for r in records], names)
            for record in records:
                name, root = record.BaseGlyph, record.Paint
                with self.subTest(glyph=name):
                    self.assertGreater(font["glyf"][name].numberOfContours, 0)
                    self.assertEqual(root.Format, PF.PaintColrLayers)
                    self.assertEqual(root.NumLayers, 4)
                    first = root.FirstLayerIndex
                    body, *rims = table.LayerList.Paint[first:first + root.NumLayers]
                    self.assertEqual((body.Format, body.Glyph), (PF.PaintGlyph, name))
                    self.assertEqual(body.Paint.Format, PF.PaintVarLinearGradient)
                    stops = body.Paint.ColorLine.ColorStop
                    self.assertEqual(len(stops), len(STOPS))
                    self.assertEqual(len(rims), len(RIMS))
                    for rim, (palette, dx, dy, _) in zip(rims, RIMS):
                        self.assertEqual((rim.Format, rim.CompositeMode),
                                         (PF.PaintComposite, CompositeMode.SRC_OUT))
                        source, clip = rim.SourcePaint, rim.BackdropPaint
                        self.assertEqual((source.Format, source.Glyph), (PF.PaintGlyph, name))
                        self.assertEqual((source.Paint.Format, source.Paint.PaletteIndex),
                                         (PF.PaintVarSolid, palette))
                        self.assertEqual((clip.Format, clip.dx, clip.dy), (PF.PaintTranslate, dx, dy))
                        self.assertEqual((clip.Paint.Format, clip.Paint.Glyph), (PF.PaintGlyph, name))
                        self.assertEqual(clip.Paint.Paint.Alpha, 1)
                    for rounded in (0, 8, 92, 100):
                        with self.subTest(ROND=rounded):
                            location = font.normalizeLocation({"ROND": rounded})
                            var = VarStoreInstancer(table.VarStore, font["fvar"].axes, location)
                            glass = rounded in (8, 92)
                            # Color stops have separate deltas for offset and alpha. The two
                            # peaks are F2DOT14 rounded, so 8/92 can differ by up to 0.00022.
                            for stop, (offset, opacity) in zip(stops, STOPS):
                                index = stop.VarIndexBase
                                self.assertEqual(stop.PaletteIndex, 0xFFFF)
                                self.assertAlmostEqual(stop.StopOffset + var[index] / F2DOT14,
                                                       offset, delta=1 / F2DOT14)
                                self.assertAlmostEqual(stop.Alpha + var[index + 1] / F2DOT14,
                                                       opacity if glass else 1, delta=.0003)
                            for rim, (_, _, _, opacity) in zip(rims, RIMS):
                                ink = rim.SourcePaint.Paint
                                self.assertAlmostEqual(ink.Alpha + var[ink.VarIndexBase] / F2DOT14,
                                                       opacity if glass else 0, delta=.0003)


if __name__ == "__main__":
    unittest.main()
