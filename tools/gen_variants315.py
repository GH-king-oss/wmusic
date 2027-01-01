#!/usr/bin/env python3
"""V3.0 离线构建:初始变体快照+最小金池候选+隔离种子(源=first_tracks.json种子636首)。
快照:162键(53类x3模式+3纯模式),热键(主页4类)K=5,普通K=3;歌曲表去重+索引队列。
确定性种子 hash(key+variantId),变体队首互不相同。"""
import json, hashlib, random, pathlib
ROOT=pathlib.Path(__file__).resolve().parent.parent
cats=json.load(open(ROOT/"app/src/main/assets/first_tracks.json"))["cats"]
HOME4=["甜美女声","DJ/电音","浪漫情歌","深夜电台"]
NONMUSIC={"ASMR/音效素材","播客/有声内容","白噪音/环境音","儿歌亲子","胎教/孕产",
 "冥想/瑜伽/正念","助眠","戏曲/传统曲艺","音乐视频","搞笑/神曲/恶搞","纯人声/合唱",
 "乐器/翻奏","短视频二创形态","深夜电台"}
songs=[]; index={}
def idx(s):
    k=s["source"]+":"+s["id"]
    if k not in index: index[k]=len(songs); songs.append(s)
    return index[k]
def variant(pool,key,vid,n):
    seed=int(hashlib.md5(f"{key}#{vid}".encode()).hexdigest()[:12],16)
    rng=random.Random(seed)
    # 队首按vid取不同歌保证变体间队首不同,其余洗牌
    hp=[]; seen_h=set()
    for s in pool:
        if (s["name"],s["singer"]) not in seen_h: seen_h.add((s["name"],s["singer"])); hp.append(s)
    head=hp[vid%len(hp)] if hp else None
    p=[s for s in pool if s is not head]; rng.shuffle(p)
    if head is not None: p=[head]+p
    seen=set(); out=[]
    for s in p:
        w=(s["name"],s["singer"])
        if w in seen: continue
        seen.add(w); out.append(idx(s))
        if len(out)>=n: break
    return out
keys={}
for cat,l in cats.items():
    k=5 if cat in HOME4 else 3
    for mode in ("默认","熟悉","新鲜"):
        key=f"{cat}|{mode}"
        keys[key]=[variant(l,key,v,min(20,len(l))) for v in range(k)]
music=[s for c,l in cats.items() if c not in NONMUSIC for s in l]
for mode in ("默认","熟悉","新鲜"):
    key=f"|{mode}"
    keys[key]=[variant(music,key,v,30) for v in range(5)]
snap={"version":1,"scheme":"V3.0","songs":songs,"keys":keys}
gold={"version":1,"cats":cats}
fallback={"version":1,"cats":{c:l[:4] for c,l in cats.items()}}
for name,obj in [("initial_variants.json",snap),("gold_candidates.min.json",gold),
                 ("seed_fallback.json",fallback)]:
    p=ROOT/"app/src/main/assets"/name
    p.write_text(json.dumps(obj,ensure_ascii=False,separators=(",",":")))
    print(name,p.stat().st_size)
print("keys",len(keys),"songs",len(songs))
for key,vs in keys.items():
    heads=[songs[v[0]]["name"] for v in vs]
    assert len(set(heads))==len(heads),(key,heads)
print("variant heads distinct OK")
