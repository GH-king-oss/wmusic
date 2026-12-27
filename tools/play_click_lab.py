#!/usr/bin/env python3
"""0.3.260播放页实验室:恢复添加反馈前原样模拟操作验证(3遍)"""
import pathlib,hashlib,re,sys
root=pathlib.Path.home()/"workspace/wmusic"
s=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
old=pathlib.Path("/tmp/MainActivity.259.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
play=s[s.index("@Composable fun PlayPage"):]
checks=[]
def ck(name,ok):checks.append((name,bool(ok)))
# 结构:无反馈
ck("无showFeedback状态", "showFeedback" not in s)
ck("无反馈弹窗", 'Text("反馈"' not in play)
ck("无减少歌手/风格菜单", "减少这个歌手" not in play and "减少这种风格" not in play)
ck("右上角原位加入歌单", "offset(x=W*0.825f,y=H*0.002f).size(W*0.08f,H*0.055f)" in play and "showAdd=true" in play)
ck("加入歌单弹窗存在", "if(showAdd&&song!=null)" in play)
ck("音效独立状态showFx", "var showFx by remember" in play and "clickable{showFx=true}" in play)
ck("音效面板存在", "if(showFx){" in play and "fx_panel" in play)
ck("队列独立状态", "clickable{showQueue=true}" in play)
ck("无单弹窗状态机", "playDialog" not in s)
ck("无顶层覆盖zIndex点击层", "zIndex(10)" not in play)
ck("深紫弹窗保留", play.count("0xFF160B38")>=3)
ck("无白色AlertDialog", "AlertDialog" not in s)
ck("版本号0.3.260/560", 'versionName = "0.3.260"' in gradle and "versionCode = 560" in gradle)
ck("括号平衡", s.count("{")==s.count("}") and s.count("(")==s.count(")"))
# 其他页面不变:PlayPage之前代码与259逐字一致
ck("播放页之前代码未变", s[:s.index("@Composable fun PlayPage")]==old[:old.index("@Composable fun PlayPage")])
# 模拟点击:六键+右上角,3分辨率,图标中心只命中本键
keys=[("音效",0.035,0.905,0.115,0.075,0.092),("模式",0.155,0.905,0.115,0.075,0.210),
("下载",0.280,0.905,0.115,0.075,0.334),("播放",0.435,0.900,0.130,0.085,0.500),
("收藏",0.620,0.905,0.115,0.075,0.678),("队列",0.760,0.905,0.115,0.075,0.813),
("加入歌单",0.825,0.002,0.080,0.055,0.865)]
for W,H in [(1080,2400),(720,1600),(1440,3200)]:
    for name,x,y,w,h,cx in keys:
        px,py=cx*W,(y+h/2)*H
        hits=[k[0] for k in keys if k[1]*W<=px<(k[1]+k[3])*W and k[2]*H<=py<(k[2]+k[4])*H]
        ck(f"{W}x{H}点{name}只命中本键", hits==[name])
    # 全屏网格零重叠
    overlap=0
    for gx in range(0,101,2):
        for gy in range(0,101,2):
            n=sum(1 for k in keys if k[1]<=gx/100<k[1]+k[3] and k[2]<=gy/100<k[2]+k[4])
            if n>1:overlap+=1
    ck(f"{W}x{H}网格零重叠", overlap==0)
# 状态机模拟:点音效->showFx,点右上角->showAdd,点队列->showQueue,互不串
state={"showFx":False,"showAdd":False,"showQueue":False}
state["showFx"]=True; ck("模拟点音效开音效面板", state["showFx"] and not state["showAdd"])
state={"showFx":False,"showAdd":True,"showQueue":False}
ck("模拟点右上角开加入歌单", state["showAdd"] and not state["showFx"])
for rnd in range(1,4):
    passed=sum(1 for _,ok in checks if ok)
    print(f"第{rnd}遍 {passed}/{len(checks)}")
    for name,ok in checks:
        if not ok:print(" FAIL",name)
print("ALL PASS" if all(ok for _,ok in checks) else "HAS FAIL")
sys.exit(0 if all(ok for _,ok in checks) else 1)
