#!/usr/bin/env python3
"""0.3.314实验室三遍:成品索引出单/队首锁定/短帽切备选/平台中文名/回归。
局限:实验室出口代理403,音乐平台与LX源真实解析出声测不了,不冒充真机;
出单用本地索引数据实测,出声链路用代码预算帽做上限模型,真机为准。"""
import json, re, statistics, time
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent; SRC=ROOT/'app/src/main/java/com/wmusic/app'
fails=[]
def check(name,ok,detail=''):
 print(('PASS' if ok else 'FAIL'),name,detail)
 if not ok:fails.append(name)
main=(SRC/'MainActivity.kt').read_text(); player=(SRC/'Player.kt').read_text()
lx=(SRC/'Lx.kt').read_text(); speed=(SRC/'Speed.kt').read_text(); core=(SRC/'Core.kt').read_text()
gold=(SRC/'GoldPool.kt').read_text(); gradle=(ROOT/'app/build.gradle.kts').read_text()

print('== round1 成品索引常驻/点击零搜索零IO ==')
check('version 0.3.314/614','versionName = "0.3.314"' in gradle and 'versionCode = 614' in gradle)
check('成品索引常驻Map','private val finished=java.util.concurrent.ConcurrentHashMap<String,Reco.Result>()' in main)
check('后台重建全部成品','fun rebuildFinished' in main and 'pri.forEach{cat->modes.forEach' in main)
check('点击O(1)取成品','fun fetchFinished' in main and 'finished[finishedKey(cat,mode)]' in main)
check('旧seedDecide已撤(队首不对齐路径)','seedDecide' not in main)
seg=main[main.index('fun fetchCategory'):main.index('fun fetchMode')]
check('分类点击走成品','fetchFinished(ctx,cat,mode)' in seg)
segm=main[main.index('fun fetchMode'):main.index('@Composable fun App()')]
check('模式点击走成品','fetchFinished(ctx,"",mode)' in segm)
clickseg=main[main.index('fun playCategory'):main.index('fun onCategoryClick')]
check('点击链路无DB种子','Brain.nextSeed' not in clickseg and 'clickBatch' in clickseg)
check('onCategory移出点击链路',clickseg.index('fetchCategory')<clickseg.index('Brain.onCategory'))
check('成品候选过decide护栏','Brain.decide(ctx,cands,mode,cat' in main)
check('冷却过滤只读内存','fun isCooled(song:Song)=cooled(song)' in gold and 'GoldPool.isCooled' in main)
# 出单实测:用包内种子索引建162键成品表,测O(1)定位+轮换耗时(本地数据,非真机)
seed=json.loads((ROOT/'app/src/main/assets/first_tracks.json').read_text())['cats']
check('种子索引53分类x12首',len(seed)==53 and all(len(v)==12 for v in seed.values()),
 f'cats={len(seed)} total={sum(len(v) for v in seed.values())}')
finished={}
for cat,songs in seed.items():
 for mode in ('默认','熟悉','新鲜'): finished[f'{cat}|{mode}']=songs[:20]
for mode in ('默认','熟悉','新鲜'): finished[f'|{mode}']=seed['华语流行'][:30] if '华语流行' in seed else list(seed.values())[0]
times=[]
for i in range(3000):
 cat=list(seed)[i%53]; t0=time.perf_counter_ns()
 q=finished[f'{cat}|默认']; head=q[i%min(6,len(q))]; queue=q[q.index(head):]+q[:q.index(head)]
 times.append((time.perf_counter_ns()-t0)/1e6)
print(f' 出单定位+轮换 实测(实验室python): 中位{statistics.median(times):.3f}ms p95{sorted(times)[int(len(times)*0.95)]:.3f}ms max{max(times):.3f}ms')
check('出单毫秒级(实验室模型)',statistics.median(times)<1.0)

print('== round2 队首锁定/提前解析对齐/失败切备选预算 ==')
check('队首组队时锁定','private fun lockHead' in main and 'listOf(head)+backups+rest' in main)
check('备选优先不同音源','if(s.source==head.source)1 else 0' in main)
check('预解析目标=成品队首备选','fun finishedHeads' in main and 'RadioEngine.finishedHeads(app)' in player)
check('预解析不再按种子猜队首','seedSongs(app,cat).take(2)' not in player)
check('点击暂定解析=队列前3','onProvisional(decided.songs.take(3))' in main)
check('首曲短帽4秒不跨平台','noCross=true,budgetMs=4000' in player and 'if(noCross)' in lx)
check('过期平台不重烧','firstCap>0&&remain()>=1200' in lx)
check('软失败10分钟跳过','headRecentlyFailed' in player and '10*60*1000L' in player)
check('首曲等待封顶4秒','withTimeoutOrNull(1500)' in player and 'withTimeoutOrNull(2500)' in player
 and 'withTimeoutOrNull(3500)' not in player)
check('备选就绪1.5秒慢切','backupReady=queue.drop(index+1).take(3).any{s->cachedUrl(s)!=null}' in player)
check('后台补队列保留','ensureRefill()' in player and 'radioRefillFn' in main)
# 出声链路预算模型(上限,非真机):解析耗时L,备选已预解析就绪概率分开算
def old_sound(L,backup_ready):
 # 313:队首常非预解析目标,从零9秒预算;2.5慢切(备选就绪)或等到6秒再切+备选从零
 if L<=2500: return L
 if backup_ready: return 2500
 return 6000+min(L,9000)
def new_sound(L,head_cached,backup_ready):
 if head_cached: return 0  # 只剩Exo缓冲,模型不含
 if L<=1500: return L
 if backup_ready: return 1500
 if L<=4000: return L
 return 4000  # 封顶切备选(备选并行解析已跑~3.3秒,未就绪时再等其剩余,见下)
for L in (800,1500,2500,4000,6000):
 print(f' 解析{L}ms 旧(备选未就绪){old_sound(L,False)}ms 新队首缓存0ms 新未缓存备选就绪{new_sound(L,False,True)}ms 新双未就绪上限{new_sound(L,False,False)}ms+备选剩余')
check('新链路最坏等待<旧',new_sound(6000,False,False)<old_sound(6000,False))
print(' 局限:真实JS解析/Exo缓冲/网络须真机测;实验室代理403无法直连音源,不报真机秒数')

print('== round3 平台中文名/定稿UI未动/语法平衡 ==')
for code,name in [('wy','网易云'),('tx','QQ音乐'),('kg','酷狗音乐'),('kw','酷我音乐'),
                  ('mg','咪咕音乐'),('qs','汽水音乐'),('dt','电台'),('local','本地')]:
 check(f'平台中文 {code}->{name}',f'"{code}" to "{name}"' in speed)
check('已知平台中文名优先于JS声明','knownNames[code]?.let{return it}' in speed)
check('字母代码不显示','code.uppercase()' not in speed and 'return knownNames[code]?:code' not in speed)
check('排行榜初始名中文',all(f'Triple("{c}","{n}"' in core for c,n in
 [('wy','网易云'),('tx','QQ音乐'),('kg','酷狗音乐'),('kw','酷我音乐')]))
check('显示走srcLabel中文','srcLabel(song.source)' in main and 'platforms.map{it.name}' in main)
# 刷新锁死:声明解析/合并/标签三条显示路径全走displayName,英文声明名无入口覆盖
check('刷新声明解析锁中文','displayName(code,v.optString("name"))' in speed)
check('刷新合并锁中文',speed.count('displayName(p.code,p.name)')==2)
check('标签锁中文','return displayName(code,it.name)' in speed)
check('无JS名优先旧逻辑','JS 声明的名称优先' not in speed)
# 导航/定稿未动:与313备份比对导航关键串存在且本次改动文件清单受限
for kw in ['StarBar','NavGlyph','fun HomePage','fun SearchPage','fun LibraryPage','fun MinePage','fun PlayPage']:
 check(f'定稿页保留 {kw}',kw in main)
for f in SRC.glob('*.kt'):
 t=f.read_text()
 # 粗平衡:去字符串/注释后数括号(近似,防大括号丢失类构建失败)
 t2=re.sub(r'"(?:\\.|[^"\\])*"','""',t); t2=re.sub(r"'(?:\\.|[^'\\])'",'',t2); t2=re.sub(r'//.*','',t2)
 # Core.kt粗计数差+1/+1为313原有(已构建成功),字符串内括号所致;只验差值未扩大
 exp=1 if f.name=='Core.kt' else 0
 check(f'括号平衡 {f.name}',t2.count('{')-t2.count('}')==exp and t2.count('(')-t2.count(')')==exp,
  f"{{={t2.count('{')}/{t2.count('}')} (={t2.count('(')}/{t2.count(')')}")
print('RESULT','ALL PASS' if not fails else f'FAIL {fails}')
raise SystemExit(1 if fails else 0)
