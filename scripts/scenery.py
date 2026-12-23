"""Draw Tether's original lake illustration. Run with Python, Inkscape and ImageMagick."""
from pathlib import Path
from random import Random
from subprocess import run
from tempfile import TemporaryDirectory

root=Path(__file__).resolve().parents[1]
res=root/"android/app/src/main/res/drawable-nodpi"
res.mkdir(exist_ok=True)
def scene(night):
    rng=Random(212)
    def pick(light,dark):return dark if night else light
    parts=['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 560" width="800" height="560">']
    add=parts.append
    def gradient(name, colors, horizontal=False):
        add(f'<linearGradient id="{name}" x2="{int(horizontal)}" y2="{int(not horizontal)}">')
        for i,c in enumerate(colors.split()):
            add(f'<stop offset="{i/(len(colors.split())-1):.3f}" stop-color="#{c}"/>')
        add('</linearGradient>')
    def path(d,c,a=1):
        add(f'<path d="{d}" fill="{c}" opacity="{a}"/>')
    def circle(x,y,r,c,a=1):
        add(f'<circle cx="{x}" cy="{y}" r="{r}" fill="{c}" opacity="{a}"/>')
    def rect(x,y,w,h,r,c,a=1):
        add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{c}" opacity="{a}"/>')
    add('<defs>')
    gradient("sky",pick("80bffb a6dafa f1f8ee ffd49d","101936 192c61 4658aa ab96da"))
    gradient("lake",pick("b9ecf9 75c3ed 62abd9","678cc9 355d9a 204273"))
    gradient("light",pick("fffce0 ffd080","ffffff a0eaff"))
    gradient("frame","344f7a 172d54 102044")
    gradient("metal",pick("d5e5fa ffffff b1c5df","729bd8 d8e7ff 728ec4"))
    gradient("stand",pick("697fa4 afc9e4 ecf7ff","284675 6886b0 c6e0ff"))
    gradient("screen",pick("1970ef 41b6ff c9f7ff","334ec9 7160de 96e4ff"))
    gradient("surf","3862f6 76dbff e8fbff",True)
    add('<clipPath id="screenEdge"><rect x="263" y="196" width="274" height="153" rx="9"/></clipPath></defs>')
    rect(0,0,800,410,0,"url(#sky)")
    if night:
        for i in range(94):
            circle(rng.randrange(800),rng.randrange(280),rng.choice([1,1,2]),"#e1fcff",rng.choice([.4,.7,.9]))
    for r,a in [(113,.08),(85,.13),(64,.25),(46,1)]:
        circle(602,196,r,"url(#light)",a)
    if night:circle(620,180,41,"#334586")
    cloud=pick("#fffefa","#96b8ff")
    for x,y,scale in [(-55,163,1.05),(652,111,.75),(530,235,.8),(35,244,.48),(224,125,.38)]:
        add(f'<g transform="translate({x} {y}) scale({scale})">')
        path("M0 36 Q10 14 52 19 Q72 -19 104 5 C137 -42 187 -25 193 11 Q220 6 239 22 Q289 21 299 37Z",cloud,pick(.73,.17))
        rect(86,44,150,5,3,cloud,.37)
        add('</g>')
    for x,y,k in [(182,202,1),(213,178,.67),(147,186,.62),(702,272,.74)]:
        add(f'<path transform="translate({x} {y}) scale({k})" d="M-13 -5 Q-4 -6 0 1 Q4 -8 14 -9" fill="none" stroke="{pick("#315a94","#e2eaff")}" stroke-width="3" stroke-linecap="round"/>')
    path("M0 245L77 277 120 264 176 303 209 287 256 320 428 309 528 338 651 259 699 291 748 256 800 268V417H0Z",pick("#9fc6e4","#576caa"))
    path("M0 242L86 300 143 312 201 345 274 353 378 391 542 343 587 348 669 313 741 287 800 249V405H0Z",pick("#689fce","#405690"))
    path("M0 307Q81 316 174 357L234 365 349 411H0Z M800 311L748 342 660 357 568 394 499 406H800Z",pick("#397fb6","#304472"))
    rect(0,393,800,167,0,"url(#lake)")
    for i in range(104):
        x,y=rng.randrange(800),rng.randrange(395,554)
        rect(x,y,rng.randrange(6,66),rng.choice([1,2,3]),2,cloud,rng.choice([.15,.32,.42]))
    for i in range(27):
        rect(rng.randint(540,615),398+i*4,rng.randint(6,66),3,2,pick("#fff4c7","#bbecff"),.8)
    def fir(x,y,h,c):
        add(f'<g transform="translate({x} {y}) scale({h/100:.3f})">')
        path("M-2 0V-12H-22L-11 -33H-18L-8 -51H-13L-4 -72H-8L0 -100L10 -72H6L15 -51H9L19 -32H12L24 -12H2V0Z",c)
        add('</g>')
    for side in (0,1):
        add(f'<g transform="translate({800*side} 0) scale({1-2*side} 1)">')
        c=pick("#21669c","#193467")
        path("M0 370L144 386 224 403 0 408Z",c)
        for x in range(0,192,9):
            fir(x,382+x//10,int((210-x)*rng.uniform(.16,.45)),c)
        c=pick("#114f84","#10284d")
        path("M0 418L98 440 160 462H0Z",c)
        for x in range(0,124,14):fir(x,440+x//6,rng.randint(70,180)-x//2,c)
        add('</g>')
    path("M0 455Q112 478 231 456L333 421 453 418 583 455Q647 485 800 428V560H0Z",pick("#386e98","#1a3760"))
    path("M0 504L148 474 205 459 262 430 539 427 653 481 800 476V560H0Z",pick("#234e77","#122744"))
    path("M183 453L263 412 370 399 500 404 567 418 611 447 532 459 290 465Z",pick("#87b9d3","#4c72a6"))
    path("M183 453L290 465 532 459 611 447 564 485 224 497Z",pick("#4b83aa","#2f5682"))
    add('<ellipse cx="400" cy="428" rx="131" ry="11" fill="#143d6f" opacity=".33"/>')
    # Brushed aluminium monitor and hand-drawn folded wallpaper.
    rect(333,422,134,9,4,"#476d96")
    path("M369 373H431L438 411Q440 416 463 421L466 426H334L337 421Q360 416 362 411Z","url(#stand)")
    rect(334,423,132,5,2,"url(#metal)")
    rect(248,181,304,202,21,"#23476a")
    rect(248,178,304,201,21,"url(#metal)")
    rect(251,181,298,178,18,"url(#frame)")
    rect(263,196,274,153,9,"url(#screen)")
    add('<g clip-path="url(#screenEdge)">')
    path("M241 172Q321 322 442 257T610 257V369H245Z","#1c57df")
    path("M243 330C393 347 438 163 563 208Q471 211 417 284C370 339 305 368 243 330","url(#surf)")
    path("M249 346C382 330 439 234 563 277L555 360H239Z","#1835ad")
    path("M330 362C443 303 458 264 565 258Q472 297 448 365Z","#5276ff")
    path("M395 364C430 323 494 324 564 259V365Z","#1c4be2")
    path("M240 165H391L293 355H240Z","#ffffff",.1)
    add('</g>')
    circle(400,189,3,"#101d37")
    rect(384,367,32,4,2,"#668bb0")
    for x,y,h in [(10,554,210),(71,549,146),(102,551,107),(713,545,134),(756,544,180),(798,546,248)]:
        fir(x,y,h,pick("#12385e","#0c1c39"))
    path("M0 496Q68 468 219 518Q422 477 592 512L800 467V560H0Z",pick("#143c60","#0c1c39"))
    add('</svg>')
    return '\n'.join(parts)+'\n'
with TemporaryDirectory() as t:
    for night in [False,True]:
        name="dusk" if night else "dawn"
        src=root/f"brand/{name}.svg"
        src.write_text(scene(night))
        raster=t+'/'+name+'.png'
        run(["inkscape",str(src),"-w","1200","-o",raster],check=True)
        run(["convert",raster,"-strip","-quality","93",str(res/(name+".webp"))],check=True)
        if not night:
            wide=scene(False).replace('viewBox="0 0 800 560" width="800"', 'viewBox="-920 0 1720 560" width="1720"').replace('</svg>', """
<linearGradient id="mist" x2="1" y2="0"><stop offset="0.565" stop-color="#e3f2ff"/><stop offset="0.715" stop-color="#e3f2ff" stop-opacity="0"/></linearGradient>
<rect x="-920" width="1720" height="560" fill="url(#mist)"/></svg>""")
            portrait=scene(False).replace('viewBox="0 0 800 560" width="800" height="560"', 'viewBox="185 -150 430 823" width="430" height="823"').replace('</defs>','</defs><rect y="-151" width="800" height="152" fill="#80bffb"/><rect y="559" width="800" height="115" fill="#143c60"/>')
            for label,svg,width in [('shore',wide,1080),('welcome',portrait,164)]:
                path=Path(t)/(label+'.svg')
                path.write_text(svg)
                run(["inkscape",str(path),"-w",str(width),"-o",raster],check=True)
                run(["convert",raster,"-strip","BMP3:"+str(root/("pc/"+label+".bmp"))],check=True)
