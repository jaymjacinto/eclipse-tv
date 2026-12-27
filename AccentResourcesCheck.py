"""Check the dynamic Totality wordmark and its five static vector variants."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET
app = Path(__file__).parent / 'app/src/main'
src = app / 'java/com/nuvio/tv'
brand = (src / 'ui/components/BrandWordmark.kt').read_text()
palette = (src / 'EclipseTopBar.kt').read_text().split('internal val accents = ')[1].splitlines()[0]
mint = re.search(r'mint = Color\(0xFF(\w{6})', (src / 'Spotlight.kt').read_text()).group(1)
colors = [mint] + re.findall(r'Color\(0xFF(\w{6})', palette)
assert len(colors) == 5
android = '{http://schemas.android.com/apk/res/android}'
# The on-screen wordmark tints the light mask with the selected accent.
assert len(set(colors)) == 5
assert 'val accent = Lagoon' in brand and 'ColorFilter.tint(accent)' in brand
assert 'with(glow) { draw(size = side, colorFilter = tint) }' in brand
for mask in ('totality_light', 'totality_flare'):
    png = app / 'res/drawable-nodpi' / (mask + '.png')
    assert png.read_bytes()[:8] == b'\x89PNG\r\n\x1a\n', mask

def paths(name):
    return ET.parse(app / 'res/drawable' / (name + '.xml')).findall('group/path')

letters, = paths('totality_letters')
assert letters.get(android+'fillColor') == '#FCFCFC'
# The static artwork has a darker palette and four strokes for the halo.
for suffix, color in [('', '#85FFCE'), ('_ice', '#77CCFF'), ('_purple', '#C397FF'),
                      ('_red', '#FF6868'), ('_gold', '#FFCE74')]:
    name = 'eclipse_wordmark' + suffix
    disc, *halo, rim, highlight, flare, star, text = paths(name)
    assert disc.get(android+'fillColor') == '#0A0B0E', name
    assert len(halo) == 4 and all(path.get(android+'strokeColor') == color for path in halo), name
    assert rim.get(android+'fillColor') == color, name
    assert all(path.get(android+'fillColor') == '#FFFFFF' for path in (highlight, flare, star)), name
    assert text.get(android+'fillColor') == letters.get(android+'fillColor'), name
    assert text.get(android+'pathData') == letters.get(android+'pathData'), name
    print(name, color)
for f in (src / 'ui').rglob('*.kt'):
    assert not re.search('0x[0-9A-Fa-f]{2}'+mint, f.read_text(), re.I), f
