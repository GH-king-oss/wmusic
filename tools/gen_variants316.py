#!/usr/bin/env python3
"""0.3.316 离线构建:候选池每类扩到60首(只用现有金词,不扩词)+每键2套零重合。
源:GoldPool每二级金词前2词(锚点/风格)搜四平台;薄类再用其余金词补。
快照v2:162键(53类x3模式+3纯模式)每键恰2套,分类每套20首/纯模式每套30首,
同键两套workKey零重合;pools=每类候选池索引(运行时填补/排除上一批用)。
gold_candidates.min.json删除(死体积,候选池已并入快照pools并接线)。"""
import json, hashlib, random, re, sys, pathlib, unicodedata
from concurrent.futures import ThreadPoolExecutor, as_completed
sys.path.insert(0, str(pathlib.Path(__file__).parent))
import gen_first_tracks as G

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"
NONMUSIC = {"ASMR/音效素材","播客/有声内容","白噪音/环境音","儿歌亲子","胎教/孕产",
 "冥想/瑜伽/正念","助眠","戏曲/传统曲艺","音乐视频","搞笑/神曲/恶搞","纯人声/合唱",
 "乐器/翻奏","短视频二创形态","深夜电台"}
POOL_TARGET = 80

def norm(s):
    t = unicodedata.normalize("NFKC", s or "").lower()
    t = re.sub(r"[（(\[【].*?[）)\]】]", " ", t)
    for w in ["live","dj","remix","伴奏","翻唱","清唱","变速","加速","慢速","现场","演唱会","原版","正式版","完整版","高清","无损"]:
        t = t.replace(w, " ")
    return re.sub(r"[^\w]+", "", t, flags=re.UNICODE)

def work_key(s):
    singer = re.split(r"(?i)\s*(/|&|,|，|、|feat\.?|ft\.?|with|×|\+)\s*", s["singer"] or "")[0]
    n = norm(s["name"])
    return f"{n}|{norm(singer)}" if n else f"{s['source']}:{s['id']}"

def fetch(cat, subs, word_slots):
    keys = []
    for sub, _pri in subs:
        ws = G.words(cat, sub)
        for i in word_slots:
            if i < len(ws):
                keys.append(ws[i])
    keys = list(dict.fromkeys(keys))
    scored = {}
    with ThreadPoolExecutor(max_workers=16) as ex:
        futs = {ex.submit(fn, k): k for k in keys for fn in G.SEARCHERS}
        for f in as_completed(futs):
            try:
                part = f.result()
            except Exception:
                continue
            for r, s in enumerate(G.strict(cat, part)):
                if not s["name"] or not s["id"]:
                    continue
                if cat not in G.LONG_OK and 1 <= s["duration"] <= 59:
                    continue
                if cat not in G.LONG_OK and s["duration"] > 900:
                    continue
                if re.search(r"试听|片段|铃声", s["name"]):
                    continue
                k = (s["source"], s["id"])
                v = G.score(cat, s, r)
                if k not in scored or v > scored[k][0]:
                    scored[k] = (v, s)
    return scored

def pick(cat, scored, target=POOL_TARGET):
    ranked = sorted(scored.values(), key=lambda x: -x[0])
    by_src = {}
    for v, s in ranked:
        by_src.setdefault(s["source"], []).append((v, s))
    order = sorted(by_src, key=lambda src: -by_src[src][0][0]) if by_src else []
    picked, used_work, singer_n = [], set(), {}
    # 两轮:先歌手上限3保多样,不足再放宽到6
    for cap in (3, 6, 99):
        while len(picked) < target:
            progressed = False
            for src in order:
                if len(picked) >= target:
                    break
                lst = by_src[src]
                i = 0
                while i < len(lst):
                    v, s = lst[i]
                    w = work_key(s)
                    if w in used_work or singer_n.get(s["singer"], 0) >= cap:
                        i += 1
                        continue
                    lst.pop(i)
                    used_work.add(w)
                    singer_n[s["singer"]] = singer_n.get(s["singer"], 0) + 1
                    picked.append(s)
                    progressed = True
                    break
            if not progressed:
                break
        if len(picked) >= target:
            break
    return picked

def main():
    pools = {}
    with ThreadPoolExecutor(max_workers=6) as ex:
        futs = {ex.submit(fetch, cat, subs, (0, 1)): (cat, subs) for cat, subs in G.cats}
        for f in as_completed(futs):
            cat, subs = futs[f]
            scored = f.result()
            picked = pick(cat, scored)
            pools[cat] = (picked, scored, subs)
            print(f"{cat}: pool={len(picked)} cand={len(scored)}")
    # 薄类(<48)用其余金词槽位补搜,金词不扩
    for cat, (picked, scored, subs) in list(pools.items()):
        if len(picked) >= 64:
            continue
        more = fetch(cat, subs, (2, 3, 4))
        for k, v in more.items():
            if k not in scored or v[0] > scored[k][0]:
                scored[k] = v
        picked = pick(cat, scored)
        pools[cat] = (picked, scored, subs)
        print(f"{cat}: thin refill pool={len(picked)}")
    thin = {c: len(p[0]) for c, p in pools.items() if len(p[0]) <= 40}
    assert not thin, f"候选池未过40: {thin}"

    songs, index = [], {}
    def idx(s):
        k = s["source"] + ":" + s["id"]
        if k not in index:
            index[k] = len(songs)
            songs.append(s)
        return index[k]

    def arrange_head(queue):
        # 队首+备选2首优先不同音源,其余顺序不变
        if len(queue) < 3:
            return queue
        head = queue[0]
        backups = []
        for s in queue[1:]:
            if len(backups) >= 2:
                break
            if s["source"] != head["source"] and all(b["source"] != s["source"] for b in backups):
                backups.append(s)
        rest = [s for s in queue[1:] if s not in backups]
        return [head] + backups + rest

    def two_sets(pool, key, n):
        seed = int(hashlib.md5(key.encode()).hexdigest()[:12], 16)
        rng = random.Random(seed)
        order = pool[:]
        rng.shuffle(order)
        # 按质量分层:前半高分与后半交错分两套,两套质量接近且零重合
        a, b = [], []
        for i, s in enumerate(order):
            (a if i % 2 == 0 else b).append(s)
        sets = []
        for part in (a, b):
            q = arrange_head(part[:n])
            assert len(q) == n, (key, len(q))
            sets.append([idx(s) for s in q])
        wa = {work_key(songs[j]) for j in sets[0]}
        wb = {work_key(songs[j]) for j in sets[1]}
        assert not (wa & wb), (key, wa & wb)
        return sets

    keys, pool_idx = {}, {}
    for cat, _subs in G.cats:
        pool = pools[cat][0]
        pool_idx[cat] = [idx(s) for s in pool]
        for mode in ("默认", "熟悉", "新鲜"):
            keys[f"{cat}|{mode}"] = two_sets(pool, f"{cat}|{mode}", 20)
    music, seen = [], set()
    for cat, _subs in G.cats:
        if cat in NONMUSIC:
            continue
        for s in pools[cat][0]:
            w = work_key(s)
            if w not in seen:
                seen.add(w)
                music.append(s)
    for mode in ("默认", "熟悉", "新鲜"):
        keys[f"|{mode}"] = two_sets(music, f"|{mode}", 30)
    assert len(keys) == 162
    # 歌曲表数组紧凑编码(冷启动解析快):[id,name,singer,album,source,duration,cover,qualities,raw,publish]
    compact = [[x["id"], x["name"], x["singer"], x["album"], x["source"],
                x["duration"], "", "", x["raw"], x["publish"]]  # cover/qualities不进快照
               for x in songs]
    snap = {"version": 2, "scheme": "V3.2-316", "songs": compact, "pools": pool_idx, "keys": keys}
    p = ASSETS / "initial_variants.json"
    p.write_text(json.dumps(snap, ensure_ascii=False, separators=(",", ":")))
    print("snapshot", p.stat().st_size, "songs", len(songs), "keys", len(keys))
    print("pool sizes", {c: len(v) for c, v in pool_idx.items() if len(v) < 60})
    dead = ASSETS / "gold_candidates.min.json"
    if dead.exists():
        dead.unlink()
        print("deleted dead gold_candidates.min.json")

if __name__ == "__main__":
    main()
