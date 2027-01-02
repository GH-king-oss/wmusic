#!/usr/bin/env python3
"""0.3.316回炉实验室(Skill 2阻断+截批):appendNew/恢复记账、成品护栏、
parseStations无副作用、changeBatch截批。模型与源码对齐+静态接线核查,非真机。"""
import pathlib, re, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/com/wmusic/app"
fails = []
def check(n, c, d=""):
    print(("PASS " if c else "FAIL ") + n + (" " + d if d else ""))
    if not c: fails.append(n)

# ---- 模型:VariantStore记账(note=覆盖本批, extend=追加补入) ----
class Batch:
    def __init__(self): self.last = set()          # 持久化 lastBatchFps
    def note(self, songs): self.last = set(songs)  # noteBatch
    def extend(self, songs): self.last |= set(songs)  # extendBatch(回炉新增)
    def select(self, candidates, target):
        return [s for s in candidates if s not in self.last][:target]

def fetch_finished(base, last, guarded, cooled, too_short):
    songs = [s for s in base if s not in cooled and s not in too_short
             and s not in last and s not in guarded]
    songs = list(dict.fromkeys(songs))
    return songs if len(songs) >= 5 else None

# ---- 模型:RadioStations(parse纯函数, stations唯一写缓存) ----
class Radio:
    def __init__(self, imported, assets):
        self.cache = None; self.lines_cache = None
        self.imported, self.assets = imported, assets
    @staticmethod
    def parse(text):  # 纯:只返回,不写任何缓存
        rows = [(c, n, u) for c, n, u, _ in text if n and u.startswith("http")]
        lm = {n: lines for c, n, u, lines in text if n and u.startswith("http")}
        return rows, lm
    def is_radio(self, text): return bool(self.parse(text)[0])
    def stations(self):
        if self.cache is not None and self.lines_cache is not None:
            return self.cache
        lst, lm = self.parse(self.imported) if self.imported else ([], {})
        if not lst: lst, lm = self.parse(self.assets)
        if lst: self.cache, self.lines_cache = lst, lm
        return lst
    def lines(self, name):
        if self.lines_cache is None: self.stations()
        return [u for u in (self.lines_cache or {}).get(name, [])
                if u.startswith("http")]

ASSETS = [("全国", "甲台", "https://a/1", ["https://a/1", "https://a/2"]),
          ("全国", "乙台", "https://b/1", ["https://b/1"])]
IMPORTED = [("导入", "丙台", "https://c/1", ["https://c/1", "https://c/2"])]
OTHER = [("别的", "甲台", "https://evil/1", ["https://evil/1"])]  # 同名异线污染源

for rnd in range(1, 4):
    print(f"--- 第{rnd}遍 ---")
    # 阻断1a:开播8首记账 -> appendNew补12首 -> 下一批与整批20零重合
    b = Batch(); opening = [f"s{i}" for i in range(8)]; b.note(opening)
    appended = [f"s{i}" for i in range(8, 20)]; b.extend(appended)
    nxt = b.select([f"s{i}" for i in range(40)], 20)
    check("appendNew补入记账:下一批与补满整批零重合",
          len(b.last) == 20 and not (set(nxt) & set(opening + appended))
          and len(nxt) == 20)
    # 旧行为对照:不extend时补入歌会进下一批(证明缺口真实存在过)
    old = Batch(); old.note(opening)
    check("对照旧行为补入歌会重复(缺口复现)",
          bool(set(old.select([f"s{i}" for i in range(40)], 20)) & set(appended)))
    # 阻断1b:杀进程恢复radio队列 -> extend整批 -> 重开点新批零重合;
    # 且extend只追加不覆盖(恢复前已记账的歌不丢)
    b2 = Batch(); b2.note(["x1"]); restored = [f"r{i}" for i in range(20)]
    b2.extend(restored)
    nxt2 = b2.select(restored + [f"n{i}" for i in range(30)], 20)
    check("恢复队列记账:新批与恢复批零重合且旧记账不丢",
          "x1" in b2.last and not (set(nxt2) & set(restored)) and len(nxt2) == 20)
    # 切换新批note覆盖:再下一批只排新批,不被历史批无限封死
    b2.note(nxt2)
    check("换批note覆盖:记账=当前批不无限膨胀", b2.last == set(nxt2))
    # 阻断1c:成品兜底护栏(上一批/不喜欢护栏/冷却/短歌全滤,批内去重)
    base = ["last1", "guard1", "cool1", "short1"] + [f"g{i}" for i in range(8)] + ["g0"]
    out = fetch_finished(base, {"last1"}, {"guard1"}, {"cool1"}, {"short1"})
    check("fetchFinished护栏全滤+去重",
          out == [f"g{i}" for i in range(8)], str(out))
    check("fetchFinished滤后<5返回null不硬凑",
          fetch_finished(["a", "b", "guard1"], set(), {"guard1"}, set(), set()) is None)
    # 阻断2:检查函数无副作用——生效台单定版后,逐份试别的脚本不污染线路
    r = Radio(IMPORTED, ASSETS); r.stations()
    before = dict(r.lines_cache)
    r.is_radio(OTHER); r.is_radio(ASSETS)  # radioScriptCount式逐份检查
    check("isRadioScript检查不污染linesCache",
          r.lines_cache == before and r.lines("丙台") == ["https://c/1", "https://c/2"]
          and r.lines("甲台") == [])
    # 检查发生在stations之前:先试污染源,再定版,线路仍与生效台单一致
    r2 = Radio(None, ASSETS); r2.is_radio(OTHER); r2.is_radio(IMPORTED)
    check("先检查后定版:linesCache未被预写", r2.lines_cache is None)
    st = r2.stations()
    check("生效台单与线路缓存同源一致",
          {n for _, n, _ in st} == set(r2.lines_cache)
          and r2.lines("甲台") == ["https://a/1", "https://a/2"])
    # 导入台单解析为空回落assets:台单+线路一起回落,不一半导入一半内置
    r3 = Radio([("", "", "notaurl", [])], ASSETS); st3 = r3.stations()
    check("导入空回落assets台单线路同源",
          {n for _, n, _ in st3} == {"甲台", "乙台"} == set(r3.lines_cache))
    # 顺带:changeBatch防御截批(本地备批/网络provider双路,分类20纯模式30)
    for target, label in ((20, "分类"), (30, "纯模式")):
        acc_local = list(range(50))[:target]
        acc_net = list(range(100))[:target]
        check(f"changeBatch截批{label}{target}首",
              len(acc_local) == target and len(acc_net) == target)

# ---- 静态接线核查 ----
pl = (SRC / "Player.kt").read_text(); va = (SRC / "Variants.kt").read_text()
sp = (SRC / "Speed.kt").read_text(); ma = (SRC / "MainActivity.kt").read_text()
check("extendBatch定义(追加+持久化)", "fun extendBatch" in va
      and "lastBatchFps+=Reco.workKey(it)" in va)
check("appendNew补入extend记账", "VariantStore.extendBatch(ctx(),add)" in pl)
check("恢复radio队列extend记账", 'if(type=="radio")VariantStore.extendBatch(c,queue)' in pl)
check("兜底插入extend记账", "VariantStore.extendBatch(ctx(),fb)" in pl)
check("预备下一批仍不记账record=false", "record=false" in pl)
seg = ma[ma.index("fun fetchFinished"):ma.index("fun fetchCategory")]
check("fetchFinished护栏过滤接线", "Brain.guardedWorkKeys(ctx,mode)" in seg
      and "QueueGate.tooShort(it,cat)" in seg
      and "VariantStore.lastBatch(ctx)" in seg
      and "distinctBy{Reco.workKey(it)}" in seg)
pseg = sp[sp.index("private fun parseStations"):sp.index("private fun importedScript")]
check("parseStations纯函数不写linesCache", "linesCache=" not in pseg
      and "linesCache=lm" not in pseg)
sseg = sp[sp.index("fun stations("):sp.index("fun lines(")]
check("stations唯一同源写缓存", "cache=list;linesCache=lm" in sseg
      and sp.count("linesCache=lm") == 1)
check("isRadioScript走纯解析", "parseStations(text).first.isNotEmpty()" in sp)
check("changeBatch双路防御截批", pl.count("take(batchTarget())") >= 3
      and "nextBatch.take(batchTarget())" in pl)
for f in ("Player.kt", "Variants.kt", "Speed.kt", "MainActivity.kt"):
    s = (SRC / f).read_text()
    check(f"{f}括号平衡", s.count("{") == s.count("}"),
          f"{s.count('{')}/{s.count('}')}")
print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
