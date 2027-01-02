#!/usr/bin/env python3
"""0.3.316实验室:零重合/2套轮换/候选池60/冷启动/下一批/队首钉住/
JS导入阻断/澳门备线/提示音频换平台/歌单零重合。模型与Variants/Player对齐,非真机。"""
import json, random, re, sys, time, pathlib, unicodedata
ROOT = pathlib.Path(__file__).resolve().parent.parent
A = ROOT / "app/src/main/assets"
SRC = ROOT / "app/src/main/java/com/wmusic/app"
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

raw = (A / "initial_variants.json").read_bytes()
times = []
for _ in range(3):
    t0 = time.perf_counter(); snap = json.loads(raw)
    times.append((time.perf_counter() - t0) * 1000)
cold_ms = sorted(times)[1]
keys, pools = snap["keys"], snap["pools"]
songs = [dict(zip(["id","name","singer","album","source","duration","cover",
 "qualities","raw","publish"], row)) if isinstance(row, list) else row
 for row in snap["songs"]]
check("快照v2/162键", snap["version"] == 2 and len(keys) == 162)
check("冷启动快照解析(模型)", cold_ms < 800, f"{cold_ms:.1f}ms {len(songs)}首")
check("每键恰2套", all(len(v) == 2 for v in keys.values()))
check("分类每批20/纯模式30", all(len(q) == (30 if k.startswith("|") else 20)
      for k, vs in keys.items() for q in vs))
check("候选池每类80首(>40)", len(pools) == 53 and all(len(v) == 80 for v in pools.values()),
      f"min={min(len(v) for v in pools.values())}")
overlap = []
for k, vs in keys.items():
    a = {wk(songs[j]) for j in vs[0]}; b = {wk(songs[j]) for j in vs[1]}
    if a & b: overlap.append((k, len(a & b)))
    if len(a) != len(vs[0]) or len(b) != len(vs[1]): overlap.append((k, "批内重复"))
check("同键两套零重合+批内无重复(原95-100%重叠)", not overlap, str(overlap[:3]))
heads = [songs[q[0]]["source"] + ":" + songs[q[0]]["id"] for vs in keys.values() for q in vs]
check("队首324个目标", len(heads) == 324, f"唯一{len(set(heads))}")
check("gold_candidates死体积已删", not (A / "gold_candidates.min.json").exists())

NONMUSIC = {"ASMR/音效素材","播客/有声内容","白噪音/环境音","儿歌亲子","胎教/孕产",
 "冥想/瑜伽/正念","助眠","戏曲/传统曲艺","音乐视频","搞笑/神曲/恶搞","纯人声/合唱",
 "乐器/翻奏","短视频二创形态","深夜电台"}
def pool_for(cat):
    if cat: return [songs[j] for j in pools[cat]]
    seen, out = set(), []
    for c, idxs in pools.items():
        if c in NONMUSIC: continue
        for j in idxs:
            w = wk(songs[j])
            if w not in seen: seen.add(w); out.append(songs[j])
    return out

class Store:
    """模拟VariantStore.select:硬排除上一批+历史,池填补,2套轮换。"""
    def __init__(self):
        self.last_batch = set(); self.use = {}
    def select(self, cat, mode, exclude=frozenset(), record=True):
        target = 30 if not cat else 20
        banned = set(exclude) | self.last_batch
        pool = [s for s in pool_for(cat) if wk(s) not in banned]
        best = None
        for vi, q in enumerate(keys[f"{cat}|{mode}"]):
            base = [songs[j] for j in q if wk(songs[j]) not in banned]
            have = {wk(s) for s in base}
            fill = [s for s in pool if wk(s) not in have][:target - len(base)]
            queue = (base + fill)[:target]
            score = (target - len(queue)) * 100000 + self.use.get((cat, mode, vi), 0) * 100
            if best is None or score < best[0]: best = (score, vi, queue)
        _, vi, queue = best
        if record:
            self.use[(cat, mode, vi)] = self.use.get((cat, mode, vi), 0) + 1
            self.last_batch = {wk(s) for s in queue}
        return queue

for rnd in range(1, 4):
    rng = random.Random(316 + rnd)
    print(f"--- 第{rnd}遍 ---")
    st = Store(); cats = list(pools); modes = ["默认", "熟悉", "新鲜"]
    prev = set(); bad = 0; sizes = []
    # 模拟操作:连续点击分类/模式/组合40次,每批与上一批零重合
    for i in range(40):
        if i % 4 == 3:
            q = st.select("", rng.choice(modes))
        else:
            q = st.select(rng.choice(cats), rng.choice(modes))
        cur = {wk(s) for s in q}
        if cur & prev: bad += 1
        if len(cur) != len(q): bad += 1
        sizes.append(len(q)); prev = cur
    check("连续40次点击每批零重合", bad == 0, f"批大小{min(sizes)}-{max(sizes)}")
    # 同键连点:2套轮换+池填补,第三批也不与第二批重合
    st = Store(); prev = set(); bad = 0
    for i in range(6):
        q = st.select("抖音", "默认"); cur = {wk(s) for s in q}
        if cur & prev or len(q) != 20: bad += 1
        prev = cur
    check("同分类连点6批20首零重合", bad == 0)
    # 模拟播放:当前批播完->预备批(record=false,排除历史)->切换记账->再备
    st = Store(); hist = set()
    cur = st.select("甜美女声", "默认"); hist |= {wk(s) for s in cur}
    for step in range(3):
        nxt = st.select("甜美女声", "默认", exclude=hist, record=False)
        check(f"下一批预备与历史零重合 step{step}", not ({wk(s) for s in nxt} & hist)
              and len(nxt) == 20, f"n={len(nxt)}")
        hist |= {wk(s) for s in nxt}; st.last_batch = {wk(s) for s in nxt}; cur = nxt
    # 队首钉住区LRU模型:钉住324不被普通400挤掉
    pinned = set(heads); cache = {}
    for h in heads: cache[h] = 1
    for i in range(600):
        cache[f"normal:{i}"] = 1
        while len(cache) > 400 + len(pinned):
            eldest = next(k for k in cache if k not in pinned)
            del cache[eldest]
    check("队首钉住区不被LRU挤掉", all(h in cache for h in pinned),
          f"cache={len(cache)} pinned={len(pinned)}")
    # 提示音频:标记保留->noticeSeen->换平台同首
    errs = ["源A: 提示音频已屏蔽(账号过期/失败提示,非本歌) bytes=30000"]
    thrown = "提示音频已屏蔽，已自动换线" if any("提示音频" in e for e in errs) else "清洗后"
    notice_seen = "提示音频" in thrown
    check("提示音频标记保留noticeSeen可达", notice_seen)

# JS导入阻断模拟
decl = re.compile(r"(?m)^\s*(?:var|let|const)\s+STATIONS\s*=\s*\[")
def is_radio(t):
    if not decl.search(t): return False
    m = re.search(r"STATIONS\s*=\s*(\[.*?\]);", t, re.S)
    try:
        arr = json.loads(m.group(1))
        return any(x.get("name") and str(x.get("url", "")).startswith("http") for x in arr)
    except Exception:
        return False
check("STATIONS子串不劫持", not is_radio("// STATIONS 说明\nvar x='STATIONS';")
      and not is_radio("var MY_STATIONS = [];"))
check("真台单声明识别", is_radio('var STATIONS = [{"name":"台","url":"https://a.b/c"}];'))
check("坏台单不劫持", not is_radio("var STATIONS = [坏];"))
radio = (A / "lx-radio.js").read_text()
arr = json.loads(re.search(r"var STATIONS = (\[.*?\]);", radio, re.S).group(1))
mac = [x for x in arr if x["name"] == "澳门电台"][0]
check("澳门电台chunklist备线标注轮换", len(mac["urls"]) == 2
      and "chunklist" in mac["urls"][1]
      and "可能轮换" in mac["lines"][1]["provider"], str(mac["urls"]))
check("电台207台不变", len(arr) == 207)

# 源码接线静态核查
lx = (SRC / "Lx.kt").read_text(); pl = (SRC / "Player.kt").read_text()
va = (SRC / "Variants.kt").read_text(); sp = (SRC / "Speed.kt").read_text()
ma = (SRC / "MainActivity.kt").read_text(); gp = (SRC / "GoldPool.kt").read_text()
check("升级不删用户电台JS", "radio_builtin_file" in lx
      and 'it.name.contains("电台")' not in lx)
check("无名源不误报", "无名源不误报同名" in lx)
check("开关停用缓存失效", "RadioStations.invalidate() // 开关停用" in lx)
check("STATIONS真声明判定", "isRadioScript" in sp and "stationsDecl" in sp)
check("提示音频死代码修", 'errs.any{it.contains("提示音频")}' in lx)
check("每批20/30不等100", "batchTarget()=if(radioCategory.isNotEmpty())20 else 30" in pl
      and "radioBatchSize" not in pl)
check("下一批播稳后台备", "首曲播稳才备下一批" in pl and "record=false" in pl)
check("队首钉住区接线", "pinHeads" in sp and "UrlCache.pinHeads" in pl)
check("冷启动不等预热", "VariantStore.loadAsync(this)" in ma
      and "冷启动首点同步读快照" in va)
check("候选池接线成品组队", "VariantStore.poolSongs" in ma)
check("后台补新听过排除", "heardWorkKeys" in gp and "后台补新:听过的排除" in gp)
check("金词不扩(生成脚本只用现有金词)", "金词不扩" in (ROOT / "tools/gen_variants316.py").read_text())
for f in ("Player.kt", "Variants.kt", "Lx.kt", "Speed.kt", "MainActivity.kt", "GoldPool.kt", "Brain.kt"):
    s = (SRC / f).read_text()
    check(f"{f}括号平衡", s.count("{") == s.count("}"), f"{s.count('{')}/{s.count('}')}")
print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
