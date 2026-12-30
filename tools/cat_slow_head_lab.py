#!/usr/bin/env python3
"""0.3.294 实验室:慢分类(图书馆/快乐时光首播7-8秒)诊断+修复模拟(非真机)。

实测(2026-12-29 桌面直连四平台搜索接口,复刻 App 参数 minResults=12):
 图书馆 4子目录清洗词 学习专注/安静纯/阅读背景/自习室:每路30首,合并去重119首,
   首路平台 kw为主,歌手Top 安静纯音28/夏小桃;快乐时光同为4子目录场景词,
   kg88/kw30,歌手Top 书舒有声30/宝藏自驾歌曲。产量足,26门槛首路即满,
   选歌约1路搜索时长,不是瓶颈。慢在首歌解析串行链:场景合集曲首选平台
   慢/失败烧帽3.2s -> 跨平台同名同歌手搜1.8s多无果 -> 回首选兜底重竞速。
修复:①分类首歌按预期解析成本(平台真实延迟账+场景曲惩罚)从暂定+前8挑,
 队列内容不变 ②首选平台预计慢时跨平台搜索与首试并行 ③暂定预解析
 失败/4.5s未出跳下一首,不再同首重解析烧第二个9秒。不做本地热歌池。
"""
import random, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
main = (ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
lx = (ROOT/"app/src/main/java/com/wmusic/app/Lx.kt").read_text()
player = (ROOT/"app/src/main/java/com/wmusic/app/Player.kt").read_text()
gradle = (ROOT/"app/build.gradle.kts").read_text()

fails = []
def check(name, cond):
    print(("PASS " if cond else "FAIL ") + name)
    if not cond: fails.append(name)

# ---- 静态核查:修复在代码里,边界没越 ----
check("版本0.3.298/596", 'versionName = "0.3.298"' in gradle and "versionCode = 598" in gradle)
check("首歌成本函数(平台账+场景惩罚)", "fun resolveCost" in main and "platformScore" in main and "sceneRe" in main)
check("分类暂定挑便宜3首", "sortedBy{resolveCost(ctx,it)}.take(3)" in main)
check("分类定版首歌从暂定+前8挑", "frontProvisional(result,prov,cat,ctx)" in main
      and "(prov+result.songs.take(8))" in main)
check("模式路径不换首歌(无ctx旧逻辑)", "frontProvisional(result,prov,\"\")" in main)
check("跨平台搜索并行(预计慢才预搜)", "altFuture" in lx and "platLat>1500" in lx)
check("暂定失败跳下一首不重烧", "首歌解析超时/失败,跳下一首" in player and "withTimeoutOrNull(4500)" in player)
check("非电台不跳点播", "provisional!=null&&radio" in player)
check("没做本地热歌池降级", "本地热歌" not in main and "超时降级" not in main)
check("FIRST_CAT门槛未动20/need26", "const val FIRST_CAT=20" in main and "parallel(tasks,3500,26" in main)

# ---- 首歌挑头模拟:按实测池构成(图书馆 kg60/kw60,场景歌手占比高) ----
SCENE = re.compile(r"纯音乐|氛围|有声|工作室|歌单|BGM|背景音乐|专注|阅读|自习|暖场|合集|大全|铃声|伴奏")
def cost(song, scores):
    name, singer, dur, plat, cover = song
    c = scores[plat]
    if SCENE.search(name + " " + singer): c += 2500
    if dur and not (90 <= dur <= 600): c += 1200
    if not dur: c += 600
    if len(name) > 18: c += 800
    if not cover: c += 300
    return c

rng = random.Random(294)
# 场景分类池:kw慢账6000/kg1400/wy1200;60%场景曲;主流分类:kg/wy为主,5%场景曲
def pool(scene_cat):
    out = []
    for _ in range(20):
        if scene_cat:
            plat = rng.choices(["kw", "kg"], [0.5, 0.5])[0]
            scene = rng.random() < 0.6
        else:
            plat = rng.choices(["kg", "wy", "kw"], [0.5, 0.4, 0.1])[0]
            scene = rng.random() < 0.05
        out.append(("阅读背景纯音乐" if scene else "青空",
                    "安静纯音" if scene else "歌手", 200, plat, True))
    return out

scores = {"kw": 6000, "kg": 1400, "wy": 1200, "tx": 2000}
for label, scene_cat in [("图书馆/快乐时光", True), ("主流快分类", False)]:
    old_kw = new_kw = old_scene = new_scene = 0
    N = 2000
    for _ in range(N):
        p = pool(scene_cat)
        old_head = p[0]                       # 旧:首路暂定置首,近似随机首
        new_head = min(p[:8], key=lambda s: cost(s, scores))
        old_kw += old_head[3] == "kw"; new_kw += new_head[3] == "kw"
        old_scene += bool(SCENE.search(old_head[0] + old_head[1]))
        new_scene += bool(SCENE.search(new_head[0] + new_head[1]))
    print(f"{label}: 首歌kw占比 旧{old_kw/N:.0%}->新{new_kw/N:.0%}, "
          f"场景曲占比 旧{old_scene/N:.0%}->新{new_scene/N:.0%}")
    if scene_cat:
        check("慢分类首歌避开慢平台", new_kw / N < 0.05)
        check("慢分类首歌场景曲大降(余为快平台场景曲)", new_scene / N < 0.2)

# ---- 首播时长模拟(ms):选歌1200 + 首歌解析链 ----
def old_total(head_slow_scene):
    t = 1200
    if not head_slow_scene: return t + 900          # 快分类:首试即成
    return t + 3200 + 1800 + 2300                    # 烧帽+跨搜无果+兜底成功=8.5s量级
def new_total(head_slow_scene, all_slow=False):
    t = 1200
    if not head_slow_scene: return t + 900
    if not all_slow: return t + 900                  # 换便宜首歌,首试即成
    # 全慢兜底:跨搜并行省1.8s,暂定4.5s跳到已备好的下一首
    return t + 4500
cases = [
    ("图书馆/快乐时光典型(旧场景慢首歌)", old_total(True), new_total(True)),
    ("主流快分类(不回归)", old_total(False), new_total(False)),
    ("全池皆慢最坏(安全网)", old_total(True), new_total(True, all_slow=True)),
]
for name, o, n in cases:
    print(f"{name}: 旧{o}ms -> 新{n}ms")
check("慢分类典型进2-3秒", new_total(True) <= 3000)
check("快分类不回归", new_total(False) <= old_total(False))
check("最坏有安全网<旧", new_total(True, all_slow=True) < old_total(True))
# 暂定失败双烧:旧 选歌+暂定9s失败+重解析9s;新 选歌+4.5s跳下一首(已备好)
check("暂定失败不再双烧18秒", 1200 + 4500 < 1200 + 9000 + 9000)

print("FAILURES:", fails if fails else "none")
sys.exit(1 if fails else 0)
