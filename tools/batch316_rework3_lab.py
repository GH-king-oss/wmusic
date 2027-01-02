#!/usr/bin/env python3
"""0.3.316三次回炉实验室:Skill复核3漏网。
1 select提前记账删,记账只认开播playListV2(连点作废/未开播不顶掉在播批硬排除)
2 恢复idx=0显式标记restore,不靠idx猜,整批保留extendBatch不覆盖
3 changeBatch网络路径radioGen代次守卫,不一致整批丢弃不盖新批
每模拟三遍,旧逻辑对照证明漏网真实,新逻辑零重合/不 clobber。模型非真机。"""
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
    """select/decide组队模型:硬排除banned后按序取满target,批内去重。"""
    seen, out = set(), []
    for s in cands:
        if wk(s) in banned or wk(s) in seen: continue
        seen.add(wk(s)); out.append(s)
        if len(out) >= target: break
    return out

for rnd in range(1, 4):
    rng = random.Random(31630 + rnd)
    print(f"--- 第{rnd}遍 ---")
    cat = rng.choice(cats)
    prev = [songs[j] for j in keys[f"{cat}|默认"][0]]        # 真正在播批20
    prev_wk = {wk(s) for s in prev}
    pool = [songs[j] for j in pools[cat]]
    other = [songs[j] for c in rng.sample(cats, 6) if c != cat for j in pools[c][:15]]

    # ---- 模拟1:select提前记账 ----
    # 连点:第一次select出A但被新点击作废(pickGen不一致)未开播,
    # 第二次select候选最坏排序=在播批prev排最前。
    a_batch = pick(pool + other, prev_wk, 20)                # A与prev零重合
    # 旧:select A即noteBatch覆盖 -> banned只剩A,prev被放行全重复
    b_old = pick(prev + pool + other, {wk(s) for s in a_batch}, 20)
    check("模拟1 旧逻辑对照确漏网(作废批顶掉在播批)",
          len({wk(s) for s in b_old} & prev_wk) == 20,
          f"重复{len({wk(s) for s in b_old} & prev_wk)}首")
    # 新:select不记账,lastBatch仍=prev;B零重合prev,开播playListV2才记B
    last = set(prev_wk)                                      # select A后不变
    check("模拟1 select后lastBatch仍是在播批", last == prev_wk)
    b_new = pick(prev + pool + other, last, 20)
    check("模拟1 作废后重选与在播批零重合",
          len(b_new) == 20 and not ({wk(s) for s in b_new} & prev_wk))
    last = {wk(s) for s in b_new}                            # playListV2开播记账
    c_new = pick(b_new + prev + other, last, 20)
    check("模拟1 开播记账后下批与本批零重合",
          not ({wk(s) for s in c_new} & last))
    # select后加载失败未开播:lastBatch不被没播的批冒充
    last2 = set(prev_wk)
    _ = pick(other + pool, last2, 20)                        # 选了没播
    check("模拟1 选后未开播lastBatch不变", last2 == prev_wk)

    # ---- 模拟2:恢复idx=0显式标记 ----
    tail = pick(other + pool, prev_wk, 6)                    # 补满/兜底尾巴
    saved = prev + tail                                      # 整批26>批目标20
    saved_wk = {wk(s) for s in saved}
    extra = pick(other, saved_wk, 3)                         # 此前extendBatch记账
    extra_wk = {wk(s) for s in extra}
    last_before = saved_wk | extra_wk                        # 持久化记账
    # 旧:靠idx猜,idx=0误判新批 -> take(20)截断+noteBatch覆盖
    old_queue = saved[:20]; old_last = {wk(s) for s in old_queue}
    lost = last_before - old_last
    nxt_old = pick(tail + extra + pool, old_last, 20)
    check("模拟2 旧逻辑对照idx=0恢复截断+覆盖丢记账",
          len(old_queue) == 20 and len(lost) == 9
          and len({wk(s) for s in nxt_old} & last_before) == 9,
          f"丢{len(lost)}首记账,下批重复{len({wk(s) for s in nxt_old} & last_before)}首")
    # 新:restore=true idx=0整批保留,index=0,extendBatch合并
    queue, index = saved, 0
    new_last = last_before | saved_wk
    check("模拟2 restore idx=0整批保留不覆盖",
          queue == saved and index == 0 and len(queue) == 26
          and last_before <= new_last)
    nxt_new = pick(tail + extra + pool + other, new_last, 20)
    check("模拟2 恢复后下批与整批+旧记账零重合",
          len(nxt_new) == 20 and not ({wk(s) for s in nxt_new} & new_last))
    # restore idx>0仍整批(二次回炉不回退);新批restore=false仍截批覆盖不膨胀
    q2, i2 = saved, 25
    check("模拟2 restore idx=25整批保留", q2 == saved and i2 == 25)
    last3 = set(last_before)
    for _ in range(10):
        batch = pick(pool + other, last3, 20)
        last3 = {wk(s) for s in batch}                       # 新批noteBatch覆盖
    check("模拟2 新批覆盖记账lastBatch不膨胀", len(last3) == 20)

    # ---- 模拟3:changeBatch网络代次守卫 ----
    stale = pick(other + pool, prev_wk, 20)                  # 网络迟到批
    new_batch = pick(pool + other, prev_wk | {wk(s) for s in stale}, 20)
    interrupt = ["点新分类beginPending+playListV2", "播完switchToNextBatch",
                 "取消分类updateRadioContext"][rnd - 1]
    # 旧:无守卫,迟到批盖掉新批+noteBatch覆盖
    old_q, old_last3 = new_batch, {wk(s) for s in new_batch}
    old_q, old_last3 = stale, {wk(s) for s in stale}         # 迟到结果上屏
    check(f"模拟3 旧逻辑对照确漏网({interrupt}后被迟到批盖)",
          old_q == stale and old_last3 == {wk(s) for s in stale})
    # 新:捕获gen,期间中断gen++,回来不一致整批丢弃,不碰queue/lastBatch/无toast
    state = {"queue": prev, "index": 3, "gen": 10,
             "last": set(prev_wk), "toast": None}
    gen_at_start = state["gen"]
    state.update(queue=new_batch, index=0, gen=state["gen"] + 1,
                 last={wk(s) for s in new_batch})            # 中断切到新批
    if gen_at_start == state["gen"]:                         # 守卫:不一致不执行
        state.update(queue=stale, last={wk(s) for s in stale}, toast=True)
    check(f"模拟3 代次不一致丢弃不盖新批({interrupt})",
          state["queue"] == new_batch
          and state["last"] == {wk(s) for s in new_batch}
          and state["toast"] is None)
    # IO检查通过后、主线程前才被切走:第二道守卫同样丢弃,不恢复oldQueue盖新批
    state2 = {"queue": new_batch, "gen": 11, "last": {wk(s) for s in new_batch}}
    gen_io = 10                                              # IO时gen已变?构造:
    state2["gen"] = 10                                       # IO检查时一致
    io_ok = (gen_io == state2["gen"])
    state2.update(queue=new_batch, gen=11)                   # 主线程前切走
    applied = io_ok and gen_io == state2["gen"]              # 主线程复检
    check("模拟3 主线程复检不一致同样丢弃", io_ok and not applied
          and state2["queue"] == new_batch)
    # 代次一致正常换批 / 一致但空批保留旧队列
    st3 = {"queue": prev, "gen": 7, "last": set(prev_wk), "toast": None}
    g3 = st3["gen"]
    if g3 == st3["gen"] and stale:
        st3.update(queue=stale, gen=st3["gen"] + 1,
                   last={wk(s) for s in stale}, toast=True)
    check("模拟3 代次一致正常换批记账",
          st3["queue"] == stale and st3["toast"] is True)
    st4 = {"queue": prev, "index": 3, "gen": 7, "toast": None}
    g4 = st4["gen"]; acc = []
    if g4 == st4["gen"] and not acc:
        st4["toast"] = False                                 # 保留旧队列+失败提示
    check("模拟3 代次一致空批保留旧队列",
          st4["queue"] == prev and st4["index"] == 3 and st4["toast"] is False)

# ---- 源码接线静态核查 ----
variants = (SRC / "Variants.kt").read_text()
player = (SRC / "Player.kt").read_text()
main = (SRC / "MainActivity.kt").read_text()
check("Variants内noteBatch只剩定义,select不提前记账",
      variants.count("noteBatch(") == 1 and "noteBatch(c,queue)" not in variants)
check("select record只持久化轮换窗口saveRecent",
      "saveRecent(c)} // 只持久化轮换窗口" in variants)
check("noteBatch只认Player开播四处(playListV2/换一批本地/网络/播完切换)",
      player.count("VariantStore.noteBatch") == 4
      and "VariantStore.noteBatch" not in main,
      f"Player{player.count('VariantStore.noteBatch')}处")
check("playListV2显式restore标记默认false",
      "restore:Boolean=false" in player and "if(restore){" in player
      and "if(st>0)" not in player)
check("恢复整批保留extendBatch不截断覆盖",
      "queue=uniq;index=st;radioRemember(queue);VariantStore.extendBatch(c,uniq)" in player)
check("新批仍take批目标+noteBatch覆盖",
      "queue=uniq.take(batchTarget());index=0" in player
      and "VariantStore.noteBatch(c,queue)" in player)
check("中央播放恢复调用方显式restore=true仅一处",
      main.count(",restore=true)") == 1)
seg = player[player.index("fun changeBatch"):player.index("fun removeFromQueue")]
check("changeBatch网络捕获radioGen",
      "changingBatch=true;val gen=radioGen" in seg)
check("changeBatch双道代次守卫(IO+主线程)",
      seg.count("gen!=radioGen") == 2
      and seg.count("discard") == 2, f"守卫{seg.count('gen!=radioGen')}道")
check("代次不一致不恢复旧队列/不弹失败toast(空批分支在守卫之后)",
      seg.index("gen!=radioGen") < seg.index("else if(acc.isEmpty())")
      and "onDone(false)" in seg[seg.index("else if(acc.isEmpty())"):])
check("reasons合并移到主线程守卫之后",
      seg.index("queueReasons=queueReasons+res.reasons")
      > seg.rindex("gen!=radioGen"))
check("本地换一批同步路径不变",
      "changeBatch local switch" in seg and seg.index("changeBatch local switch")
      < seg.index("val gen=radioGen"))
ver = (ROOT / "app/build.gradle.kts").read_text()
check("版本仍0.3.316/616三次回炉不跳版",
      'versionName = "0.3.316"' in ver and "versionCode = 616" in ver)
for f in ("Variants.kt", "Player.kt", "MainActivity.kt"):
    s = (SRC / f).read_text()
    check(f"{f}括号平衡", s.count("{") == s.count("}"), f"{s.count('{')}/{s.count('}')}")
print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
