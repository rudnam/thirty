# Converts Inter Tight (a variable font, e.g. InterTight[wght].ttf) into the static
# TTFs the app uses (core/designsystem/src/main/res/font): the five weights the app
# uses, 200 for the timer to 600, since Android before 8 can't pick a weight from a
# variable font. Only Latin: other scripts (Japanese above all) come from the
# phone's own fonts. Newsreader (the lines, in serif) is used as its static
# regular and italic files, renamed newsreader_regular.ttf / newsreader_italic.ttf.
# Both are under the SIL Open Font License (core/designsystem/src/main/assets).
#
#   python3 -m venv /tmp/fonts && /tmp/fonts/bin/pip install fonttools brotli
#   /tmp/fonts/bin/python android/fonts.py path/to/InterTight[wght].ttf
import os
import sys

from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

if len(sys.argv) != 2:
    sys.exit("usage: fonts.py <Inter Tight variable font>")
src = sys.argv[1]
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "core", "designsystem", "src", "main", "res", "font")
os.makedirs(out, exist_ok=True)

for weight in (200, 300, 400, 500, 600):
    name = f"inter_tight_{weight}"
    font = TTFont(src)
    where = {"wght": weight}
    if "opsz" in {a.axisTag for a in font["fvar"].axes}:
        where["opsz"] = 14
    static = instancer.instantiateVariableFont(font, where)
    static.flavor = None
    static.save(os.path.join(out, name + ".ttf"))
    print(name, weight)
