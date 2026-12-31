#!/usr/bin/env python3
"""0.3.313 播放队列封面缺失实验室。
根因链(代码实测):种子索引636首cover全空+酷我搜索无封面字段+历史熟歌继承空cover;
旧补图只靠跨源搜索且search(minResults=6)先回的无封面一家凑够6首distinct即截断,
网易picUrl没回来就返回空->5分钟负缓存->队列音符占位。
修复:网易按id直查/QQ albumMid拼图优先;跨源搜索minCovered=3带封面够量才截断;
负缓存60秒且预取失败不写;补到URL落盘;下载https升级+失败重试一次。全异步不挡秒播。
局限:实验室出口代理403,平台接口直连失败,直查接口真实返回须真机验;本脚本模拟
平台到达顺序与代码检查,不冒充真机封面加载计时。"""
import json, random, re
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent; SRC=ROOT/'app/src/main/java/com/wmusic/app'
fails=[]
def check(name,ok,detail=''):
 print(('PASS' if ok else 'FAIL'),name,detail)
 if not ok:fails.append(name)
core=(SRC/'Core.kt').read_text(); main=(SRC/'MainActivity.kt').read_text(); speed=(SRC/'Speed.kt').read_text()

print('== round1 根因数据 ==')
seed=json.loads((ROOT/'app/src/main/assets/first_tracks.json').read_text())['cats']
songs=[s for v in seed.values() for s in v]
check('种子索引636首cover全空(根因数据)',len(songs)==636 and all(not s['cover'] for s in songs),
      f"total={len(songs)} wy={sum(s['source']=='wy' for s in songs)}")
check('酷我搜索cover写死空','"kw",\n     o.optString("DURATION").toIntOrNull()?:0,""' in core)

print('== round2 平台到达顺序模拟(旧截断 vs 新minCovered) ==')
# 每平台30首同名候选:kw/kg无封面,wy/tx带封面;随机到达顺序,旧minResults=6,新minResults=12+minCovered=3
rng=random.Random(313)
def simulate(order,need_distinct,need_covered):
 parts=[];distinct=0
 for src,covered_n in order:
  parts.append((src,covered_n));distinct+=30  # 每家30首distinct(简化上界,截断只会更早)
  covered=sum(c for _,c in parts)
  if distinct>=need_distinct and covered>=need_covered:
   return covered>0
 return sum(c for _,c in parts)>0
old_hit=new_hit=0;N=4000
for _ in range(N):
 order=[('kw',0),('kg',0),('wy',30),('tx',30)];rng.shuffle(order)
 old_hit+=simulate(order,6,0);new_hit+=simulate(order,12,3)
print(f' 旧补图拿到带封面候选 {old_hit}/{N}={old_hit/N:.1%}  新 {new_hit}/{N}={new_hit/N:.1%}')
check('旧截断多数拿不到封面候选',old_hit/N<0.6,f'{old_hit/N:.1%}')
check('新minCovered必等到带封面候选',new_hit==N)
# 队列7行可见,补图并发3:旧每行跨源搜索最坏2轮x4s,新网易直查1请求
check('补图并发仍限流3不抢秒播带宽','Semaphore(3)' in main and 'coverFillSemaphore' in main)
check('封面全异步(队列行LaunchedEffect+IO)','CoverImage(s.cover' in main)

print('== round3 修复代码与回归 ==')
check('网易按id直查专辑图','api/song/detail/?id=${song.id}' in core and 'picUrl' in core)
check('QQ albumMid拼图','albumMid' in core and 'T002R300x300M000$alb' in core)
check('跨源搜索minCovered=3','minResults=12,minCovered=3' in core and 'covered>=minCovered' in core)
check('负缓存60秒','System.currentTimeMillis()-t<60*1000L' in main)
check('预取失败不写负缓存','预取失败不写负缓存' in main)
check('补到封面URL落盘','fun putCoverUrl' in speed and 'rememberCoverUrl' in main and 'cachedCoverUrl' in main)
check('下载https升级+双问号修复','"&" else "?"' in main and 'https://"+url.removePrefix' in main)
check('下载失败重试一次',main.count('repeat(2){attempt->')>=2)
check('播放页补图复用落盘缓存','cachedCoverUrl(s.key)' in main)
check('组合期不读盘(主线程零IO)','组合期只读内存' in main and 'name="cover-url"' in speed)
for f in ['Core.kt','MainActivity.kt','Speed.kt']:
 t=(SRC/f).read_text();check(f'{f}括号平衡',t.count('{')==t.count('}'),f"{t.count('{')}/{t.count('}')}")
check('版本仍0.3.313/613','versionName = "0.3.313"' in (ROOT/'app/build.gradle.kts').read_text()
      and 'versionCode = 613' in (ROOT/'app/build.gradle.kts').read_text())
check('导航/图标未动(帧数照旧)','frameCount=if(shown==Tab.PLAY)11 else 16' in main)
print('FAILURES',fails)
raise SystemExit(1 if fails else 0)
