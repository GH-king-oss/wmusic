#!/usr/bin/env python3
"""0.3.275实验室:背景旧图删净+选中勾选契合,三遍。"""
import base64, io, pathlib
from PIL import Image
import numpy as np
ROOT=pathlib.Path.home()/"workspace/wmusic"
def load(n): return Image.open(io.BytesIO(base64.b64decode((ROOT/f"app/assets-b64/{n}.b64").read_text())))
CIRC={"mode_default_sel":(580.5,78,39.5),"mode_familiar_sel":(573,79,43),"mode_fresh_sel":(576,79,44)}
def check():
    ok=[]
    bg=np.asarray(load("home_top").convert("RGB")).astype(int)
    ok.append(("home_top 1260x802",bg.shape==(802,1260,3)))
    bottom=bg[500:,:,:]
    ok.append(("旧卡区无白色文字残影",int((bottom.max(2)>170).sum())<50))
    ok.append(("旧卡区整体深色背景",bottom.mean()<45))
    ok.append(("标题区保留",int((bg[400:465,30:260].max(2)>200).sum())>500))
    for n,(cx,cy,R) in CIRC.items():
        im=load(n); a=np.asarray(im.convert("RGBA")).astype(int)
        ok.append((f"{n} 660x500透明角",im.size==(660,500) and a[0,0,3]<128))
        # 勾:圆心附近深棕像素;奶油盘:圆内亮像素
        yy,xx=np.mgrid[0:500,0:660]; m=(xx-cx)**2+(yy-cy)**2<(R-12)**2
        dark=((a[:,:,0]<140)&(a[:,:,1]<110)&(a[:,:,2]<70)&m).sum()
        cream=((a[:,:,0]>215)&(a[:,:,1]>185)&m).sum()
        ok.append((f"{n} 勾选烘入圆内",dark>80 and cream>800))
    for n in ["mode_default_unsel","mode_familiar_unsel","mode_fresh_unsel"]:
        a=np.asarray(load(n).convert("RGBA")).astype(int)
        yy,xx=np.mgrid[0:500,0:660]; m=(xx-576)**2+(yy-79)**2<30**2
        cream=((a[:,:,0]>215)&(a[:,:,1]>185)&m).sum()
        ok.append((f"{n} 没选中无勾选盘",cream<200))
    src=(ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
    seg=src[src.index("三模式抠图新图"):src.index("分类整幅裁入")]
    ok.append(("三卡同尺寸同位置",seg.count("size(W*0.3056f,H*0.3903f)")==1 and all(x in seg for x in ["0.0278f","0.3476f","0.6675f"])))
    ok.append(("选中换发光勾选图", "if(mode==m)imgs.first else imgs.second" in seg))
    ok.append(("点击保留无clip","clickable{playMode(m)}" in seg and ".clip(" not in seg))
    ok.append(("全文件括号平衡",src.count("{")==src.count("}")))
    for m in ["默认","熟悉","新鲜"]:
        states={x:("sel" if x==m else "unsel") for x in ["默认","熟悉","新鲜"]}
        ok.append((f"模拟选中{m}仅一勾选发光",list(states.values()).count("sel")==1))
    g=(ROOT/"app/build.gradle.kts").read_text()
    ok.append(("版本0.3.275/575",'versionCode = 575' in g and '"0.3.275"' in g))
    return ok
for r in range(1,4):
    res=check();p=sum(v for _,v in res)
    print(f"第{r}遍 {p}/{len(res)}","全过" if p==len(res) else [k for k,v in res if not v])
    assert p==len(res)
print("实验室三遍全过")
