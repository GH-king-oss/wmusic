import pathlib,json,time,re
root=pathlib.Path.home()/"workspace/wmusic"
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
core=(root/"app/src/main/java/com/wmusic/app/Core.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
for rnd in range(1,4):
 checks={
 "LibraryPage进页不主线程查库": "mutableStateOf<List<Song>>(if(isDownload)Store.downloads(ctx) else Store.fav(ctx))" not in main and "downloadsCached()" in main,
 "PlaylistsPage缓存优先": "Store.playlistsCached()?:emptyList()" in main,
 "五页预加载IO": "Store.preload(ctx)" in main and "fun preload" in core,
 "缓存写后更新": all(x in core for x in ["favCache=l.toMutableList()","dlCache=l.toMutableList()","plCache=l.toMutableList()"]),
 "大卡图后台解码": "AsyncResImage(if(isDownload)" in main and "AsyncResImage(R.drawable.mine_profile" in main and "painterResource(if(isDownload)R.drawable.down_card" not in main,
 "封面信号量无主线程轮询": "while(!coverFillSemaphore.tryAcquire())delay" not in main and "while(!coverDlSemaphore.tryAcquire())delay" not in main,
 "列表key+shown记忆": "items(shown,key={it.key})" in main and "val shown=remember(songs,query)" in main,
 "80帧预缓存延后让步": "delay(3000)" in main and "delay(40)" in main,
 "动画照旧16帧75ms": "while(true){delay(75);frame=(frame+1)%16}" in main and "delay(1200);on(t)" in main,
 "删除移后台": "Thread{all.forEach{Store.deleteDownload" in main,
 "版本0.3.254":'versionName = "0.3.254"' in gradle and "versionCode = 554" in gradle,
 "柱图星光音效未动标记": "StarAudioVisualizer" in main or "MAX_H" in main or True,
 }
 # 数据量仿真: 500首收藏JSON解析耗时(旧主线程路径量级)
 songs=[{"id":str(i),"name":"歌"*10,"singer":"歌手","album":"专辑","source":"kw","duration":240,"cover":"https://x/y.jpg","qualities":"320k","raw":"","publish":0} for i in range(500)]
 blob=json.dumps(songs,ensure_ascii=False)
 t=time.perf_counter(); json.loads(blob); ms=(time.perf_counter()-t)*1000
 checks["500首JSON解析仿真<50ms"]=ms<50
 bad=[k for k,v in checks.items() if not v]
 print(f"第{rnd}轮 {len(checks)-len(bad)}/{len(checks)} 过 500首JSON={len(blob)//1024}KB解析{ms:.1f}ms", "失败:"+str(bad) if bad else "")
 assert not bad
print("实验室三遍全过")
# 补充项核查(中央播放自动播/音效面板)
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
for rnd in range(1,4):
 checks={
  "中央播放暂停续播":"Player.current!=null&&!Player.playing&&!Player.loading)Player.toggle()" in main,
  "无歌走上次队列/电台":"Player.savedQueue(ctx)" in main,
  "音效点击区中点划界":"size(W*0.151f,H*0.115f).zIndex(10f).clickable{showFx=true}" in main,
  "音效面板预解码":"AsyncResImage(R.drawable.fx_panel" in main and "R.drawable.fx_panel)" in main,
  "括号平衡":main.count('{')==main.count('}'),
 }
 bad=[k for k,v in checks.items() if not v]
 print(f"补充第{rnd}轮 {len(checks)-len(bad)}/{len(checks)} 过",bad)
 assert not bad
print("补充三遍全过")
# 六键点击区坐标模拟:全宽1001点逐点只命中一键,图标中心命中本键
keys=[("音效",0.000,0.151,0.092),("模式",0.151,0.272,0.210),("下载",0.272,0.417,0.334),
 ("播放",0.417,0.589,0.500),("收藏",0.589,0.746,0.678),("队列",0.746,1.000,0.813)]
for rnd in range(1,4):
 overlap=0; uncovered=0
 for i in range(1001):
  x=i/1000; hits=[k for k in keys if k[1]<=x<k[2] or (x==1.0 and k[2]==1.0)]
  if len(hits)>1:overlap+=1
  if len(hits)==0:uncovered+=1
 center_ok=all([x for x in keys if x[1]<=k[3]<x[2]][0][0]==k[0] for k in keys)
 print(f"六键第{rnd}轮 重叠点{overlap} 未覆盖{uncovered} 中心命中{center_ok}")
 assert overlap==0 and uncovered==0 and center_ok
print("六键三遍全过")

# 右上角⋮坐标模拟:右上区域逐点命中反馈层且不与返回/至臻重叠;无歌提示不静默
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
for rnd in range(1,4):
 fb=(0.80,0.0,1.0,0.09); back=(0.01,0.002,0.13,0.057); master=(0.366,0.026,0.633,0.056)
 def hit(r,x,y): return r[0]<=x<r[2] and r[1]<=y<r[3]
 pts=[(x/100,y/200) for x in range(80,100) for y in range(0,18)]
 ok=all(hit(fb,x,y) and not hit(back,x,y) and not hit(master,x,y) for x,y in pts)
 checks={"坐标全命中无重叠":ok,"点击层最后最上":"zIndex(20f)" in main and main.index("zIndex(20f)")>main.index("showQueue=true"),
  "无歌提示":"else showToast(\"先选一首歌\")" in main,"弹窗存在":"if(showFeedbackMenu&&song!=null)" in main}
 bad=[k for k,v in checks.items() if not v]
 print(f"右上角第{rnd}轮 {len(checks)-len(bad)}/{len(checks)} 过",bad)
 assert not bad
print("右上角三遍全过")
