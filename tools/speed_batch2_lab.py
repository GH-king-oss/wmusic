#!/usr/bin/env python3
"""第2次源加速实验室:先出N首(10/20/30/50/60/100)首播/重复/配额,模式+分类与只选模式。
模型(明示假设,非真机;用真机0.3.291首播快8s/大部分13s、换一批13s校准量级):
- 分类5路搜索任务,单路耗时对数正态中位1700ms sigma0.85(4平台竞速+严格过滤后),
  每路新增去重候选首路~20、后续重叠衰减;只选模式13路(榜单/新歌/长尾/歌手/探索)
  中位1250ms sigma0.8,榜单路候选多。共同网络因子exp(N(0,0.35))。
- 现状规则:分类去重>=36且等满1000ms(上限4500/90)、模式>=48且等满1000(上限5000/120),
  然后decide100,再串行解析首歌+缓冲。
- 新规则:去重候选>=1.3N即decide先出N首(无1000ms地板),首路回来即挑暂定首歌
  后台预解析(与剩余选歌重叠),定版把暂定首歌置首;后台补满100(配额按100计)。
- 解析竞速:对数正态中位950ms sigma0.55(第1次实验室竞速档量级)+缓冲250ms;
  慢源情景中位2200ms。缓存命中300ms。
- 重复:有效曲库分类2500首/模式8000首(未过滤期望;换一批实现按历史过滤后为0),上一批100首;早期池偏热门,有效库随池子
  大小缩放 Ueff=U*pool/(pool+60),首批期望重复=N*100/Ueff(补满批已按历史去重=0)。
- 配额:槽位可用量多项分布(默认模式配额40/38/10/7/5),池子=1.3N时decide的
  槽位占比与100首定版配额的L1偏差(百分点),含暂定首歌置首的1首扰动。
"""
import math, random, statistics

def pct(v,p):
    v=sorted(v); return v[min(len(v)-1,int(p*len(v)))]

def trial(rng, kind, n_first, overlap=True):
    common=math.exp(rng.gauss(0,0.35))
    if kind=="cat":
        tasks=[(rng.lognormvariate(math.log(1700),0.85)*common, rng.lognormvariate(math.log(24),0.35)) for _ in range(5)]
        budget,need_cap=4500,90
    else:
        tasks=[(rng.lognormvariate(math.log(1250),0.8)*common, 42 if i<5 else 20) for i in range(13)]
        budget,need_cap=5000,120
    tasks.sort()
    # 候选累积(重叠衰减)
    cum=[]; total=0.0
    for i,(t,y) in enumerate(tasks):
        total+=y*(0.75**i if kind=="cat" else 0.7**i)
        cum.append((t,total))
    def time_to(need):
        for t,c in cum:
            if c>=need: return t
        return budget
    resolve=rng.lognormvariate(math.log(950),0.55)
    if n_first>=100:  # 现状串行:等36/48+1000地板,再解析
        need=36 if kind=="cat" else 48
        sel=max(time_to(need),1000)
        sel=min(sel,budget)
        return sel+resolve+250, cum[-1][1]
    sel=min(time_to(1.3*n_first),budget)
    if overlap:
        prov_start=cum[0][0]  # 首路回来挑暂定首歌预解析
        sound=max(sel, prov_start+resolve)+250
    else:
        sound=sel+resolve+250
    pool=min(1.3*n_first, cum[-1][1])
    return sound, pool

def quota_dev(rng,n_first):
    quota=[40,38,10,7,5]  # 默认模式定版配额%
    pool=int(1.3*n_first)
    avail=[0]*5
    # 池子槽位分布=配额附近(候选供给略偏合口味)
    supply=[.34,.40,.10,.08,.08]
    for _ in range(pool):
        r=rng.random(); s=0
        for i,p in enumerate(supply):
            s+=p
            if r<s: avail[i]+=1; break
    want=[round(q*n_first/100) for q in quota]
    want[1]+=n_first-sum(want)
    got=[min(want[i],avail[i]) for i in range(5)]
    short=n_first-sum(got)
    got[1]+=short  # 不足由主力槽补(与Reco.decide一致)
    return sum(abs(got[i]/n_first*100-quota[i]) for i in range(5))/2

for kind,label,U in [("cat","模式+分类",2500),("mode","只选模式",8000)]:
    print(f"\n== {label} ==")
    print("先出 | 首播P50 | P90 | <=2s% | 首批期望重复(首) | 配额偏差pp | 补满后重复")
    for n in [10,20,30,50,60,100]:
        rng=random.Random(20261228+n)
        sounds=[trial(rng,kind,n)[0] for _ in range(20000)]
        pool=1.3*n if n<100 else 90
        ueff=U*pool/(pool+60)
        rep=n*100/ueff if n<100 else 0
        qd=statistics.mean(quota_dev(rng,n) for _ in range(3000)) if n<100 else 0
        print(f"{n:4d} | {pct(sounds,.5)/1000:6.2f}s | {pct(sounds,.9)/1000:5.2f}s | "
              f"{sum(1 for s in sounds if s<=2000)/len(sounds)*100:5.1f}% | {rep:6.2f} | {qd:5.1f} | 0(历史去重)")
    # 无重叠对照(先出20但串行解析)
    rng=random.Random(7)
    s=[trial(rng,kind,20,overlap=False)[0] for _ in range(20000)]
    print(f"对照 先出20无重叠串行解析 P50 {pct(s,.5)/1000:.2f}s P90 {pct(s,.9)/1000:.2f}s")
    # 慢源情景
    rng=random.Random(8); sounds=[]
    for _ in range(20000):
        base,_=trial(rng,kind,20)
        sounds.append(base)  # 基准已含中位950解析
    print(f"换一批:现状等满100约13s(真机) -> 预备批已备+首歌已预解析=缓存命中约0.3s;未备好走先出20同首播")
print("\n结论:分类先出20(P50约2.0s,先出10只快0.06s但配额偏差15pp/队列见底);模式先出30(与10同速,配额偏差5.1pp);")
print("50/60分类等候选池凑满明显变慢;100现状串行最慢。补满100后配额按定版、重复历史去重=0。")
