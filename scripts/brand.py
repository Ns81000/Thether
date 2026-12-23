"""Regenerate the original device glyph and outlined lettering with Inkscape and ImageMagick."""
from pathlib import Path
from subprocess import run

root = Path(__file__).resolve().parents[1]
brand = root / "brand"
res = root / "android/app/src/main/res"
ink, mint = "#093F39", "#ADFADE"
# An open monitor bezel and a handset share a diagonal connector.
shape = "M28 42H13Q7 42 7 36V17Q7 11 13 11H41Q47 11 47 17V19 M22 42V50 M15 50H28 M22 32L31 23 M39 26H51Q57 26 57 32V48Q57 54 51 54H39Q33 54 33 48V32Q33 26 39 26Z M43 46H47"
letters = ("M80 16H108 M94 16V48 M111 36H132C132 21 110 21 110 36C110 48 122 51 130 45 "
           "M145 18V41Q145 49 154 47 M139 26H154 M166 14V48 M166 35C166 22 186 21 186 35V48 "
           "M198 36H219C219 21 197 21 197 36C197 48 209 51 217 45 M230 26V48 M230 37Q230 25 242 25")

def svg(name, color, word=False, tile=False):
    width = 250 if word else 64
    background = f'<rect width="64" height="64" rx="15" fill="{ink}"/>' if tile else ''
    line = f'<path d="{letters}"/>' if word else ''
    path = brand / (name+".svg")
    path.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} 64" width="{width}" height="64" role="img" aria-label="Tether">{background}<g fill="none" stroke="{color}" stroke-width="5.5" stroke-linecap="round" stroke-linejoin="round"><path d="{shape}"/>{line}</g></svg>\n')
    run(["inkscape", str(path), "-w",str(width*6), "-o", str(path.with_suffix(".png"))],check=True)
    run(["mogrify","-strip",str(path.with_suffix(".png"))],check=True)

for theme, color in [("light",ink),("dark",mint)]:
    svg("wordmark-"+theme,color,True)
    svg("mark-"+theme,color)
svg("app",mint,tile=True)
run(["convert",str(brand/"app.png"),"-define","icon:auto-resize=256,128,64,48,32,24,20,16",str(root/"pc/Tether.ico")],check=True)
for name,viewport in [("mark",64),("launcher",108)]:
    tile = '<path android:fillColor="'+ink+'" android:pathData="M0 0H64V64H0Z"/>' if viewport==64 else ''
    transform = 'android:translateX="25.2" android:translateY="25.2" android:scaleX=".9" android:scaleY=".9"' if viewport==108 else ''
    (res/f"drawable/{name}.xml").write_text(f"""<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{viewport}dp" android:height="{viewport}dp" android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">
    {tile}
    <group {transform}>
        <path android:strokeColor="{mint}" android:strokeWidth="5.5" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{shape}"/>
    </group>
</vector>
""".replace("    \n",""))
for suffix in ["", "-v33"]:
    folder = res/("mipmap-anydpi"+suffix)
    folder.mkdir(exist_ok=True)
    mono='    <monochrome android:drawable="@drawable/launcher"/>\n' if suffix else ''
    (folder/"tether.xml").write_text(f"""<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/tether_ink"/>
    <foreground android:drawable="@drawable/launcher"/>
{mono}</adaptive-icon>
""")
(res/"values").mkdir(exist_ok=True)
(res/"values/brand.xml").write_text(f'<resources><color name="tether_ink">{ink}</color></resources>\n')
