#!/usr/bin/env python3
"""0.3.276: 三模式高亮/非高亮满贴合无黑边。
根因:抠图边缘带源图黑底fringe+卡区背景被清成纯黑+框(385x313)与图(660x500)比例不一致拉伸。
修:原图逐卡紧裁内缩5px去黑边、圆角alpha、边缘去黑;home_top卡区改星云背景(非纯黑);代码框比例与图一致。"""
import base64, io, pathlib, random, math
from PIL import Image, ImageDraw, ImageFilter
ROOT = pathlib.Path.home()/"workspace/wmusic"
SRC_UNSEL = pathlib.Path.home()/"workspace/user/files/1000503362_1_tkf0.jpg"  # 图2没选中
SRC_SEL   = pathlib.Path.home()/"workspace/user/files/1000503363_2_35vs.jpg"  # 图3选中发光
def load(n): return Image.open(io.BytesIO(base64.b64decode((ROOT/f"app/assets-b64/{n}.b64").read_text())))
def save(im,n,q=90):
    b=io.BytesIO(); im.save(b,"WEBP",quality=q,method=6)
    (ROOT/f"app/assets-b64/{n}.b64").write_text(base64.b64encode(b.getvalue()).decode())
    print(n,len(b.getvalue())//1024,"KB")

# 源图2048x512三卡实测边界(亮度扫描):x 32-690/718-1346/1376-2040, y 8-507
BOUNDS=[(32,8,691,508),(718,8,1347,508),(1376,8,2008,508)]
NAMES=[("mode_default_unsel","mode_default_sel"),("mode_familiar_unsel","mode_familiar_sel"),("mode_fresh_unsel","mode_fresh_sel")]
CIRC=[(580.5,78,39.5),(573,79,43),(576,79,44)]  # 选中卡右上圆实测(660x500坐标)
INSET=5
def make_card(src,bound):
    x0,y0,x1,y1=bound
    card=src.crop((x0+INSET,y0+INSET,x1-INSET,y1-INSET)).resize((660,500),Image.LANCZOS).convert("RGBA")
    # 圆角alpha(半径28,与原卡一致),4x超采样抗锯齿
    S=4; mask=Image.new("L",(660*S,500*S),0)
    ImageDraw.Draw(mask).rounded_rectangle([0,0,660*S-1,500*S-1],radius=28*S,fill=255)
    card.putalpha(mask.resize((660,500),Image.LANCZOS))
    # 边缘去黑:半透明像素RGB取内侧6px颜色,避免黑fringe
    px=card.load()
    for y in range(500):
        for x in range(660):
            r,g,b,a=px[x,y]
            if a<255:
                ix=min(653,max(6,x)); iy=min(493,max(6,y))
                # 向内偏移
                ix=x+(6 if x<330 else -6); iy=y+(6 if y<250 else -6)
                ir,ig,ib,_=px[max(0,min(659,ix)),max(0,min(499,iy))]
                px[x,y]=(ir,ig,ib,a)
    return card
def bake_check(card,cx,cy,R):
    S=4; ov=Image.new("RGBA",(660*S,500*S),(0,0,0,0)); dr=ImageDraw.Draw(ov)
    r=(R-10)*S
    for i in range(int(r),0,-1):
        t=i/r; dr.ellipse([cx*S-i,cy*S-i,cx*S+i,cy*S+i],fill=(int(254-20*t),int(241-28*t),int(200-42*t),255))
    w=max(5,int(R*0.16))*S
    pts=[(cx-R*0.42,cy+R*0.02),(cx-R*0.13,cy+R*0.34),(cx+R*0.46,cy-R*0.36)]
    dr.line([(x*S,y*S) for x,y in pts],fill=(96,66,28,255),width=w,joint="curve")
    for x,y in pts: dr.ellipse([x*S-w/2,y*S-w/2,x*S+w/2,y*S+w/2],fill=(96,66,28,255))
    card.alpha_composite(ov.resize((660,500),Image.LANCZOS)); return card

unsel=Image.open(SRC_UNSEL).convert("RGB"); sel=Image.open(SRC_SEL).convert("RGB")
for (un,sn),bound,circ in zip(NAMES,BOUNDS,CIRC):
    save(make_card(unsel,bound),un)
    save(bake_check(make_card(sel,bound),*circ),sn)

# home_top卡区(y>=472):星云背景替代纯黑——深空底+暖金/紫雾团+星点,顶部渐变融合
im=load("home_top").convert("RGB"); W,H=im.size
bg=Image.new("RGB",(W,H-472),(16,13,24))
ov=Image.new("RGB",(W,H-472),(0,0,0)); d=ImageDraw.Draw(ov)
for (cx,cy,rad,col) in [(300,60,420,(70,48,18)),(900,40,460,(38,26,66)),(620,300,520,(52,36,14)),(1150,280,380,(16,44,40)),(120,300,360,(44,20,52))]:
    for i in range(rad,0,-8):
        t=1-i/rad; d.ellipse([cx-i,cy-i//2,cx+i,cy+i//2],fill=tuple(int(c*t*t) for c in col))
ov=ov.filter(ImageFilter.GaussianBlur(60))
from PIL import ImageChops
bg=ImageChops.add(bg,ov)
d=ImageDraw.Draw(bg); rnd=random.Random(276)
for _ in range(500):
    x,y=rnd.randrange(W),rnd.randrange(bg.height); s=rnd.choice([1,1,1,2]); a=rnd.randint(50,190)
    d.ellipse([x,y,x+s,y+s],fill=(a,a,int(a*0.88)))
top=im.crop((0,472,W,502))
mask=Image.linear_gradient("L").resize((W,30))
bg.paste(top,(0,0),mask.point(lambda v:255-v))
im.paste(bg,(0,472)); save(im,"home_top",88)
print("done")
