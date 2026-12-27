"""Regenerate the selected stock UI glyphs from lucide-static 0.562.0 (ISC, MIT)."""
import sys,json,re
from pathlib import Path
nodes=json.load(open(sys.argv[1]))
# Only the vectors referenced by the Android application belong in its resource table.
icons=sorted({name.replace('_','-') for src in Path('app/src/main/kotlin').rglob('*.kt')
              for name in re.findall(r'R\.drawable\.g_(\w+)',src.read_text())})
def path(t,a):
    if t=='path': return a['d']
    if t=='line': return "M{x1},{y1} L{x2},{y2}".format(**a)
    if t in ('polyline','polygon'): return "M"+a['points']+('Z' if t=='polygon' else '')
    if t in ('circle','ellipse'):
        x,y=float(a['cx']),float(a['cy'])
        rx,ry=float(a.get('r',a.get('rx'))),float(a.get('r',a.get('ry')))
        return f'M{x-rx},{y}a{rx},{ry} 0 1,0 {2*rx},0 a{rx},{ry} 0 1,0 {-2*rx},0Z'
    if t=='rect':
        x,y,w,h,r=(float(a.get(k,0)) for k in ('x','y','width','height','rx'))
        if r==0: return f'M{x},{y}h{w}v{h}h{-w}Z'
        return f'M{x+r},{y}h{w-2*r}a{r},{r} 0 0,1 {r},{r}v{h-2*r}a{r},{r} 0 0,1 {-r},{r}h{-w+2*r}a{r},{r} 0 0,1 {-r},{-r}v{-h+2*r}a{r},{r} 0 0,1 {r},{-r}Z'
    raise ValueError(t)
for icon in icons:
    if icon not in nodes:
        raise ValueError("unknown icon "+icon)
    lines=['<!-- Lucide 0.562.0, ISC / MIT - see assets/LUCIDE-LICENSE.txt -->','<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">']
    for t,a in nodes[icon]:
        d=path(t,a)
        lines.append(f'    <path android:fillColor="#00000000" android:strokeLineCap="round" android:strokeLineJoin="round" android:strokeWidth="1.85" android:strokeColor="#FF000000" android:pathData="{d}"/>')
    lines.append('</vector>')
    Path('app/src/main/res/drawable/g_'+icon.replace('-','_')+'.xml').write_text('\n'.join(lines)+'\n')
# Remove obsolete generated resources, leaving hand-written vectors untouched.
keep={'g_'+name.replace('-','_') for name in icons}
for target in Path('app/src/main/res/drawable').glob('g_*.xml'):
    if target.stem not in keep and target.read_text().startswith('<!-- Lucide 0.562.0,'):
        target.unlink()
