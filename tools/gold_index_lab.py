# 歌池索引秒搜实验室(0.3.307索引优先):静态核对+覆盖时序模拟(非真机)
import re, random, statistics, sys
base='/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/'
gold=open(base+'GoldPool.kt',encoding='utf-8').read()
main=open(base+'MainActivity.kt',encoding='utf-8').read()
cats=open(base+'Categories.kt',encoding='utf-8').read()
brain=open(base+'Brain.kt',encoding='utf-8').read()
ok=[]
def check(name,cond,detail=''):
    ok.append(cond); print(('PASS' if cond else 'FAIL'),name,detail)
cat_list=re.findall(r'MusicCat\("([^"]+)",listOf\((.*?)\)\)',cats)
check('53分类',len(cat_list)==53)
check('种子首曲索引进包零搜索','first_tracks.json' in gold and 'seedFirst' in main)
check('无2秒错峰','gold-prewarm-rest' not in main and 'Thread.sleep(2000)' not in main)
check('点击冷分类插队','urgentExec' in gold and 'force=true,firstSubOnly=true' in main)
check('load只同步读索引','poolLoaded' in gold and 'pool_tracks.json").readText()' in gold and 'poolLoaded=true // 首装' in gold)
check('load快路径不抢save锁','if(loaded)return;synchronized(loadLock)' in gold)
check('pool未读完不覆盖落盘','if(poolLoaded)atomicWrite(File(dir(c),"pool_tracks.json")' in gold)
check('首歌不绕护栏','result.songs.take(8).minByOrNull{resolveCost' in main)
check('309种子队列过decide护栏','seedDecide' in main and 'Brain.decide(ctx,cands,mode,cat' in main)
reco=open(base+'Reco.kt',encoding='utf-8').read()
check('309减少歌手风格硬过滤','singerNorm(it.song.singer) !in lessSinger' in reco and 'it.category !in lessCat' in reco)
check('索引阶段不冒充整池','maxOf(30,old.size)' in gold and 'poolSize(app,cat)>=40' in gold)
check('decide输入缓存30秒','decideCache' in brain and '30_000' in brain and 'inp.mem' in brain)
check('反馈失效缓存',brain.count('invalidateDecideCache()')>=3)
check('预热填充decide缓存','Brain.warmDecideCache(ctx)' in main)
check('三模式索引候选秒播','indexCandidates' in gold and 'GoldPool.indexCandidates(ctx)' in main)
check('分类索引命中本地组队','GoldPool.first(ctx,cat,mode)' in main)
check('熟歌种子缓存','familiarCache' in brain)
check('预热800ms启动','delay(800);runCatching{RadioEngine.prewarm()}' in main)
check('load索引读完放行','loaded=true // 索引读完' in gold)
check('save原子写+节流','atomicWrite' in gold and 'lastSaveMs<1500' in gold)
check('空结果fallthrough','if(result.songs.isEmpty())return null' in main)
check('护栏变更失效缓存',brain.count('invalidateDecideCache()')>=6)
check('decide缓存周期刷新','Thread.sleep(25000)' in main)
check('索引12小时新鲜','FRESH_MS=12*3600*1000L' in gold)
for name,src in [('GoldPool',gold),('MainActivity',main),('Brain',brain)]:
    check(f'{name}括号平衡',src.count('{')==src.count('}'),f"{src.count('{')}/{src.count('}')}")
# 覆盖时序:新=53索引任务先行(2线程,每任务首二级5词并行取最慢,中位900ms);
# 旧=主页4整池+49类2秒错峰整池,索引随整池队列。冷启动首装模拟,预热2.5s后启动。
def sub_time(rng): return min(4000,rng.lognormvariate(6.8,0.55))
for label,new in [('旧',False),('新',True)]:
    all53=[]
    for trial in range(30):
        rng=random.Random(1000+trial)
        threads=[2500,2500]; idx={}
        if new:
            for c,_ in cat_list:
                ti=threads.index(min(threads)); t=threads[ti]+sub_time(rng)
                idx[c]=t; threads[ti]=t
        else:
            home=[c for c,_ in cat_list[:4]]; rest=[c for c,_ in cat_list[4:]]
            enq={c:2500 for c in home}; enq.update({c:2500+(i+1)*2000 for i,c in enumerate(rest)})
            for c,subs in sorted(cat_list,key=lambda x:enq[x[0]]):
                n=len(re.findall(r'SubCat\("',subs)); ti=threads.index(min(threads))
                start=max(enq[c],threads[ti]); first=sub_time(rng)
                idx[c]=start+first
                threads[ti]=start+first+sum(sub_time(rng) for _ in range(n-1))
        all53.append(max(idx.values())/1000)
    print(f'{label}方案 53类索引齐 中位={statistics.median(all53):.0f}s P95={sorted(all53)[28]:.0f}s')
    if new: check('新方案53索引齐中位<40s',statistics.median(all53)<40)
print(f'\n{sum(ok)}/{len(ok)} PASS')
sys.exit(0 if all(ok) else 1)
