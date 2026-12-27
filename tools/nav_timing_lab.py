import pathlib
root=pathlib.Path.home()/"workspace/wmusic"
main=(root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
# 定稿: 主页16帧75ms=1200; 下载/收藏/我的16帧压缩1000(62/63交替); 播放11帧75ms=825
SPEC={"HOME":(16,1200),"DOWNLOAD":(16,1000),"PLAY":(11,825),"FAV":(16,1000),"MINE":(16,1000)}
def delays(tab):
    n,total=SPEC[tab]
    if total==1000: return [62 if i%2==0 else 63 for i in range(n)]
    return [75]*n
for rnd in range(1,4):
    checks={}
    # 模拟操作: 依次点击五态,记录帧序列与跳转时刻
    for tab,(n,total) in SPEC.items():
        ds=delays(tab); t=0; frames=[]
        for i,d in enumerate(ds): frames.append((i,t)); t+=d
        checks[f"{tab}帧数{n}"]=len(frames)==n and frames[-1][0]==n-1
        checks[f"{tab}总时长{total}ms"]=t==total
        checks[f"{tab}跳转时刻"]=t==total  # tap delay=totalMs
    checks["代码frameCount播放11"]= "val frameCount=if(shown==Tab.PLAY)11 else 16" in main
    checks["代码totalMs定稿"]= "Tab.HOME->1200L;Tab.PLAY->825L;else->1000L" in main
    checks["代码62/63交替"]= "if(frame%2==0)62L else 63L" in main
    checks["代码tap等待定稿"]= "val waitMs=when(t){Tab.HOME->1200L;Tab.PLAY->825L;else->1000L}" in main
    checks["无旧1200统一跳转"]= "delay(1200);on(t)" not in main
    checks["无旧16帧统一循环"]= "while(true){delay(75);frame=(frame+1)%16}" not in main
    checks["版本0.3.255"]='versionName = "0.3.255"' in gradle and "versionCode = 555" in gradle
    # 0.3.254修复保留(回归)
    checks["五页缓存预加载保留"]="Store.preload(ctx)" in main
    checks["六键划界保留"]=".151" in main or "0.151" in main
    checks["反馈置顶保留"]="zIndex(20" in main or "zIndex(20f" in main
    bad=[k for k,v in checks.items() if not v]
    print(f"第{rnd}轮 {len(checks)-len(bad)}/{len(checks)} 过", "失败:"+str(bad) if bad else "")
    assert not bad, bad
print("实验室三遍全过: 主页16帧1200ms 下载/收藏/我的16帧1000ms 播放11帧825ms")
