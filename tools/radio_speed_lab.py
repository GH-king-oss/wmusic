# 选歌秒出实验室:模拟parallel竞速(旧need220/260预算9000 vs 新够量即播),真实线程时序
import threading,time,pathlib,re,sys
def parallel(lat_counts,budget,need,fast_need=None,fast_ms=1000):
    # lat_counts: [(latency_ms, distinct_count)]
    done=[];lock=threading.Lock();t0=time.time()
    def run(lat,cnt):
        time.sleep(lat/10000)
        with lock: done.append(cnt)
    ts=[threading.Thread(target=run,args=x,daemon=True) for x in lat_counts]
    [t.start() for t in ts]
    while True:
        el=(time.time()-t0)*10000
        with lock: d=len(done);distinct=sum(done)
        if distinct>=need: break
        if fast_need and d>=1 and distinct>=fast_need and el>=fast_ms: break
        if d>=len(ts) or el>=budget: break
        time.sleep(0.02)
    return round((time.time()-t0)*10000),distinct
scenarios={
 "分类典型(5路,1路慢)":[(600,30),(900,28),(1400,26),(2500,24),(8000,20)],
 "分类全慢":[(2000,30),(2600,28),(3200,26),(4000,24),(5000,20)],
 "模式典型(10路)":[(500,40),(700,35),(900,30),(1200,28),(1800,25),(2500,22),(3500,20),(5000,18),(6000,15),(8000,12)],
 "首路即够":[(400,50),(3000,30),(4000,30)],
 "全失败":[(5000,0),(5000,0),(5000,0)],
}
for rnd in range(1,4):
    ok=0;total=0
    for name,sc in scenarios.items():
        is_mode=name.startswith("模式")
        old=parallel(sc,9000,260 if is_mode else 220)
        new=parallel(sc,5000 if is_mode else 4500,120 if is_mode else 90,48 if is_mode else 36)
        print(f"轮{rnd} {name}: 旧{old[0]}ms/{old[1]}首 新{new[0]}ms/{new[1]}首")
        total+=1; ok+= 1 if new[0]<=old[0] else 0
    src=(pathlib.Path.home()/"workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
    checks=[("fastNeed=36" in src),("fastNeed=48" in src),("fun prewarm()" in src),
            ("parallel(tasks,4500,90" in src),("parallel(tasks,5000,120" in src),
            ("9000,220" not in src and "9000,260" not in src),
            (src.count("{")==src.count("}"))]
    print(f"轮{rnd} 静态检查 {sum(checks)}/{len(checks)} 模拟 {ok}/{total}")
    assert all(checks) and ok==total
print("LAB PASS 3轮")
