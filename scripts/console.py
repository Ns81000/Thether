"""Draw the Tether controls from geometry. Python 3, Inkscape and ImageMagick."""
from pathlib import Path
from subprocess import run, DEVNULL
from tempfile import TemporaryDirectory
import math

root = Path(__file__).resolve().parents[1]
res = root/"android/app/src/main/res/drawable-nodpi"
res.mkdir(exist_ok=True)
pc = root/"pc"
paper = "#f4f0ed"
svg = []

def add(s):
    svg.append(s)

def gradient(name, colors, radial=False, x=.5, y=.5):
    tag = "radialGradient" if radial else "linearGradient"
    attr = f'cx="{x}" cy="{y}" r=".64"' if radial else 'x2="0" y2="1"'
    add(f'<{tag} id="{name}" {attr}>')
    stops = colors.split()
    for i, c in enumerate(stops):
        add(f'<stop offset="{i/(len(stops)-1)}" stop-color="#{c}"/>')
    add(f'</{tag}>')

def paint(c):
    return c if c.startswith('#') or c=='none' else f'url(#{c})'

def rect(x,y,w,h,r,color,stroke='none',sw=1,opacity=1):
    add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{paint(color)}" stroke="{paint(stroke)}" stroke-width="{sw}" opacity="{opacity}"/>')

def dot(cx,cy,r,c,stroke='none',sw=1):
    rect(cx-r,cy-r,2*r,2*r,r,c,stroke,sw)

def path(p,colour,width,opacity=1,dy=0,dx=0):
    add(f'<path d="{p}" transform="translate({dx} {dy})" fill="none" stroke="{paint(colour)}" stroke-width="{width}" stroke-linecap="round" stroke-linejoin="round" opacity="{opacity}"/>')

def fill(p,c):
    add(f'<path d="{p}" fill="{paint(c)}"/>')

def shadow(x,y,w,h,r,amt=1):
    for dy,blur,alpha in [(6,5,.32),(3,1.4,.28)]:
        add(f'<g filter="url(#s{blur})">')
        rect(x,y+dy*amt,w,h,r,'#160f18',opacity=alpha*amt)
        add('</g>')

def key(x,y,w,h,r,blue=False,depth=7):
    shadow(x,y,w,h,r)
    rect(x-1,y-1,w+2,h+2,r+1,"edge" if not blue else "base","#342e39" if blue else "#b6a89e",.55)
    rect(x,y,w,h-depth,r,"rim" if not blue else "blue","#ffffff" if not blue else "#839aff",1)
    rect(x+2,y+2,w-4,h-depth-4,r-2,"face" if not blue else "cap")
    path(f'M{x+r} {y+1.3}h{max(0,w-2*r)}',"#ffffff",1,.65)

def well(x,y,w,h,r):
    rect(x,y,w,h,r,"groove","#fffdfa",1.4)
    rect(x+2,y+3,w-4,h-5,r-2,"well","#c9bcb4",.6)

def cable(d):
    add('<g filter="url(#s1.4)">')
    path(d,"#130b20",13,.38,4)
    add('</g>')
    # Successive concentric strokes model a rounded vinyl sheath.
    for w,c in [(12,"071649"),(11,"12328c"),(9,"1239d5"),(7,"1248fa"),(4,"316bff")]:
        path(d,"#"+c,w)
    path(d,"#abdcff",2,.7,-1.9,-1.5)
    path(d,"#ecfaff",1,.6,-2,-1.4)
    path(d,"#0a2374",2,.48,3,1.7)

def socket(x,y):
    shadow(x-17,y-17,34,34,17,.5)
    dot(x,y,17,"rim","#fff")
    dot(x,y,13,"groove")
    dot(x,y,10,"#211c24","#afa59e",1.4)
    dot(x,y,7.5,"#0c39e9")

def begin(w,h):
    svg.clear()
    add(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{w}" height="{h}"><defs>')
    for b in [5,1.4]:
        add(f'<filter id="s{b}" x="-80%" y="-80%" width="260%" height="260%" color-interpolation-filters="sRGB"><feGaussianBlur stdDeviation="{b}"/></filter>')
    gradient("base","547bff 0a37d8 07174a")
    gradient("blue","83afff 1f5bff 0a32c8 082483")
    gradient("cap","3e77ff 2056f5 103ee2 0d32c2")
    gradient("edge","ffffff b8aca4 fbf6ed d1c5bc a4998f")
    gradient("rim","ffffff f9f4ef ccc1bb")
    gradient("face","fffefa f5f1ed eee9e5")
    gradient("groove","958984 cbbfb6 fffdfa")
    gradient("well","d9d2cd efe9e4 f8f5f1")
    gradient("rim2","b4bedb 252d4c 939ab0 e7eaff")
    gradient("glass","111b3c 3f5690 162249 080d21 33477b 0a1029",True,.6,.35)
    gradient("iris","697ee9 162d5f 0f1d45 050d23 000411",True,.42,.23)
    gradient("sky","99d6ff 226af8 150e79")
    gradient("silk","e8fdff 41a8ff 003adb 00147e")
    gradient("azure","9feaff 2765ff 091986")
    gradient("dial","ffffff f9f6f3 e7e1dc",True,.35,.25)
    add('</defs>')

def render(name,width,desktop=False):
    with TemporaryDirectory() as t:
        f=Path(t)/"source.svg"
        f.write_text(''.join(svg)+'</svg>')
        png=Path(t)/"panel.png"
        run(["inkscape",str(f),"-w",str(width),"-o",str(png)],stderr=DEVNULL,check=True)
        if desktop:
            run(["convert",str(png),"-background",paper,"-alpha","remove","-alpha","off","-strip","BMP3:"+str(pc/(name+".bmp"))],check=True)
        else:
            run(["convert",str(png),"-strip","-quality","94",str(res/(name+".webp"))],check=True)

def devices():
    # The two ends of the same real connection. Wallpaper is an original folded wave.
    cable('M160 231 C160 330 284 280 284 226 Q284 186 310 186 H520 Q552 186 552 229 C552 311 630 306 630 222')
    for x in [160,630]:
        rect(x-12,219,24,23,5,"edge","#a5998f")
    add('<g transform="translate(3 0) scale(.91 1)">')
    shadow(43,26,258,178,22)
    rect(152,185,40,41,6,"edge")
    rect(122,218,100,11,5,"edge","#c3b9b1")
    key(44,24,256,176,20,False,4)
    add('</g>')
    key(574,5,112,218,20,False,4)
    for x,y,w,h,r in [(54,35,211,128,10),(581,13,98,195,15)]:
        rect(x-1,y-1,w+2,h+2,r+1,"#162044","#d2c4c1",1.4)
        add(f'<clipPath id="c{x}"><rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}"/></clipPath><g clip-path="url(#c{x})">')
        add(f'<g transform="translate({x} {y}) scale({w/200} {h/120})">')
        rect(0,0,200,120,0,"sky")
        fill('M-4 93C60 101 45 4 109 22S149 9 204 -8V130H-4Z',"silk")
        fill('M-4 103C114 80 83 -2 204 23V130H-4Z',"azure")
        fill('M-4 126C88 130 99 18 209 61V130H-4Z',"silk")
        fill('M61 133C126 116 152 71 209 89V130Z',"azure")
        add('</g></g>')
    dot(630,22,3,"#061138")
    # The monitor carries the actual brand silhouette.
    from xml.etree import ElementTree
    shape=ElementTree.parse(root/'brand/app.svg').find('.//{*}path').attrib['d']
    add('<g transform="translate(150 170) scale(.3)">')
    fill(shape,"#1947c7")
    add('</g>')

def controls():
    begin(390,628)
    socket(47,40)
    cable('M47 40 V92 Q47 116 75 116 H305 Q357 116 357 166 V276 Q357 307 317 307 H80 Q32 307 32 353 V403 Q32 431 67 431 H307 Q358 431 358 474 V561 Q358 603 312 603 H77 Q32 603 32 560 V495 Q32 460 61 460')
    for x,y in [(357,215),(32,375),(358,521),(32,521)]:
        rect(x-10,y-10,20,20,5,"edge","#c2b7b2")
    render("circuit",975)
    begin(294,98)
    well(2,4,290,88,42)
    path('M142 22v51','#c3b9b2',1)
    path('M143 22v51','#ffffff',1)
    render("readout",735)
    begin(304,184)
    key(12,8,280,158,35,True,14)
    render("lock_key",912)
    begin(220,94)
    key(9,6,202,72,28,False,7)
    render("ivory",660)
    begin(114,114)
    key(10,6,94,94,47,False,6)
    dot(57,50,37,"rim2","#c2bab7")
    dot(57,50,33,"glass","#101322",2)
    for r in range(22,33,2):
        dot(57,50,r,"none","#202b48",.65)
    dot(57,50,21,"iris","#7889a9",.65)
    dot(57,50,13,"glass","#0c1123",1)
    dot(57,50,8,"#060b16")
    for x,y,r,a in [(51,39,4,.6),(46,44,2,.42),(65,61,4,.24),(54,47,1.5,.8)]:
        rect(x-r,y-r,2*r,2*r,r,"#c8e8ff",opacity=a)
    render("shutter",342)
    begin(164,164)
    well(5,5,154,154,77)
    shadow(12,14,140,140,70,.7)
    dot(82,83,70,"edge","#b7a99f")
    for j in range(104):
        a=math.tau*j/104
        x,y=math.cos(a),math.sin(a)
        path(f'M{82+63*x} {82+63*y}l{6*x} {6*y}',"#837467",1.2,.45)
    dot(82,79,66,"rim","#fffdfa",.8)
    dot(82,78,63,"dial","#ded7d2",1)
    for j in range(21):
        a=math.radians(160+j*11)
        x,y=math.cos(a),math.sin(a)
        length=10 if j%5==0 else 6
        path(f'M{82+55*x} {78+55*y}l{-length*x} {-length*y}',"#273553",1.9 if j%5==0 else 1.2)
    render("dial",492)
    begin(780,320)
    devices()
    render("bridge",1560)
    render("bridge",1170,True)
    begin(328,628)
    rect(0,0,328,628,0,paper)
    cable("M180 -8V92Q180 130 140 130H97Q35 130 35 191V406Q35 474 88 474H236Q292 474 292 534V640")
    socket(180,93)
    add('<g transform="translate(-15 195) scale(.47)">')
    devices()
    add('</g>')
    key(87,362,161,91,24,True)
    from xml.etree import ElementTree
    add('<g transform="translate(134 370) scale(1.05)">')
    fill(ElementTree.parse(root/'brand/app.svg').find('.//{*}path').attrib['d'],"#ffffff")
    add('</g>')
    render("welcome",164,True)
    begin(254,850)
    for i,blue in enumerate([False,True]):
        key(10,7+96*i,234,72,22,blue)
    for i,on in enumerate([False,True]):
        y=202+90*i
        cable(f"M0 {y+29}H254")
        key(35,y,184,66,32,False,6)
        well(100,y+10,95,40,20)
        if on:rect(103,y+13,89,34,17,"#15af88")
        x=151 if on else 102
        key(x,y+10,42,39,18,False,3)
        for k in [-5,0,5]:
            path(f'M{x+21+k} {y+11+11}v12',"#c3bab2",1)
        dot(69,y+29,10,"groove")
        dot(69,y+29,8,"#21e9ae" if on else "#b8b3b2","#fff")
        dot(67,y+27,2,"#fff")
    # Gear and menu caps.
    key(93,391,68,68,34,False,5)
    for j in range(8):
        a=math.tau*j/8
        path(f'M127 422l{17*math.sin(a)} {17*math.cos(a)}','#152344',6)
    dot(127,422,14,"#152344")
    dot(127,422,7,"#f6f2ee")
    for i,on in enumerate([False,True]):
        y=481+96*i
        key(10,y,234,72,22)
        well(143,y+13,71,40,20)
        if on:rect(146,y+16,65,34,17,"#19c998")
        key(177 if on else 146,y+15,35,35,17,False,3)
    # Compact buttons in setup and pairing.
    for i,blue in enumerate([False,True]):
        key(10,676+86*i,234,63,19,blue)
    render("keys",381,True)

if __name__ == "__main__":
    controls()
