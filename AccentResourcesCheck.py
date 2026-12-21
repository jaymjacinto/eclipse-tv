"""Run with Python 3 from the project directory to check the five logo resources."""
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
for i, color in enumerate(colors):
    name = 'eclipse_wordmark' if i == 0 else re.search(str(i) + r' -> R.drawable.(\w+)',brand).group(1)
    root = ET.parse(app / 'res/drawable' / (name + '.xml'))
    ring, letters = root.findall('group/path')
    for attr in ('strokeColor', 'fillColor'):
        assert ring.get(android+attr) == '#'+color, (name, attr, color)
        assert letters.get(android+attr) == '#FCFDFD', (name, attr)
    print(name, color)
for f in (src / 'ui').rglob('*.kt'):
    assert not re.search('0x[0-9A-Fa-f]{2}'+mint, f.read_text(), re.I), f
