"""Bundle labels and disambiguate CJK glyphs for searchable PDF exports."""
from fontTools import subset
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont
from pathlib import Path
src=Path('app/src/main')
texts=set(''.join(f.read_text(encoding='utf-8') for f in (src/'kotlin').rglob('*.kt')))
texts |= set(''.join(chr(n) for n in range(32,127))+'¥−，。·　！－（）…“”℃【】、：？！→＋••《》')

def radical(cp):
    return 0x2e80 <= cp <= 0x2fdf

# The Android PDF writer can map a glyph to the first Unicode character
# that uses it. Keep the regular CJK character and exclude its radical alias
# even for merchant names that are not part of the built-in interface.
def ambiguous_ideographs(font):
    cmap=font.getBestCmap()
    aliases={glyph for cp,glyph in cmap.items() if radical(cp)}
    return {chr(cp) for cp,glyph in cmap.items()
            if 0x3400 <= cp <= 0x9fff and glyph in aliases}

def android_pdf_font(font):
    """Keep the existing metrics and convert CFF outlines to real TrueType.

    Android's PDF writer declares FontFile2 / CIDFontType2 even when handed
    CFF outlines. Keep text selectable and use the same font for screen and PDF.
    """
    shapes=font.getGlyphSet()
    glyphs={}
    for name in font.getGlyphOrder():
        pen=TTGlyphPen(None)
        # PostScript and TrueType contours use opposite winding. The curve
        # approximation tolerance is one half of a unit at 1000 units per em.
        shapes[name].draw(Cu2QuPen(pen, font['head'].unitsPerEm / 2000, reverse_direction=True))
        glyphs[name]=pen.glyph()
    del font['CFF ']
    if 'VORG' in font:
        del font['VORG']
    font.sfntVersion='\x00\x01\x00\x00'
    font['head'].glyphDataFormat=0
    font['post'].formatType=3.0
    builder=FontBuilder(font=font)
    builder.isTTF=True
    builder.setupMaxp()
    builder.setupGlyf(glyphs)

for weight in ['Regular','Medium','Bold','Serif']:
    name='NotoSerifCJK-Bold' if weight=='Serif' else 'NotoSansCJK-'+weight
    # Keep the source timestamp so a repeated build of the same glyph set is reproducible.
    font=TTFont('/usr/share/fonts/opentype/noto/'+name+'.ttc',fontNumber=2,recalcTimestamp=False)
    options=subset.Options()
    options.layout_features=['kern','ccmp','locl']
    sub=subset.Subsetter(options=options)
    pdf_chars=ambiguous_ideographs(font) if weight in ('Regular','Bold') else set()
    keep={char for char in texts | pdf_chars if not radical(ord(char))}
    sub.populate(text=''.join(sorted(keep)))
    sub.subset(font)
    cmap=font.getBestCmap()
    if any(radical(cp) for cp in cmap) or not all(ord(c) in cmap for c in pdf_chars):
        raise ValueError(f'{weight} PDF character mapping is ambiguous')
    advances={cp:font['hmtx'][name][0] for cp,name in cmap.items()}
    if weight != 'Serif':
        android_pdf_font(font)
    dest=src/'res'/'font'/('serif_title.otf' if weight=='Serif' else f'noto_ui_{weight.lower()}.ttf')
    font.save(dest)
    with TTFont(dest) as check:
        if advances != {cp:check['hmtx'][name][0] for cp,name in check.getBestCmap().items()}:
            raise ValueError(f'{weight} character coverage or widths changed')
        if weight != 'Serif' and ('glyf' not in check or 'CFF ' in check):
            raise ValueError(f'{weight} must have TrueType outlines')
    print(dest,len(font.getBestCmap()))
