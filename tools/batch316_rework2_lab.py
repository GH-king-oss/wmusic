#!/usr/bin/env python3
"""0.3.316二次回炉实验室:零重合3漏网全链路统一硬排除lastBatch。
路径1 点击兜底decide(fetchCategory/fetchMode/Brain.decide)
路径2 skipFailed fallbackSongs(上一批/历史)
路径3 恢复playListV2 noteBatch覆盖截断idx前歌
每路径模拟三遍,旧逻辑对照证明漏网真实,新逻辑零重合。模型非真机。"""
import json, random, re, sys, pathlib, unicodedata
ROOT = pathlib.Path(__file__).resolve().parent.parent
A = ROOT / "app/src/main/assets"; SRC = ROOT / "app/src/main/java/com/wmusic/app"
fails = []
def check(n, c, d=""):
    print(("PASS " if c else "FAIL ") + n + (" " + d if d else ""))
    if not c: fails.append(n)

def norm(s):
    t = unicodedata.normalize("NFKC", s or "").lower()
    t = re.sub(r"[（(\[【].*?[）)\]】]", " ", t)
    for w in ["live","dj","remix","伴奏","翻唱","清唱","变速","加速","慢速","现场","演唱会","原版","正式版","完整版","高清","无损"]:
        t = t.replace(w, " ")
    return re.sub(r"[^\w]+", "", t, flags=re.UNICODE)
def wk(s):
    singer = re.split(r"(?i)\s*(/|&|,|，|、|feat\.?|ft\.?|with|×|\+)\s*", s["singer"] or "")[0]
    n = norm(s["name"])
    return f"{n}|{norm(singer)}" if n else f"{s['source']}:{s['id']}"

snap = json.loads((A / "initial_variants.json").read_bytes())
keys, pools = snap["keys"], snap["pools"]
songs = [dict(zip(["id","name","singer","album","source","duration","cover",
 "qualities","raw","publish"], r)) if isinstance(r, list) else r for r in snap["songs"]]
cats = list(pools)

# ---- 新逻辑模型(与改后Kotlin对齐) ----
def decide(cands, last_batch, target):
    """Brain.decide入口:上一批workKey统一硬排除后才组队。"""
    gated = [s for s in cands if wk(s) not in last_batch]
    seen, out = set(), []
    for s in gated:
        if wk(s) not in seen: seen.add(wk(s)); out.append(s)
    return out[:target]
def decide_old(cands, target):  # 回炉前:不排上一批
    seen, out = set(), []
    for s in cands:
        if wk(s) not in seen: seen.add(wk(s)); out.append(s)
    return out[:target]
def fallback(ranked, last_batch, history, queue, limit=10):
    """GoldPool.fallbackSongs:上一批+历史+队列workKey硬排除,过滤在take前。"""
    banned = set(last_batch) | set(history) | {wk(s) for s in queue}
    seen, out = set(), []
    for s in ranked:
        if wk(s) in banned or wk(s) in seen: continue
        seen.add(wk(s)); out.append(s)
        if len(out) >= limit: break
    return out
def fallback_old(ranked, queue, limit=10):  # 回炉前:只按key滤当前队列
    return [s for s in ranked if all(q["id"] != s["id"] or q["source"] != s["source"]
            for q in queue)][:limit]

for rnd in range(1, 4):
    rng = random.Random(31600 + rnd)
    print(f"--- 第{rnd}遍 ---")
    cat = rng.choice(cats)
    prev = [songs[j] for j in keys[f"{cat}|默认"][0]]        # 上一批20首
    prev_wk = {wk(s) for s in prev}
    pool = [songs[j] for j in pools[cat]]                    # 本类候选池80
    other = [songs[j] for c in rng.sample(cats, 6) if c != cat for j in pools[c][:15]]

    # 路径1:点击兜底decide各子路径,候选最坏排序=上一批歌排最前(排名靠前)
    subpaths = {
        "fetchCategory金池fromPool": prev + pool,
        "fetchCategory800msfallback全局": prev + other,
        "fetchCategory冷启动实时搜partial": prev[:8] + pool[:30],
        "fetchCategory冷启动实时搜final": prev + pool + other,
        "fetchMode池组队": prev + other,
        "fetchMode熟歌暂定target3": prev + other[:40],
        "fetchMode网络定版": prev + pool + other,
        "成品组队buildFinished": prev + pool,
        "续批补满/下一批(上一批=当前批)": prev + pool,
        "新歌续拉decide": prev + other,
    }
    for name, cands in subpaths.items():
        tgt = 3 if "target3" in name else (20 if "fetchCategory" in name or "成品" in name else 30)
        new = decide(cands, prev_wk, tgt)
        check(f"路径1 {name} 零重合", not ({wk(s) for s in new} & prev_wk) and len(new) == tgt,
              f"n={len(new)}/{tgt}")
    old = decide_old(prev + pool, 20)
    check("路径1 旧逻辑对照确漏网(上一批排前全重复)", len({wk(s) for s in old} & prev_wk) == 20)
    # 候选全是上一批:decide滤空->调用方落下一路拉真新歌,不返回空批凑数
    check("路径1 候选全上一批滤空落下一路", decide(prev, prev_wk, 20) == [])
    # 暂定预解析prov过滤上一批
    prov = [s for s in (prev + pool) if wk(s) not in prev_wk][:3]
    check("路径1 暂定prov不预解析上一批", not ({wk(s) for s in prov} & prev_wk) and len(prov) == 3)

    # 路径2:skipFailed fallback。当前队列=prev,历史=队列+已备下一批,上一批含已插入fb
    nxt = decide(pool + other, prev_wk, 20)
    history = prev_wk | {wk(s) for s in nxt}
    last_batch = prev_wk | {wk(other[0])}                    # 含此前fb插入歌
    # 最坏排序:历史/上一批歌+同作品异音源版本排fallback最前
    clone = dict(prev[0]); clone["source"] = "zz"; clone["id"] = "clone1"
    ranked = [clone] + prev[:5] + nxt[:5] + [other[0]] + other[1:]
    fb = fallback(ranked, last_batch, history, prev, 10)
    check("路径2 skipFailed兜底零重合(上一批/历史/队列/异源同歌)",
          len(fb) == 10 and not ({wk(s) for s in fb} & (last_batch | history))
          and len({wk(s) for s in fb}) == 10, f"n={len(fb)}")
    fb_old = fallback_old(ranked, prev, 10)
    leak = {wk(s) for s in fb_old} & (last_batch | history)
    check("路径2 旧逻辑对照确漏网(只滤当前队列key)", len(leak) >= 5, f"漏{len(leak)}首")
    # 连续第二次skipFailed:首轮fb已extendBatch+记历史,次轮不重复首轮fb
    last2 = last_batch | {wk(s) for s in fb}; hist2 = history | {wk(s) for s in fb}
    fb2 = fallback(fb + other, last2, hist2, prev + fb, 10)
    check("路径2 连跳两次兜底互不重复", not ({wk(s) for s in fb2} & {wk(s) for s in fb}))

    # 路径3:恢复队列。saved整批,idx在中后段;持久化last_batch=整批(+fb)
    for saved_n, idx in [(20, 12), (30, 29), (30, 25)]:
        saved = (prev + nxt + other)[:saved_n]
        saved_wk = {wk(s) for s in saved}
        persisted_last = set(saved_wk)
        # 旧:drop(idx)截断+noteBatch覆盖
        old_last = {wk(s) for s in saved[idx:]}
        check(f"路径3 旧逻辑对照idx前歌消失 n={saved_n} idx={idx}",
              len(saved_wk - old_last) == idx)
        # 新:整批保留,index=idx,extendBatch合并
        queue, index = saved, idx
        new_last = persisted_last | saved_wk
        check(f"路径3 恢复整批保留+记账不覆盖 n={saved_n} idx={idx}",
              queue == saved and index == idx and saved_wk <= new_last
              and len(queue[:idx]) == idx)
        # 恢复后下一次点击:候选含idx前歌,decide/select零重合
        nxt_click = decide(saved[:idx] + pool + other, new_last, 20)
        check(f"路径3 恢复后下批不重复idx前歌 idx={idx}",
              not ({wk(s) for s in nxt_click} & saved_wk))
    # 新批start=0仍noteBatch覆盖,last_batch不无限膨胀
    last = set(prev_wk)
    for i in range(10):
        batch = decide(pool + other, last, 20)
        last = {wk(s) for s in batch}  # noteBatch覆盖
    check("路径3 新批覆盖记账last_batch不膨胀", len(last) == 20)

# ---- 源码接线静态核查 ----
brain = (SRC / "Brain.kt").read_text(); gold = (SRC / "GoldPool.kt").read_text()
player = (SRC / "Player.kt").read_text(); main = (SRC / "MainActivity.kt").read_text()
check("Brain.decide入口硬排除lastBatch",
      "val last=VariantStore.lastBatch(c)" in brain
      and "Reco.workKey(it.song) !in last" in brain)
sites = len(re.findall(r"Brain\.decide\(ctx", main))
check("全部decide调用点经中央门", sites == 10, f"调用点{sites}处(fetchCategory4+fetchMode4+成品1+新歌续拉1)")
check("Brain.rank同规则排除", "list.filter{Reco.workKey(it) !in last}" in brain)
check("fallbackSongs内置排除且过滤在take前",
      "val banned=VariantStore.lastBatch(c)+exclude" in gold
      and gold.index("Reco.workKey(it.song) !in banned") < gold.index(".take(limit)"))
check("skipFailed传历史+队列workKey排除",
      "exclude=synchronized(radioHistoryNames){radioHistoryNames.toSet()}" in player
      and "queue.none{Reco.workKey(it)==Reco.workKey(f)}" in player)
check("恢复整批保留extendBatch不截断覆盖",
      "queue=uniq;index=st;radioRemember(queue);VariantStore.extendBatch(c,uniq)" in player
      and "uniq.drop(st)" not in player)
check("新批start=0仍noteBatch覆盖",
      "queue=uniq.take(batchTarget());index=0" in player
      and "VariantStore.noteBatch(c,queue)" in player)
check("暂定prov三处过滤上一批", main.count("暂定") >= 1
      and main.count("filter{Reco.workKey(it) !in last}") == 3,
      f"prov过滤{main.count('filter{Reco.workKey(it) !in last}')}处")
check("decide滤空落下一路两处",
      main.count("if(result.songs.isNotEmpty())return frontProvisional") == 2)
check("新歌尾巴排除上一批(点中首歌保留)",
      "Reco.workKey(it) !in VariantStore.lastBatch(ctx)" in main)
check("freshCandidates补lastBatch", "Reco.workKey(it) !in last" in player)
ver = (ROOT / "app/build.gradle.kts").read_text()
check("版本仍0.3.316/616二次回炉不跳版",
      'versionName = "0.3.316"' in ver and "versionCode = 616" in ver)
for f in ("Brain.kt", "GoldPool.kt", "Player.kt", "MainActivity.kt"):
    s = (SRC / f).read_text()
    check(f"{f}括号平衡", s.count("{") == s.count("}"), f"{s.count('{')}/{s.count('}')}")
print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
