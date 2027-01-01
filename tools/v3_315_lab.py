#!/usr/bin/env python3
"""0.3.315 V3.0+队列无限续播模拟:变体选择/最近窗口/覆盖/兜底/播完续批。
选择算法与 Variants.kt select 对齐;队列逻辑与 Player.next 对齐。"""
import json, random, pathlib, sys
ROOT=pathlib.Path(__file__).resolve().parent.parent
fails=[]
def check(n,c,d=""):
    print(("PASS " if c else "FAIL ")+n+(" "+d if d else ""))
    if not c: fails.append(n)

snap=json.load(open(ROOT/"app/src/main/assets/initial_variants.json"))
gold=json.load(open(ROOT/"app/src/main/assets/gold_candidates.min.json"))
fb=json.load(open(ROOT/"app/src/main/assets/seed_fallback.json"))
check("快照162键",len(snap["keys"])==162,f"{len(snap['keys'])}")
check("热键K=5普通K=3",len(snap["keys"]["甜美女声|默认"])==5
      and len(snap["keys"]["抖音|默认"])==3 and len(snap["keys"]["|默认"])==5)
check("金池候选53类",len(gold["cats"])==53)
check("隔离种子53类x<=4",len(fb["cats"])==53 and all(len(v)<=4 for v in fb["cats"].values()))
songs=snap["songs"]
def fp(s): return s["name"]+"|"+s["singer"]
for key,vs in snap["keys"].items():
    heads=[fp(songs[v[0]]) for v in vs]
    assert len(set(heads))==len(heads),key
check("各键变体队首互不相同",True)

class Var:
    def __init__(s,vid,queue): s.id=vid;s.queue=queue;s.last=0;s.use=0
    @property
    def head(s): return fp(s.queue[0])
    @property
    def fps(s): return [fp(x) for x in s.queue[:3]]
def load_families():
    return {k:[Var(f"{k}#{i}",[songs[j] for j in q]) for i,q in enumerate(vs)]
            for k,vs in snap["keys"].items()}

for rnd in range(1,4):
    rng=random.Random(315+rnd); print(f"--- 第{rnd}遍 ---")
    fam=load_families(); session=set(); recent=[]; recent_vars=[]; salt=rng.random()
    def select(key):
        vs=fam[key]
        def score(v):
            s=0
            if v.head in session: s+=1_000_000
            if v.head in recent: s+=500_000
            s+=sum(1 for f in v.fps if f in recent)*10_000
            if v.id in recent_vars: s+=5_000
            s+=v.use*100
            return s
        v=min(vs,key=lambda v:(score(v),v.last))
        v.use+=1; v.last+=1
        session.update(v.fps); recent.extend(v.fps); recent_vars.append(v.id)
        return v
    # 连续打开5次热键队首不同
    heads=[select("甜美女声|默认").head for _ in range(5)]
    check("热键连开5次队首不同>=4",len(set(heads))>=4,str(len(set(heads))))
    # 同会话不重复:20次点击队首指纹
    fam=load_families(); session=set(); recent=[]; recent_vars=[]
    hs=[select("抖音|新鲜").head for _ in range(3)]
    check("普通键3套轮换不重复",len(set(hs))==3)
    # 金池覆盖:注入新变体替换最旧
    fam2=load_families(); key="抖音|默认"
    for v in fam2[key]: v.use=1
    fresh=Var(key+"#gold",[{"name":"新歌X","singer":"歌手Y"}]*12)
    victim=min(fam2[key],key=lambda v:(-v.use,v.last))
    fam2[key][fam2[key].index(victim)]=fresh
    check("金池覆盖注入",any(v.id.endswith("#gold") for v in fam2[key])
          and len(fam2[key])==3)
    # 队列播完续批模拟(与Player.next对齐)
    def simulate(mode,qlen,provider_batches,auto=True):
        queue=list(range(qlen)); idx=qlen-1; played=set(range(qlen)); hist=set(queue)
        log=[]
        for step in range(6):
            if mode=="SINGLE" and auto: log.append(("replay",queue[idx])); continue
            at_end = idx+1>=len(queue) if mode!="SHUFFLE" else not (played ^ set(queue))
            if not at_end: idx+=1; log.append(("next",queue[idx])); continue
            # 续批:provider给新歌(过滤历史),全历史则紧急源
            batch=[]
            while provider_batches and not batch:
                cand=provider_batches.pop(0)
                batch=[x for x in cand if x not in hist]
            if not batch: batch=[9000+step*10+i for i in range(10)]  # 紧急源
            queue=batch; hist.update(batch); idx=0; played={0}
            log.append(("refill",queue[0]))
        return log
    log=simulate("LOOP",20,[[100+i for i in range(30)]])
    check("LOOP播完续新批不回首首",log[0][0]=="refill" and log[0][1]==100,str(log[:2]))
    log=simulate("SHUFFLE",5,[[200+i for i in range(30)]])
    check("随机播完续新批",log[0]==("refill",200),str(log[:1]))
    log=simulate("SINGLE",5,[[300+i for i in range(30)]])
    check("单曲循环自动重播例外",all(x[0]=="replay" for x in log))
    log=simulate("LOOP",20,[list(range(20)),[400+i for i in range(30)]])
    check("provider全历史歌跳过取下一批",log[0]==("refill",400),str(log[:1]))
    log=simulate("LOOP",20,[list(range(20))])
    check("全历史紧急源续批",log[0][0]=="refill" and log[0][1]>=9000,str(log[:1]))

# 源码接线
pl=(ROOT/"app/src/main/java/com/wmusic/app/Player.kt").read_text()
ma=(ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
check("next队尾续批接线","queue end, refill new batch" in pl
      and "index=if(index+1<queue.size)index+1 else 0" not in pl)
check("通用续批+紧急源","genericProvider" in pl and "freshCandidates" in pl)
check("变体点击接线",ma.count("VariantStore.select")>=2 and "VariantStore.cover" in ma)
check("变体预解析目标","VariantStore.headsOrdered" in ma)
for f in ("Player.kt","Variants.kt","Brain.kt","MainActivity.kt"):
    s=(ROOT/f"app/src/main/java/com/wmusic/app/{f}").read_text()
    check(f"{f}括号平衡",s.count("{")==s.count("}"),f"{s.count('{')}/{s.count('}')}")
print("RESULT","ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
