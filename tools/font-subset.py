"""Bundle labels and disambiguate CJK glyphs for searchable PDF exports."""
from fontTools import subset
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
    dest=src/'res'/'font'/('serif_title.otf' if weight=='Serif' else f'noto_ui_{weight.lower()}.otf')
    font.save(dest)
    print(dest,len(font.getBestCmap()))
