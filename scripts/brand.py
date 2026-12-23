"""Regenerate the original device glyph and outlined lettering with Inkscape and ImageMagick."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
from math import sin, pi

root = Path(__file__).resolve().parents[1]
brand = root / "brand"
res = root / "android/app/src/main/res"
ink, mint = "#103FF2", "#FFFFFF"
# Two sweeping bands trace a wing and the stem of a T.
shape = ("M2 29C11 11 19 8 33 12C44 15 50 15 62 7C57 22 46 27 32 23C20 20 12 21 2 29Z "
         "M29 27C34 28.5 39 29 44 28L35 46C32 52 27 55 16 56Z")
letters = ("M80 16H108 M94 16V48 M111 36H132C132 21 110 21 110 36C110 48 122 51 130 45 "
           "M145 18V41Q145 49 154 47 M139 26H154 M166 14V48 M166 35C166 22 186 21 186 35V48 "
           "M198 36H219C219 21 197 21 197 36C197 48 209 51 217 45 M230 26V48 M230 37Q230 25 242 25")

def svg(name, color, word=False, tile=False):
    width = 250 if word else 64
    background = f'<rect width="64" height="64" rx="15" fill="{ink}"/>' if tile else ''
    line = f'<path d="{letters}" stroke="{color}"/>' if word else ''
    glyph = ink if name=="wordmark-light" else color
    inset = ' transform="translate(5.12 5.12) scale(.84)"' if tile else ''
    path = brand / (name+".svg")
    path.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} 64" width="{width}" height="64" role="img" aria-label="Tether">{background}<g fill="{glyph}"{inset}><path d="{shape}"/></g><g fill="none" stroke="{color}" stroke-width="5.5" stroke-linecap="round" stroke-linejoin="round">{line}</g></svg>\n')
    run(["inkscape", str(path), "-w",str(width*6), "-o", str(path.with_suffix(".png"))],check=True)
    run(["mogrify","-strip",str(path.with_suffix(".png"))],check=True)

for theme, color in [("light",ink),("dark",mint)]:
    svg("wordmark-"+theme,"#0B101B" if theme=="light" else mint,True)
    svg("mark-"+theme,color)
svg("app",mint,tile=True)
# Explicit frames avoid ImageMagick truncating a long auto-resize list.
frames = (256, 160, 128, 112, 96, 80, 72, 64, 56, 48, 40, 32, 24, 20, 16)
for source,target,sizes in [("app","Tether",frames),("mark-light","Mark",frames[3:]),("mark-dark","MarkDark",frames[3:])]:
    args = ["convert"]
    for size in sizes:
        args.extend(["(", str(brand/(source+".png")), "-resize", f"{size}x{size}", "-strip", ")"])
    run([*args, str(root/("pc/"+target+".ico"))], check=True)
for name,viewport in [("mark",64),("launcher",108)]:
    fore = ink if viewport == 64 else mint
    transform = 'android:translateX="26.8" android:translateY="26.8" android:scaleX=".85" android:scaleY=".85"' if viewport==108 else ''
    (res/f"drawable/{name}.xml").write_text(f"""<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{viewport}dp" android:height="{viewport}dp" android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">
    <group {transform}>
        <path android:fillColor="{fore}" android:pathData="{shape}"/>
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

# Source artwork for the installer. The live clients draw this family of curves
# at the display resolution so they can respond to connection state and motion.
curves = []
for i in range(25):
    a = i/24
    points = []
    for j in range(161):
        t = j/160
        y = .83-.65*t + .16*sin(2*pi*t) + (a-.5)*.55*sin(1.65*pi*t)
        points.append(f"{600*t:.2f},{200*y:.2f}")
    curves.append('<polyline points="'+' '.join(points)+'"/>')
ribbon = '<g fill="none" stroke="'+ink+'" stroke-opacity=".45" stroke-width=".95">' + ''.join(curves) + '</g>'
(brand/"ribbon.svg").write_text('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 200">'+ribbon+'</svg>\n')
with TemporaryDirectory() as tmp:
    svg_path=Path(tmp)/"welcome.svg"
    png=Path(tmp)/"welcome.png"
    svg_path.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 328 628"><rect width="328" height="628" fill="#f3f7ff"/><g transform="translate(-160 260) rotate(-24 300 100)">{ribbon}</g><g transform="translate(102 118) scale(1.9)"><path fill="{ink}" d="{shape}"/></g></svg>')
    run(["inkscape",str(svg_path),"-w","656","-o",str(png)],check=True)
    run(["convert",str(png),"-resize","164x314","-strip","BMP3:"+str(root/"pc/welcome.bmp")],check=True)
