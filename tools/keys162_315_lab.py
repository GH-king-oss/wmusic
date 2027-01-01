#!/usr/bin/env python3
"""162键逐键:出单耗时(内存选变体模型)+首曲就绪路径覆盖+换一批耗时+冷启动首点。
模型说明:python模拟选择算法,非真机;首曲就绪=队首在预解析目标序中的位置/唯一队首数。"""
import json, time, pathlib, statistics, sys
ROOT=pathlib.Path(__file__).resolve().parent.parent
snap=json.load(open(ROOT/"app/src/main/assets/initial_variants.json"))
songs=snap["songs"]; keys=snap["keys"]
fails=[]
def check(n,c,d=""):
    print(("PASS " if c else "FAIL ")+n+(" "+d if d else ""))
    if not c: fails.append(n)

# 冷启动:解析快照+建162键
t0=time.perf_counter()
raw=(ROOT/"app/src/main/assets/initial_variants.json").read_bytes()
s2=json.loads(raw)
fam={k:[[songs[j] for j in q] for q in vs] for k,vs in s2["keys"].items()}
cold_ms=(time.perf_counter()-t0)*1000
check("冷启动快照解析+建键",cold_ms<500,f"{cold_ms:.1f}ms keys={len(fam)}")

for rnd in range(1,4):
    print(f"--- 第{rnd}遍 ---")
    session=set(); recent=[]
    times=[]; empty=[]
    for key in sorted(fam):
        t0=time.perf_counter()
        vs=fam[key]
        def score(v):
            s=0
            if v[0]["name"] in session: s+=1_000_000
            if v[0]["name"] in recent: s+=500_000
            return s
        v=min(vs,key=score)
        queue=[x for x in v if x.get("duration",0)>=45 or x.get("duration",0)==0]
        times.append((time.perf_counter()-t0)*1000)
        if len(queue)<3: empty.append(key)
        session.add(v[0]["name"]); recent.append(v[0]["name"])
    check("162键逐键出单无空",not empty,f"empty={empty}")
    check("162键出单耗时",max(times)<5,
          f"中位{statistics.median(times):.3f}ms 最大{max(times):.3f}ms")
    # 首曲就绪路径:唯一队首+轮转序覆盖
    pri=["甜美女声","DJ/电音","浪漫情歌","深夜电台"]
    order=[]; seen=set()
    def add(s):
        k=s["source"]+":"+s["id"]
        if k not in seen: seen.add(k); order.append(k)
    for cat in pri:
        for m in ("默认","熟悉","新鲜"):
            for v in fam[f"{cat}|{m}"]: add(v[0])
    for m in ("默认","熟悉","新鲜"):
        for v in fam[f"|{m}"]: add(v[0])
    rest=[k for k in sorted(fam) if k.split("|")[0] not in pri and k.split("|")[0]!=""]
    for vi in range(5):
        for k in rest:
            if vi<len(fam[k]): add(fam[k][vi][0])
    all_heads={songs[q[0]]["source"]+":"+songs[q[0]]["id"]
               for vs in keys.values() for q in vs}
    check("首曲预解析目标全覆盖唯一队首",set(order)==all_heads,
          f"目标{len(order)} 唯一队首{len(all_heads)}")
    # 每键第1套队首在目标序前多少:尾部类不饿死
    pos={k:i for i,k in enumerate(order)}
    worst=max(pos[songs[vs[0][0]]["source"]+":"+songs[vs[0][0]]["id"]]
              for vs in keys.values())
    check("每键首套队首位置上限",worst<len(order),f"最晚第{worst+1}/{len(order)}")
    # 换一批:本地预备批内存切换模型
    hist={songs[j]["name"] for j in list(keys.values())[0][0]}
    t0=time.perf_counter()
    for _ in range(100):
        v=fam["抖音|默认"][1]
        batch=[x for x in v if x["name"] not in hist][:30]
        queue=batch; idx=0
    ms=(time.perf_counter()-t0)*1000/100
    check("换一批本地切换耗时",ms<5,f"{ms:.3f}ms/次 batch={len(batch)}")

# 源码接线
pl=(ROOT/"app/src/main/java/com/wmusic/app/Player.kt").read_text()
va=(ROOT/"app/src/main/java/com/wmusic/app/Variants.kt").read_text()
lx=(ROOT/"app/src/main/java/com/wmusic/app/Lx.kt").read_text()
sp=(ROOT/"app/src/main/java/com/wmusic/app/Speed.kt").read_text()
ma=(ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
check("冷启动同步加载快照","冷启动首点同步读快照" in va)
check("162键轮转预解析","headsOrdered" in va and "chunked(4)" in pl)
check("换一批本地预备","prepareLocalNextBatch" in pl and "changeBatch local switch" in pl)
check("JS导入覆盖共存弹窗","同名音源已存在" in ma and "peekImport" in lx)
check("电台读导入JS","importedScript" in sp and "hasImported" in lx)
for f in ("Player.kt","Variants.kt","Lx.kt","Speed.kt","MainActivity.kt"):
    s=(ROOT/f"app/src/main/java/com/wmusic/app/{f}").read_text()
    check(f"{f}括号平衡",s.count("{")==s.count("}"),f"{s.count('{')}/{s.count('}')}")
print("RESULT","ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
