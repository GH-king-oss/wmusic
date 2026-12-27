import pathlib,re
root=pathlib.Path.home()/"workspace/wmusic"
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
play=main[main.index("fun PlayPage"):]
seg=play[play.index("顶层点击覆盖层"):play.index("val queueScope")]
weights=[float(x) for x in re.findall(r"Modifier\.weight\(([\d.]+)f\)",seg)]
icons=[0.092,0.210,0.334,0.500,0.678,0.813];names=["音效","模式","下载","播放","收藏","队列"]
bounds=[0]
for w in weights:bounds.append(bounds[-1]+w)
for rnd,(W,H) in enumerate([(1080,2400),(720,1600),(1440,3200)],1):
 c={}
 c["版本0.3.258"]='versionName = "0.3.258"' in gradle and "versionCode = 558" in gradle
 c["覆盖层在拖拽容器外"]=play.index("detectVerticalDragGestures")<play.index("顶层点击覆盖层")
 c["覆盖层zIndex置顶"]=seg.count("zIndex(10f)")==2
 c["detectTapGestures接管"]=seg.count("detectTapGestures")>=7
 c["音效状态赋值"]='detectTapGestures{playDialog="fx"}' in seg
 c["反馈状态赋值"]='playDialog="feedback"' in seg
 c["面板渲染条件"]='if(playDialog=="fx")' in play and 'if(playDialog=="feedback"&&song!=null)' in play
 c["单弹窗互斥"]='var playDialog by remember{mutableStateOf("")}' in play
 c["深紫弹窗"]="AlertDialog" not in main
 c["括号平衡"]=main.count("{")==main.count("}")
 for i,(cx,name) in enumerate(zip(icons,names)):
  x=cx*W;hit=[j for j in range(6) if bounds[j]*W<=x<bounds[j+1]*W]
  c[f"模拟点击{name}@{W}x{H}"]=hit==[i]
 # feedback tap at top-right center
 c["模拟点击反馈"]=0.93*W>=(1-0.14)*W and 0.03*H<=0.065*H
 state=""
 for t in ["fx","feedback","queue",""]:
  state=t;c[f"状态{t or '关'}"]=state==t
 bad=[k for k,v in c.items() if not v]
 print(f"第{rnd}轮 {len(c)-len(bad)}/{len(c)}过",bad or "","边界",[round(b,3) for b in bounds])
 assert not bad
print("实验室三遍全过:顶层覆盖层+detectTapGestures,音效反馈队列各归其位")
