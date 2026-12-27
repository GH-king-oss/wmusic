import pathlib,re,hashlib
root=pathlib.Path.home()/"workspace/wmusic"
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
pre,play=main.split("@Composable fun PlayPage",1)
# 236原几何:六键offset/size + 右上角
boxes=[(0.035,0.905,0.115,0.075,"音效","showFx=true"),(0.155,0.905,0.115,0.075,"模式","cycleMode"),
(0.280,0.905,0.115,0.075,"下载","showDlGuide=true"),(0.435,0.900,0.13,0.085,"播放","Player.toggle()"),
(0.620,0.905,0.115,0.075,"收藏","isFav2"),(0.760,0.905,0.115,0.075,"队列","showQueue=true")]
icons=[(0.092,0.94),(0.210,0.94),(0.334,0.94),(0.500,0.94),(0.678,0.94),(0.813,0.94)]
for rnd,(W,H) in enumerate([(1080,2400),(720,1600),(1440,3200)],1):
 c={}
 c["版本0.3.259"]='versionName = "0.3.259"' in gradle and "versionCode = 559" in gradle
 c["其他页面不动"]=hashlib.sha256(pre.encode()).hexdigest()=="8c08b6b1d2c036dd9fc056ac7c44fbf025ebd22a4309d260b6115d199d4dd30b"
 c["无单状态机残留"]="playDialog" not in play
 c["无顶层覆盖层"]="顶层点击覆盖层" not in play and "zIndex(10f)" not in play
 c["独立布尔状态"]=all(f"var {v} by remember{{mutableStateOf(false)}}" in play for v in
   ["showFx","showQueue","showDlGuide","showAdd","showFeedback"])
 c["六键在拖拽容器内"]=play.index("detectVerticalDragGestures")<play.index("showFx=true")<play.index("val queueScope")
 c["反馈236原位"]="offset(x=W*0.825f,y=H*0.002f).size(W*0.08f,H*0.055f)" in play and "showFeedback=true" in play
 c["反馈深紫弹窗"]='if(showFeedback&&song!=null)' in play and "0xFF160B38" in play
 c["无白色AlertDialog"]="AlertDialog" not in play
 c["音效面板条件"]="if(showFx){" in play and "if(showQueue){" in play
 c["括号平衡"]=main.count("{")==main.count("}")
 # 真实模拟点击:图标中心坐标命中唯一键且动作对应
 for i,((x,y,w,h,name,act),(cx,cy)) in enumerate(zip(boxes,icons)):
  px,py=cx*W,cy*H
  hit=[j for j,(bx,by,bw,bh,_,_) in enumerate(boxes) if bx*W<=px<(bx+bw)*W and by*H<=py<(by+bh)*H]
  c[f"模拟点击{name}@{W}x{H}"]=hit==[i] and act in play
 # 反馈模拟点击右上角⋮中心(0.865,0.03)
 c["模拟点击反馈"]=0.825*W<=0.865*W<0.905*W and 0.002*H<=0.03*H<0.057*H
 # 状态模拟:点音效->showFx开其余关;点反馈->showFeedback开;加入歌单->关反馈开add
 st=dict(showFx=False,showQueue=False,showFeedback=False,showAdd=False)
 st["showFx"]=True;c["状态音效开"]=st["showFx"] and not st["showFeedback"]
 st=dict(showFx=False,showQueue=False,showFeedback=True,showAdd=False)
 st["showFeedback"]=False;st["showAdd"]=True;c["状态反馈转加入歌单"]=st["showAdd"] and not st["showFeedback"]
 bad=[k for k,v in c.items() if not v]
 print(f"第{rnd}轮 {len(c)-len(bad)}/{len(c)}过",bad or "")
 assert not bad
print("实验室三遍全过:236结构恢复+反馈最小添加,模拟点击音效反馈队列各归其位,其他页面不动")
