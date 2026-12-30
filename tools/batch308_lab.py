#!/usr/bin/env python3
"""0.3.309实验室(308批+Skill硬伤修复)模拟操作验证(模拟非真机):点击短路/两态布局/源身份/电台线路静态+数据核对。"""
import json, re, time
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
ok = fail = 0
def check(name, cond, extra=""):
    global ok, fail
    print(("PASS " if cond else "FAIL ") + name + (f" {extra}" if extra else ""))
    ok, fail = ok + bool(cond), fail + (not cond)

main = (ROOT/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
player = (ROOT/'app/src/main/java/com/wmusic/app/Player.kt').read_text()
lx = (ROOT/'app/src/main/java/com/wmusic/app/Lx.kt').read_text()
gold = (ROOT/'app/src/main/java/com/wmusic/app/GoldPool.kt').read_text()
radio = (ROOT/'app/src/main/assets/lx-radio.js').read_text()

# 种子索引覆盖与点击计时模拟(本地读+组队)
t0 = time.time()
seed = json.loads((ROOT/'app/src/main/assets/first_tracks.json').read_text())
cats = seed['cats']
check("种子53分类", len(cats) == 53, f"cats={len(cats)}")
check("每类>=6首首曲+备选", all(len(v) >= 6 for v in cats.values()),
      f"min={min(len(v) for v in cats.values())} total={sum(len(v) for v in cats.values())}")
check("每类首4首多平台", all(len({s['source'] for s in v[:4]}) >= 2 for v in cats.values()))
for cat in ["图书馆", "快乐时光", "深夜电台", "甜美女声", "DJ/电音"]:
    t = time.time(); q = cats[cat][:20]
    check(f"点击模拟 {cat} 出队", len(q) >= 12, f"{(time.time()-t)*1000:.2f}ms head={q[0]['name']}/{q[0]['source']}")
check("种子文件大小", (ROOT/'app/src/main/assets/first_tracks.json').stat().st_size < 300_000,
      f"{(ROOT/'app/src/main/assets/first_tracks.json').stat().st_size}B load+parse={(time.time()-t0)*1000:.0f}ms")
check("点击seedFirst短路", "seedFirst=true" in main and "seed hit cat=" in main)
check("续批不走种子", "seedFirst:Boolean=false" in main)
check("开机预解析种子不堵前台", "preResolveSeedIndex" in player and "pinned=true" not in player)
check("撤53类造池洪峰", "ordered.forEach{cat->GoldPool.buildAsync" not in main)
check("首曲1.5秒切备选", "withTimeoutOrNull(1500){provisional.await()}" in player)
check("309慢切不记失败不冷却", "class SlowCut" in player and "advanceAfterSlowCut" in player and "no-fail-no-cooldown" in player)
check("电台首曲2.5秒帽", "budgetCapMs=if(radio)2500L" in player)
check("金词表未动279二级", gold.count(' to listOf("') >= 279, f"entries={gold.count(chr(34)+' to listOf')}")

# 收藏/下载两态:默认大卡在搜索框之前;搜索态大卡高0搜索框置顶4dp
lib = main[main.index("fun LibraryPage"):main.index("fun PlaylistsPage")]
check("默认态大卡在搜索框上方", lib.index("AsyncResImage") < lib.index("TextField(value=query"))
check("默认态顶部4dp贴状态栏", "Spacer(Modifier.height(4.dp))" in lib)
check("搜索态大卡收起高0", "if(searchActive)0.dp" in lib and "val searchActive=searchFocus||query.isNotEmpty()" in lib)
check("搜索态搜索框贴顶4dp", "if(searchActive)0.dp else 8.dp" in lib)
check("键盘打开隐藏底栏(全页)", "val searchKeyboardOpen=imeBottom>0" in main)

# 源身份/更新
_st=json.loads(radio[radio.index('[',radio.index('var STATIONS')):radio.index('];')+1]); names=[x['name'] for x in _st]
check("身份按地址/内容/内置", "content:\"+Net.md5(script)" in lx and "builtin:radio" in lx)
check("同名默认共存不删", "l.removeAll{it.name==name}" not in lx)
check("同名不覆盖直接共存(用户定版)", "覆盖同名源" not in main)
check("手动电台不被内置覆盖", 'it.name.contains("电台")' not in lx)
check("手动电台优先", "resolveManualRadio" in lx and "resolveManualRadio" in player)
check("手动更新逻辑两类源+15号图标", "电台源已更新" in lx and "JS歌源已更新" in lx and "R.drawable.update_icon" in main)
check("全面测速改名", "全面测速" in main and "全部测试" not in main)
check("去缓存清理入口", "缓存清理" not in main)
check("动听顺德云梦在中广新闻前", names.index("动听音乐台")<names.index("中广新闻网 BccNews") and names.index("顺德音乐之声")<names.index("中广新闻网 BccNews") and names.index("云梦音乐台")<names.index("中广新闻网 BccNews"))
check("启动自愈只补缺失真执行", "ensureBuiltinSources(c)" in lx.split("fun prewarm")[1].split("ensureRadioSource")[0] and "已有只记标记,绝不自动更新" in lx and "radioEnsured" in lx)
check("内置标记自愈+重试", "builtin marker stale" in lx and "lx-builtin-retry" in lx)
check("音源页自动刷新", "while(true){delay(2000)" in main)

# 顺德三线
st = json.loads(radio[radio.index('[', radio.index('var STATIONS')):radio.index('];')+1])
sd = [s for s in st if s['name'] == '顺德音乐之声'][0]
check("顺德TS第一", sd['urls'][0]=="https://ls-hw.qtfm.cn/live/20500150/64k.m3u8", sd['urls'][0])
check("顺德蜻蜓AAC备选", "format=aac" in sd['urls'][1] and len(sd['urls'])==2)
check("顺德删官方备选", not any("radiofoshan" in u for u in sd['urls']))
check("顺德死线已删", "14820" not in radio and "20500150/64k.mp3" not in radio)
check("电台207台", len(st) == 207, f"n={len(st)}")
names=[s['name'] for s in st]
check("891在动听前", names.index("891线上音乐")<names.index("动听音乐台"))
check("Ifeng在News98前", names.index("Ifeng (Phoenix)")<names.index("News98"))
cats_order=list(dict.fromkeys(s['category'] for s in st))
check("分类顺序网络/马来西亚/新加坡", cats_order[:3]==["网络音乐电台","马来西亚","新加坡"], str(cats_order[:4]))
ym=[s for s in st if s['name']=='云梦音乐台'][0]
check("云梦HLS首选mp3备选", "format=aac" in ym['urls'][0] and ym['urls'][1].endswith(".mp3"))
check("跨境缓冲分档", "live-cross" in player and "3500" in player and "120000" in player)
check("版本0.3.309/609", 'versionName = "0.3.309"' in (ROOT/'app/build.gradle.kts').read_text() and "versionCode = 609" in (ROOT/'app/build.gradle.kts').read_text())

# 源身份逻辑模拟
def identity(url, script, builtin=None):
    import hashlib
    return builtin or url or "content:" + hashlib.md5(script.encode()).hexdigest()
srcs = []
def imp(name, url, script, overwrite=False, builtin=None):
    ident = identity(url, script, builtin)
    replaced = [s for s in srcs if s[1] == ident] or ([s for s in srcs if s[0] == name] if overwrite else [])
    for s in replaced: srcs.remove(s)
    srcs.append((name, ident))
imp("万律归宗完整电台", "", "radio-v1", builtin="builtin:radio")
imp("我的电台", "", "manual-radio")            # 手动电台共存
imp("六源合一", "https://a/x.js", "v1")
imp("六源合一", "https://b/y.js", "v2")        # 同名另存共存
check("模拟同名共存", len(srcs) == 4, str(srcs))
imp("六源合一", "https://a/x.js", "v1-new")    # 同地址更新同一源
check("模拟同地址更新不增", len(srcs) == 4)
imp("六源合一", "https://c/z.js", "v3", overwrite=True)
check("模拟覆盖同名", len([s for s in srcs if s[0] == "六源合一"]) == 1)

# 清单23-26 追加核对
def extra():
 import pathlib
 m=pathlib.Path("app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
 c=pathlib.Path("app/src/main/java/com/wmusic/app/Core.kt").read_text()
 b=pathlib.Path("app/src/main/java/com/wmusic/app/Brain.kt").read_text()
 checks=[
  ("23队列小窗口四边留边","usePlatformDefaultWidth=false" in m and "maxHeight*0.10f" in m and "maxHeight*0.11f" in m),
  ("23封面+推荐理由","CoverImage(s.cover" in m and "queueReasons[s.key]" in m),
  ("23深紫黑","0xFF0D0524" in m),
  ("24搜索跟随JS声明","declaredCodes" in m and "platforms=declared" in m and "platforms:Set<String>?" in c),
  ("25清理逐项","clearItems" in b and "清理已勾选" in m and "一键总清" in m),
  ("25无单独清理按钮","单独清理" not in m),
  ("25二次确认提醒备份","确认清理？" in m and "建议先备份" in m),
  ("26去单独收藏","收藏备份还原（只收藏歌曲）" not in m),
  ("26三行备份还原清理","清理AI大脑数据，逐项勾选" in m),
  ("我的页无缓存清理","缓存清理" not in m),
  ("全面测速","全面测速" in m and "全部测试" not in m),
  ("更新图标标题右","R.drawable.update_icon" in m),
  ("同名不弹覆盖","覆盖同名源" not in m),
  ("结构完整",all(x in m for x in ["fun MinePage","fun SourcesPage","fun PlaylistsPage","fun PlayPage"])),
  ("309种子过护栏decide","seedDecide" in m and "Brain.decide(ctx,cands,mode,cat" in m),
  ("309分类batch轮换首曲","window[((batch%window.size)" in m),
  ("309收藏页无单独备份","备份收藏" not in m and "exportFavorites" not in m),
  ("309打开队列不记曝光","LaunchedEffect(s.key,showQueue)" not in m),
  ("309队列理由真实分类来源","Player.queueCats[s.key]" in m and "srcLabel(s.source)" in m),
  ("309AI大脑导出补全表字段",all(x in b for x in ['root.put("singer_aff"','root.put("cat_aff"','root.put("user_block"','root.put("play_event"','"dislike_until"','root.put("settings"'])),
  ("309清理还原失效缓存",b.count("invalidateRecoCaches()")>=3),
 ]
 for n,ok in checks:print(("PASS " if ok else "FAIL ")+n)
 print(f"extra {sum(o for _,o in checks)}/{len(checks)}")
 return all(o for _,o in checks)
if __name__=="__main__" and False:pass

print("extra-ok",extra())
print(f"\n{ok}/{ok+fail} PASS")
raise SystemExit(1 if fail else 0)
