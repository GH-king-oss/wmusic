#!/usr/bin/env python3
"""0.3.275: home_top旧三模式镜像残影清干净(只留星空背景)+选中卡右上圆圈勾选烘入同心同径。"""
import base64, io, pathlib, random
from PIL import Image, ImageDraw, ImageFilter
ROOT = pathlib.Path.home()/"workspace/wmusic"
def load(n): return Image.open(io.BytesIO(base64.b64decode((ROOT/f"app/assets-b64/{n}.b64").read_text())))
def save(im,n,fmt,q=88):
    b=io.BytesIO(); im.save(b,fmt,quality=q,method=6) if fmt=="WEBP" else im.save(b,fmt,quality=q)
    (ROOT/f"app/assets-b64/{n}.b64").write_text(base64.b64encode(b.getvalue()).decode())
    print(n,len(b.getvalue())//1024,"KB")
# --- home_top: y>=472 旧卡镜像区 -> 干净深色星空(取472行横向模糊延伸+渐暗+星点) ---
im=load("home_top").convert("RGB"); W,H=im.size
strip=im.crop((0,462,W,474)).resize((W,12)).filter(ImageFilter.GaussianBlur(6))
base=strip.resize((W,H-472))
px=base.load()
for y in range(base.height):
    f=1.0-0.45*(y/base.height)
    for x in range(0,W,2):
        r,g,b=px[x,y]; c=(int(r*f),int(g*f),int(b*f)); px[x,y]=c
        if x+1<W: px[x+1,y]=c
base=base.filter(ImageFilter.GaussianBlur(2))
d=ImageDraw.Draw(base); rnd=random.Random(275)
for _ in range(260):
    x,y=rnd.randrange(W),rnd.randrange(base.height); s=rnd.choice([1,1,1,2]); a=rnd.randint(40,150)
    d.ellipse([x,y,x+s,y+s],fill=(a,a,int(a*0.85)))
# 顶部24px渐变融合
top=im.crop((0,472,W,496))
mask=Image.linear_gradient("L").resize((W,24))
base.paste(top,(0,0),mask.point(lambda v:255-v))
im.paste(base,(0,472))
save(im,"home_top","WEBP",86)
im.save("/tmp/modefix/home_top_new.jpg",quality=90)
# --- 选中卡勾选烘入:实测圆心/外径 ---
CIRC={"mode_default_sel":(580.5,78,39.5),"mode_familiar_sel":(573,79,43),"mode_fresh_sel":(576,79,44)}
for n,(cx,cy,R) in CIRC.items():
    card=load(n).convert("RGBA"); S=4
    ov=Image.new("RGBA",(660*S,500*S),(0,0,0,0)); dr=ImageDraw.Draw(ov)
    r=(R-10)*S
    # 奶油实心盘(与原默认选中盘同色)盖住内盘,外环保留
    for i in range(int(r),0,-1):
        t=i/r; col=(int(254-20*t),int(241-28*t),int(200-42*t),255)
        dr.ellipse([cx*S-i,cy*S-i,cx*S+i,cy*S+i],fill=col)
    w=max(5,int(R*0.16))*S
    pts=[(cx-R*0.42,cy+R*0.02),(cx-R*0.13,cy+R*0.34),(cx+R*0.46,cy-R*0.36)]
    dr.line([(x*S,y*S) for x,y in pts],fill=(96,66,28,255),width=w,joint="curve")
    for x,y in pts: dr.ellipse([x*S-w/2,y*S-w/2,x*S+w/2,y*S+w/2],fill=(96,66,28,255))
    card.alpha_composite(ov.resize((660,500),Image.LANCZOS))
    save(card,n,"WEBP",90)
    card.convert("RGB").save(f"/tmp/modefix/{n}_new.jpg",quality=92)
print("done")
