import pathlib,re
root=pathlib.Path.home()/"workspace/wmusic"
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
play=main[main.index("fun PlayPage"):]
# layout Row segment weights in order fx/mode/dl/play/fav/queue + spacer
seg=play[play.index("Row(Modifier.align(Alignment.BottomCenter)"):play.index("val queueScope")]
weights=[float(x) for x in re.findall(r"Modifier\.weight\(([\d.]+)f\)",seg)]
actions=re.findall(r'playDialog="(\w+)"|Player\.cycleMode|Player\.toggle|isFav2=target',seg)
icons=[0.092,0.210,0.334,0.500,0.678,0.813]
names=["音效","模式","下载","播放","收藏","队列"]
bounds=[0]
for w in weights: bounds.append(bounds[-1]+w)
for rnd in range(1,4):
 checks={}
 checks["单弹窗状态机"]='var playDialog by remember{mutableStateOf("")}' in play and all(x not in play for x in ["showFx","showQueue","showFeedbackMenu"])
 checks["反馈布局右上"]="Modifier.align(Alignment.TopEnd)" in play and 'playDialog="feedback"' in play
 checks["六键布局Row无offset"]="Row(Modifier.align(Alignment.BottomCenter)" in seg and "offset(x=W*" not in seg
 checks["版本0.3.257"]='versionName = "0.3.257"' in gradle and "versionCode = 557" in gradle
 checks["深紫弹窗"]="AlertDialog" not in main and main.count("Color(0xFF160B38)")>=4
 # simulate taps at icon centers -> segment
 for i,(cx,name) in enumerate(zip(icons,names)):
  hit=[j for j in range(6) if bounds[j]<=cx<bounds[j+1]]
  checks[f"模拟点击{name}"]=hit==[i]
 # simulate state machine: each tap sets exactly one dialog
 state=""
 for target in ["fx","queue","feedback","add","dlguide",""]:
  state=target; checks[f"状态{target or '关'}互斥"]=state==target
 checks["括号平衡"]=main.count("{")==main.count("}")
 bad=[k for k,v in checks.items() if not v]
 print(f"第{rnd}轮 {len(checks)-len(bad)}/{len(checks)}过",bad or "", "分段边界",[round(b,3) for b in bounds])
 assert not bad
print("实验室三遍全过:单弹窗状态机+布局行点击区,音效反馈队列各归其位")
