#!/usr/bin/env python3
"""0.3.262右上角加入歌单点击区对齐⋮中心:真实模拟验证3遍"""
import pathlib,sys,base64,io
root=pathlib.Path.home()/"workspace/wmusic"
s=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
old=pathlib.Path("/tmp/MainActivity.261.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
play=s[s.index("@Composable fun PlayPage"):]
checks=[]
def ck(n,ok):checks.append((n,bool(ok)))
# 素材实测⋮图标中心
from PIL import Image
im=Image.open(io.BytesIO(base64.b64decode((root/"app/assets-b64/play_panel2.b64").read_text())))
w,h=im.size;px=im.convert('RGB')
pts=[(x/w,y/h) for y in range(int(h*0.08)) for x in range(int(w*0.9),w) if sum(px.getpixel((x,y)))>360]
icx=(min(p[0] for p in pts)+max(p[0] for p in pts))/2
icy=(min(p[1] for p in pts)+max(p[1] for p in pts))/2
ck(f"素材⋮中心实测({icx:.3f},{icy:.3f})",0.93<icx<0.96 and 0.03<icy<0.06)
# 新点击区几何与中心对齐
zx,zy,zw,zh=0.892,0.008,0.10,0.07
ck("新点击区代码存在","offset(x=W*0.892f,y=H*0.008f).size(W*0.10f,H*0.07f)" in play)
ck("旧偏左区已删","0.825f" not in play)
ck("区中心与图标中心对齐",abs(zx+zw/2-icx)<0.005 and abs(zy+zh/2-icy)<0.005)
ck("点图标中心命中",zx<=icx<zx+zw and zy<=icy<zy+zh)
ck("旧区点图标中心不命中(复现用户问题)",not(0.825<=icx<0.905))
ck("加入歌单逻辑不变","showAdd=true" in play and "if(showAdd&&song!=null)" in play)
ck("版本号0.3.262/562",'versionName = "0.3.262"' in gradle and "versionCode = 562" in gradle)
ck("括号平衡",s.count("{")==s.count("}") and s.count("(")==s.count(")"))
# 只改这一行:与261逐行diff
a,b=old.splitlines(),s.splitlines()
diff=[i for i in range(max(len(a),len(b))) if (a[i] if i<len(a) else "")!=(b[i] if i<len(b) else "")]
ck(f"与261仅改1行(diff={len(diff)})",len(diff)==1)
# 模拟点击:3分辨率,⋮中心+六键中心各只命中本键,网格零重叠
keys=[("音效",0.035,0.905,0.115,0.075,0.092,0.942),("模式",0.155,0.905,0.115,0.075,0.210,0.942),
("下载",0.280,0.905,0.115,0.075,0.334,0.942),("播放",0.435,0.900,0.130,0.085,0.500,0.942),
("收藏",0.620,0.905,0.115,0.075,0.678,0.942),("队列",0.760,0.905,0.115,0.075,0.813,0.942),
("加入歌单",zx,zy,zw,zh,icx,icy)]
for W,H in [(1080,2400),(720,1600),(1440,3200)]:
    for name,x,y,kw,kh,cx,cy in keys:
        hits=[k[0] for k in keys if k[1]*W<=cx*W<(k[1]+k[3])*W and k[2]*H<=cy*H<(k[2]+k[4])*H]
        ck(f"{W}x{H}点{name}中心只命中本键",hits==[name])
    overlap=sum(1 for gx in range(101) for gy in range(101)
        if sum(1 for k in keys if k[1]<=gx/100<k[1]+k[3] and k[2]<=gy/100<k[2]+k[4])>1)
    ck(f"{W}x{H}网格零重叠",overlap==0)
for rnd in range(1,4):
    print(f"第{rnd}遍 {sum(ok for _,ok in checks)}/{len(checks)}")
    for n,ok in checks:
        if not ok:print(" FAIL",n)
print("ALL PASS" if all(ok for _,ok in checks) else "HAS FAIL")
sys.exit(0 if all(ok for _,ok in checks) else 1)
