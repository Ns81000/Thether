"""Regenerate the original device glyph and outlined lettering with Inkscape and ImageMagick."""
from pathlib import Path
from subprocess import run

root = Path(__file__).resolve().parents[1]
brand = root / "brand"
res = root / "android/app/src/main/res"
ink, mint = "#154EE0", "#FFFFFF"
# Two sweeping bands trace a wing and the stem of a T.
shape = ("M5 26C12 10 22 8 34 11C44 14 50 14 59 8C56 20 47 27 34 24C21 20 15 20 5 26Z "
         "M30 27C35 29 39 29 44 28L34 48Q31 55 17 56Z")
letters = ("M80 16H108 M94 16V48 M111 36H132C132 21 110 21 110 36C110 48 122 51 130 45 "
           "M145 18V41Q145 49 154 47 M139 26H154 M166 14V48 M166 35C166 22 186 21 186 35V48 "
           "M198 36H219C219 21 197 21 197 36C197 48 209 51 217 45 M230 26V48 M230 37Q230 25 242 25")

def svg(name, color, word=False, tile=False):
    width = 250 if word else 64
    background = f'<rect width="64" height="64" rx="15" fill="{ink}"/>' if tile else ''
    line = f'<path d="{letters}"/>' if word else ''
    path = brand / (name+".svg")
    path.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} 64" width="{width}" height="64" role="img" aria-label="Tether">{background}<g fill="{color}"><path d="{shape}"/></g><g fill="none" stroke="{color}" stroke-width="5.5" stroke-linecap="round" stroke-linejoin="round">{line}</g></svg>\n')
    run(["inkscape", str(path), "-w",str(width*6), "-o", str(path.with_suffix(".png"))],check=True)
    run(["mogrify","-strip",str(path.with_suffix(".png"))],check=True)

for theme, color in [("light",ink),("dark",mint)]:
    svg("wordmark-"+theme,color,True)
    svg("mark-"+theme,color)
svg("app",mint,tile=True)
# Explicit frames avoid ImageMagick truncating a long auto-resize list.
frames = (256, 160, 128, 112, 96, 80, 72, 64, 56, 48, 40, 32, 24, 20, 16)
args = ["convert"]
for size in frames:
    args.extend(["(", str(brand/"app.png"), "-resize", f"{size}x{size}", "-strip", ")"])
run([*args, str(root/"pc/Tether.ico")], check=True)
for name,viewport in [("mark",64),("launcher",108)]:
    tile = '<path android:fillColor="'+ink+'" android:pathData="M0 0H64V64H0Z"/>' if viewport==64 else ''
    transform = 'android:translateX="26.8" android:translateY="26.8" android:scaleX=".85" android:scaleY=".85"' if viewport==108 else ''
    (res/f"drawable/{name}.xml").write_text(f"""<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{viewport}dp" android:height="{viewport}dp" android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">
    {tile}
    <group {transform}>
        <path android:fillColor="{mint}" android:pathData="{shape}"/>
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
