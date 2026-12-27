#!/usr/bin/env python3
"""0.3.276实验室:三模式满贴合无黑边。模拟三种选中态合成+逐项核查,跑3遍。"""
import base64, io, pathlib, sys
from PIL import Image
ROOT=pathlib.Path.home()/"workspace/wmusic"
def load(n): return Image.open(io.BytesIO(base64.b64decode((ROOT/f"app/assets-b64/{n}.b64").read_text())))
CARDS=[("mode_default_sel","mode_default_unsel"),("mode_familiar_sel","mode_familiar_unsel"),("mode_fresh_sel","mode_fresh_unsel")]
FX=[0.0278,0.3476,0.6675]
def run(rnd):
    ok=[]
    def chk(name,cond): ok.append((name,bool(cond)))
    home=load("home_top").convert("RGB"); W,H=home.size
    chk("home_top尺寸1260x802",(W,H)==(1260,802))
    # 卡区背景非纯黑:缝隙像素均值/星点
    gap=[home.getpixel((x,y)) for x in range(424,436) for y in range(500,780,7)]
    chk("卡缝背景非纯黑(均值>8)",sum(sum(p) for p in gap)/len(gap)/3>8)
    chk("卡区有星点(亮像素>20)",sum(1 for x in range(0,W,3) for y in range(490,800,3) if sum(home.getpixel((x,y)))>240)>20)
    imgs={}
    for sel,unsel in CARDS:
        for n in (sel,unsel):
            im=load(n).convert("RGBA"); imgs[n]=im
            chk(f"{n}尺寸660x500",im.size==(660,500))
            a=im.getchannel("A")
            # 满贴:四边中点不透明
            chk(f"{n}四边满贴不透明",all(a.getpixel(p)>250 for p in [(330,1),(330,498),(1,250),(658,250)]))
            # 无黑边:边缘环无近黑不透明像素(发光/卡面色)
            edge=[im.getpixel((x,2)) for x in range(60,600,20)]+[im.getpixel((x,497)) for x in range(60,600,20)]\
                +[im.getpixel((2,y)) for y in range(60,440,20)]+[im.getpixel((657,y)) for y in range(60,440,20)]
            chk(f"{n}边缘无黑边",all(not(sum(p[:3])<45 and max(p[:3])-min(p[:3])<18) for p in edge))
            # 半透明边缘像素不带黑fringe
            semi=[im.getpixel((x,y)) for x in range(0,660,7) for y in range(0,500,7) if 10<im.getpixel((x,y))[3]<245]
            chk(f"{n}圆角边缘无黑fringe",all(not(sum(p[:3])<45 and max(p[:3])-min(p[:3])<18) for p in semi) if semi else True)
    # 选中勾选盘存在/没选中无盘(右上圆区奶油色像素)
    for (sel,unsel),(cx,cy) in zip(CARDS,[(580,78),(573,79),(576,79)]):
        def cream(im): return sum(1 for x in range(cx-25,cx+25) for y in range(cy-25,cy+25)
                                  if (lambda p:p[0]>220 and p[1]>200 and p[2]>140)(im.getpixel((x,y))))
        chk(f"{sel}勾选盘在",cream(imgs[sel])>800)
        chk(f"{unsel}无勾选盘",cream(imgs[unsel])<300)
    # 代码:框比例一致+版本+括号平衡(模式段)
    src=(ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
    chk("代码框比例660x500","W*0.3056f*500f/660f" in src)
    chk("无旧拉伸框","H*0.3903f" not in src)
    g=(ROOT/"app/build.gradle.kts").read_text()
    chk("版本0.3.276/576","0.3.276" in g and "576" in g)
    seg=src[src.index("三模式满贴合"):src.index("分类整幅裁入")]
    chk("全文件括号平衡",src.count("{")==src.count("}") and src.count("(")==src.count(")"))
    # 模拟合成三种选中态:卡满贴原位置,缝隙为星云
    for si in range(3):
        comp=home.copy().convert("RGBA")
        for i,(sel,unsel) in enumerate(CARDS):
            im=imgs[sel if i==si else unsel].resize((385,292),Image.LANCZOS)
            comp.alpha_composite(im,(round(FX[i]*W),round(0.610*H)))
        chk(f"模拟选中{si}合成无黑框",sum(sum(comp.getpixel((430,y))[:3]) for y in range(520,760,20))/12/3>6)
        if rnd==1 and si==2:
            out=pathlib.Path.home()/"workspace/your_files/三模式满贴合无黑边效果图模拟预览.jpg"
            comp.convert("RGB").save(out,quality=92); print("mockup",out)
    passed=sum(1 for _,c in ok if c)
    for n,c in ok:
        if not c: print("FAIL",n)
    print(f"round{rnd}: {passed}/{len(ok)}")
    return passed==len(ok)
sys.exit(0 if all(run(r) for r in (1,2,3)) else 1)
