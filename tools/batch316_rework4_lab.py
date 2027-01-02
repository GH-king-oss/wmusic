#!/usr/bin/env python3
"""0.3.316四次回炉实验室:Skill三次复核第3项漏网。
changeBatch网络飞行期间队列弹窗明确操作(playAt/next/prev/remove/restore)
不bump代次,迟到批整批盖掉用户刚点的歌;空批恢复快照抹掉等待期间的
移除/位置/插入歌;中断后changingBatch仍占位,再点误弹误拦。
修:独立令牌changeBatchGen+令牌持有式占位owner(不bump radioGen,
不误杀collectNextBatch备批),明确操作bump令牌,空批只提示不恢复。
每模拟三遍,含旧逻辑对照。模型非真机。"""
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

def pick(cands, banned, target):
    seen, out = set(), []
    for s in cands:
        if wk(s) in banned or wk(s) in seen: continue
        seen.add(wk(s)); out.append(s)
        if len(out) >= target: break
    return out

class New:
    """新逻辑模型:与Player.kt四次回炉逐行对齐。"""
    def __init__(self, queue, index=3, next_batch=None):
        self.queue, self.index = list(queue), index
        self.radio_gen = 10
        self.cb_gen = 0; self.owner = 0; self.changing = False
        self.next_batch = list(next_batch or [])
        self.last = {wk(s) for s in queue}
        self.toasts = []
    def invalidate(self):            # invalidateChangeBatch:只bump独立令牌
        self.cb_gen += 1; self.owner = 0; self.changing = False
    def change_batch(self):
        """返回 ('blocked',None)/('local',None)/('flight',(token,gen))"""
        if self.owner != 0:
            self.toasts.append(False); return ("blocked", None)
        if self.next_batch:
            acc, self.next_batch = self.next_batch, []
            self.invalidate(); self.radio_gen += 1
            self.queue, self.index = acc, 0
            self.last = {wk(s) for s in acc}; self.toasts.append(True)
            return ("local", None)
        self.changing = True; gen = self.radio_gen
        self.cb_gen += 1; self.owner = self.cb_gen; self.changing = True
        return ("flight", (self.cb_gen, gen))
    def flight_return(self, flight, acc):
        token, gen = flight
        try:
            if gen != self.radio_gen or token != self.cb_gen:
                return "discard"     # 不碰queue/index/last,不弹toast
            if not acc:
                self.toasts.append(False); return "empty"  # 只提示不恢复快照
            self.queue, self.index = list(acc), 0
            self.next_batch = []; self.radio_gen += 1
            self.last = {wk(s) for s in acc}; self.toasts.append(True)
            return "applied"
        finally:                     # 令牌持有式:只有占位飞行清占位
            if self.owner == token:
                self.owner = 0; self.changing = False
    # 明确操作:真改变queue/index才bump;无操作不bump
    def play_at(self, i):
        if i not in range(len(self.queue)) or i == self.index: return
        self.invalidate(); self.index = i
    def next_manual(self):
        if not self.queue: return
        self.invalidate(); self.index = min(self.index + 1, len(self.queue) - 1)
    def next_auto(self):             # 自然播完不bump:等着的换批照常兑现
        self.index = min(self.index + 1, len(self.queue) - 1)
    def prev(self):                  # radio批首停本首=无操作不bump
        if self.index > 0:
            self.invalidate(); self.index -= 1
    def remove(self, i):
        if i not in range(len(self.queue)) or i == self.index: return None
        self.invalidate(); r = self.queue.pop(i)
        if i < self.index: self.index -= 1
        return r
    def restore(self, song, at):
        if any(wk(s) == wk(song) for s in self.queue): return
        self.invalidate(); pos = max(0, min(at, len(self.queue)))
        self.queue.insert(pos, song)
        if pos <= self.index: self.index += 1
    def append_new(self, more):      # 后台补满不bump
        self.queue += more
    def skip_insert(self, more):     # skipFailed兜底插入不bump
        self.queue[self.index+1:self.index+1] = more

class Old:
    """旧逻辑模型:布尔changingBatch、无令牌、空批恢复快照。"""
    def __init__(self, queue, index=3, next_batch=None):
        self.queue, self.index = list(queue), index
        self.changing = False; self.next_batch = list(next_batch or [])
        self.toasts = []; self.snap = None
    def change_batch(self):
        if self.changing:
            self.toasts.append(False); return "blocked"
        if self.next_batch:
            self.queue, self.index = self.next_batch, 0
            self.next_batch = []; self.toasts.append(True); return "local"
        self.changing = True; self.snap = (list(self.queue), self.index)
        return "flight"
    def flight_return(self, acc):
        try:
            if not acc:
                self.queue, self.index = self.snap   # 快照恢复
                self.toasts.append(False); return "empty"
            self.queue, self.index = list(acc), 0
            self.toasts.append(True); return "applied"
        finally:
            self.changing = False
    def play_at(self, i): self.index = i
    def remove(self, i):
        r = self.queue.pop(i)
        if i < self.index: self.index -= 1
        return r

for rnd in range(1, 4):
    rng = random.Random(31640 + rnd)
    print(f"--- 第{rnd}遍 ---")
    cat = rng.choice(cats)
    cur = [songs[j] for j in keys[f"{cat}|默认"][0]]            # 在播批20
    cur_wk = {wk(s) for s in cur}
    pool = [songs[j] for j in pools[cat]]
    other = [songs[j] for c in rng.sample(cats, 8) if c != cat for j in pools[c][:15]]
    late = pick(pool + other, cur_wk, 20)                       # 网络迟到批
    local = pick(other + pool, cur_wk | {wk(s) for s in late}, 20)
    inserts = pick(other, cur_wk | {wk(s) for s in late + local}, 3)

    # ---- 模拟1:换一批等待中点队列歌,迟到批不顶掉 ----
    o = Old(cur); assert o.change_batch() == "flight"
    o.play_at(7); o.flight_return(late)
    check("模拟1 旧逻辑对照确漏网(点歌被迟到批整批顶掉)",
          o.queue == late and o.index == 0 and cur[7] not in o.queue)
    ops = [("playAt点队列歌", lambda p: p.play_at(7), 7),
           ("手动next", lambda p: p.next_manual(), 4),
           ("prev", lambda p: p.prev(), 2),
           ("remove移除", lambda p: p.remove(9), 3),
           ("restore撤销恢复", lambda p: p.restore(inserts[0], 5), 3)]
    for name, op, want_idx in ops:
        p = New(cur, next_batch=local)
        kind, flight = p.change_batch()
        # 本地备批在手时change_batch走本地;模拟网络飞行须先无备批:
        p = New(cur); kind, flight = p.change_batch()
        p.next_batch = list(local)   # 等待期间collectNextBatch备好下一批
        rg = p.radio_gen
        op(p)
        check(f"模拟1 {name}后占位即清/radioGen不动/备批不误杀",
              kind == "flight" and not p.changing and p.owner == 0
              and p.radio_gen == rg and p.next_batch == local)
        want_q = list(p.queue)
        r = p.flight_return(flight, late)
        check(f"模拟1 {name}后迟到批丢弃不顶掉/无误弹",
              r == "discard" and p.queue == want_q and p.index == want_idx
              and p.toasts == [] and p.last == cur_wk
              and p.next_batch == local and not p.changing)
    # 无操作/自然播完不作废:等着的换批照常兑现,不静默吞请求
    for name, op in [("playAt点当前歌", lambda p: p.play_at(3)),
                     ("remove当前歌", lambda p: p.remove(3)),
                     ("自然播完next(auto)", lambda p: p.next_auto())]:
        p = New(cur); _, flight = p.change_batch(); op(p)
        r = p.flight_return(flight, late)
        check(f"模拟1 {name}不作废换批照常兑现",
              r == "applied" and p.queue == late and p.index == 0
              and p.toasts == [True] and not p.changing and p.owner == 0)
    p = New(cur, index=0); _, flight = p.change_batch(); p.prev()
    check("模拟1 批首prev无操作不作废",
          p.flight_return(flight, late) == "applied" and p.queue == late)

    # ---- 模拟2:移除/插入后空批回来不恢复快照 ----
    o = Old(cur); o.change_batch()
    removed = o.remove(9); o.queue += inserts[:1]; o.play_at(6)
    o.flight_return([])
    check("模拟2 旧逻辑对照确漏网(移除歌被恢复/插入歌被抹/位置打回)",
          removed in o.queue and inserts[0] not in o.queue and o.index == 3)
    # 移除后空批:令牌已作废,丢弃无toast,移除保留
    p = New(cur); _, flight = p.change_batch()
    removed = p.remove(9); p.play_at(6)
    r = p.flight_return(flight, [])
    check("模拟2 移除后空批回来不恢复/无误弹",
          r == "discard" and removed not in p.queue and p.index == 6
          and p.toasts == [])
    # appendNew/skipFailed插入不bump:空批走空分支,只提示,插入全保留
    p = New(cur[:18]); _, flight = p.change_batch()
    p.append_new(inserts[:1]); p.skip_insert(inserts[1:2])
    want_q, want_i = list(p.queue), p.index
    r = p.flight_return(flight, [])
    check("模拟2 插入歌后空批只提示不恢复快照",
          r == "empty" and p.queue == want_q and p.index == want_i
          and inserts[0] in p.queue and inserts[1] in p.queue
          and p.toasts == [False] and not p.changing and p.owner == 0)
    # 无中断空批:队列原样+失败提示(原语义保留)
    p = New(cur); _, flight = p.change_batch()
    r = p.flight_return(flight, [])
    check("模拟2 无中断空批保留当前队列提示失败",
          r == "empty" and p.queue == cur and p.index == 3
          and p.toasts == [False])
    # 无中断成功批照常整批换+记账
    p = New(cur); _, flight = p.change_batch()
    r = p.flight_return(flight, late)
    check("模拟2 无中断成功批照常换批",
          r == "applied" and p.queue == late and p.index == 0
          and p.last == {wk(s) for s in late} and p.toasts == [True])

    # ---- 模拟3:中断后立刻再点换一批不误弹不误拦 ----
    o = Old(cur, next_batch=[]); o.change_batch(); o.play_at(7)
    o.next_batch = list(local)       # 本地备批就绪
    r = o.change_batch()
    check("模拟3 旧逻辑对照确漏网(中断后误弹失败/本地备批切不了)",
          r == "blocked" and o.toasts == [False] and o.queue == cur)
    # 新-本地备批就绪:中断清占位,再点直接本地切,旧飞行迟到丢弃
    p = New(cur); _, flight1 = p.change_batch(); p.play_at(7)
    p.next_batch = list(local)
    kind, _ = p.change_batch()
    check("模拟3 中断后本地备批就绪立刻切不误拦",
          kind == "local" and p.queue == local and p.index == 0
          and p.toasts == [True])
    r = p.flight_return(flight1, late)
    check("模拟3 本地切后旧飞行迟到丢弃不盖回/无误弹",
          r == "discard" and p.queue == local and p.toasts == [True]
          and not p.changing and p.owner == 0)
    # 新-无本地备批:再点起新飞行,旧飞行不占位不清新占位,新飞行兑现
    p = New(cur); _, flight1 = p.change_batch(); p.remove(9)
    kind, flight2 = p.change_batch()
    check("模拟3 中断后立刻再点起新飞行不误弹",
          kind == "flight" and p.changing and p.owner == flight2[0]
          and p.toasts == [])
    r1 = p.flight_return(flight1, late)
    check("模拟3 旧飞行回来丢弃且不清新飞行占位",
          r1 == "discard" and p.changing and p.owner == flight2[0]
          and p.toasts == [] and len(p.queue) == 19)
    r2 = p.flight_return(flight2, local)
    check("模拟3 新飞行成功兑现整批换",
          r2 == "applied" and p.queue == local and p.index == 0
          and p.toasts == [True] and not p.changing and p.owner == 0)
    # 真飞行占位中重复点仍拦(防双飞行),不属误拦
    p = New(cur); _, flight = p.change_batch()
    kind, _ = p.change_batch()
    check("模拟3 真飞行中重复点仍拦防双飞行",
          kind == "blocked" and p.owner == flight[0] and p.changing)
    # 换分类类中断(radioGen+++invalidate)后同样立刻可再点
    p = New(cur); _, flight1 = p.change_batch()
    p.radio_gen += 1; p.invalidate(); p.queue, p.index = list(local), 0
    p.next_batch = list(late)
    kind, _ = p.change_batch()
    r = p.flight_return(flight1, inserts + late[:17])
    check("模拟3 换分类中断后立刻可换批/旧飞行丢弃",
          kind == "local" and p.queue == late and r == "discard"
          and p.toasts == [True])

# ---- 源码接线静态核查 ----
player = (SRC / "Player.kt").read_text()
main = (SRC / "MainActivity.kt").read_text()
def seg(start, end):
    return player[player.index(start):player.index(end, player.index(start))]
inv = seg("private fun invalidateChangeBatch", "private var currentStartedAt")
check("独立令牌字段+锁齐全",
      "@Volatile private var changeBatchGen=0" in player
      and "@Volatile private var changeBatchOwner=0" in player
      and "private val changeBatchLock=Any()" in player)
check("invalidate只bump独立令牌清占位,不碰radioGen/备批/队列",
      "changeBatchGen++;changeBatchOwner=0;changingBatch=false" in inv
      and "radioGen" not in inv and "nextBatch" not in inv
      and "queue" not in inv)
cb = seg("fun changeBatch", "fun removeFromQueue")
check("changeBatch入口按owner占位拦,不按布尔误拦",
      "if(changeBatchOwner!=0){onDone(false);return}" in cb
      and "if(changingBatch)" not in cb)
check("本地切批作废旧飞行", "invalidateChangeBatch()" in cb
      and cb.index("invalidateChangeBatch()") < cb.index("changeBatch local switch"))
check("网络飞行登记令牌占位",
      "val token=synchronized(changeBatchLock){changeBatchGen++;changeBatchOwner=changeBatchGen;changingBatch=true;changeBatchGen}" in cb)
check("双道双守卫(IO+主线程,radioGen+独立令牌)",
      cb.count("gen!=radioGen||token!=changeBatchGen") == 2
      and cb.count("discard") == 2)
check("空批只提示不恢复快照,全文件无oldQueue/oldIndex",
      'else if(acc.isEmpty()){error="换一批失败，已保留当前队列";onDone(false)}' in cb
      and "oldQueue" not in player and "oldIndex" not in player)
check("finally令牌持有式清占位",
      "if(changeBatchOwner==token){changeBatchOwner=0;changingBatch=false}" in cb)
check("playAt有效点歌bump令牌",
      "invalidateChangeBatch()" in seg("fun playAt", "private fun unplayedIndices"))
check("remove/restore有效操作bump令牌",
      "invalidateChangeBatch()" in seg("fun removeFromQueue", "fun restoreToQueue")
      and "invalidateChangeBatch()" in seg("fun restoreToQueue", "fun prefetchSearchResults"))
check("next手动bump/auto不bump",
      "if(!auto)invalidateChangeBatch()" in seg("fun next(auto", "private fun nextSingleReplay"))
check("prev真移动三分支bump",
      seg("fun prev()", "fun applyEffect").count("invalidateChangeBatch()") == 3)
check("换分类/新批/取消分类/播完切批同样清占位",
      "invalidateChangeBatch()" in seg("fun beginPending", "private fun genericProvider")
      and "invalidateChangeBatch()" in seg("fun playListV2", "fun playListSimple")
      and "invalidateChangeBatch()" in seg("fun updateRadioContext", "fun changeBatch")
      and "invalidateChangeBatch()" in seg("private fun switchToNextBatch", "private class SlowCut"))
check("collectNextBatch备批不被令牌误杀(无invalidate,仍radioGen守卫)",
      "invalidateChangeBatch" not in seg("private suspend fun collectNextBatch", "private fun downRemaining")
      and "radioGen==gen" in seg("private suspend fun collectNextBatch", "private fun downRemaining"))
check("appendNew不bump(空批保留插入歌靠不恢复快照)",
      "invalidateChangeBatch" not in seg("private fun appendNew", "private suspend fun fillCurrentBatch"))
check("UI未动:仍读Player.changingBatch两处",
      main.count("Player.changingBatch") == 2)
ver = (ROOT / "app/build.gradle.kts").read_text()
check("版本仍0.3.316/616四次回炉不跳版",
      'versionName = "0.3.316"' in ver and "versionCode = 616" in ver)
for f in ("Player.kt", "MainActivity.kt"):
    s = (SRC / f).read_text()
    check(f"{f}括号平衡", s.count("{") == s.count("}"), f"{s.count('{')}/{s.count('}')}")
print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
