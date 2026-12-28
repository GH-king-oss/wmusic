#!/usr/bin/env python3
"""0.3.293 实验室:过期/失效/高延迟线路快速换线模拟(注入场景,非真机)。
旧策略:首选平台独占9000ms预算,烧完才跨平台,剩<2500直接放弃,fast只试1家alt。
新策略:首选短帽3200(已知过期跳过)->搜索帽1800->alt每家帽2800取前3(真实解析延迟排序)
        ->剩余预算回首选兜底。总预算9000不变。"""
import re, sys

BUDGET=9000
def old(primary, search=700, alts=()):
    """primary/alts: (耗时ms, 成功?) 耗时>预算按预算截断=超时失败"""
    t=min(primary[0],BUDGET)
    if primary[1] and primary[0]<=BUDGET: return t,True
    if BUDGET-t<2500: return t,False          # 旧版直接放弃,不换平台
    t+=min(search,BUDGET-t-1500) if BUDGET-t>1500 else 0
    for ms,ok in list(alts)[:1]:              # fast只试1家
        if BUDGET-t<1200: break
        t+=min(ms,BUDGET-t)
        if ok and ms<=BUDGET-t+ms: return t,True
    return t,False

def new(primary, search=700, alts=(), plat_dead=False, plat_lat=-1, retry_primary=None):
    t=0
    cap=0 if plat_dead else (min(3200,max(2200,int(plat_lat*1.8))) if plat_lat>0 else 3200)
    if cap>0:
        if primary[1] and primary[0]<=cap: return primary[0],True
        t+=min(primary[0],cap)                # 过期快报错立即走;慢/挂到帽即切
    if BUDGET-t>=1800:
        t+=min(search,1800)
        for ms,ok in list(alts)[:3]:
            if BUDGET-t<1000: break
            c=min(2800,BUDGET-t)
            if ok and ms<=c: return t+ms,True
            t+=min(ms,c)
    if BUDGET-t>=1500 and retry_primary is not None:
        ms,ok=retry_primary
        if ok and ms<=BUDGET-t: return t+ms,True
        t+=min(ms,BUDGET-t)
    return t,False

cases=[
 # 名, old入参, new入参
 ("酷我账号过期快报错400ms,网易900ms", ((400,False),700,[(900,True)]), ((400,False),700,[(900,True)])),
 ("深夜电台线路挂死无响应,网易900ms", ((99999,False),700,[(900,True)]), ((99999,False),700,[(900,True)])),
 ("首选慢成功6000ms,网易900ms",     ((6000,True),700,[(900,True)]),  ((6000,True),700,[(900,True)])),
 ("首选正常1800ms(不回归)",        ((1800,True),700,[(900,True)]),  ((1800,True),700,[(900,True)])),
 ("首选2500ms(2-3秒达标区不误切)",  ((2500,True),700,[(900,True)]),  ((2500,True),700,[(900,True)])),
 ("已知过期冷却中,下一首直接换平台", ((400,False),700,[(900,True)]),  ((400,False),700,[(900,True)])),
 ("alt第一家也过期300ms,第二家800ms",((99999,False),700,[(300,False),(800,True)]),((99999,False),700,[(300,False),(800,True)])),
 ("跨平台无此歌,回首选兜底2000ms",  ((99999,False),700,[]),           ((99999,False),700,[])),
]
print(f"{'场景':38s} {'旧':>14s} {'新':>14s}")
fails=0
for i,(name,o,n) in enumerate(cases):
    ot,ook=old(*o)
    kw={}
    if i==5: kw['plat_dead']=True
    if i==7: kw['retry_primary']=(2000,True)
    nt,nok=new(*n,**kw)
    print(f"{name:38s} {ot:6d}ms {'出歌' if ook else '失败':4s} {nt:6d}ms {'出歌' if nok else '失败':4s}")
    if i==0 and not (nok and nt<=ot): fails+=1  # 快报错旧版也能换;收益在记账后下一首(场景6)
    if i in (1,2,5,6) and not (nok and nt<ot): fails+=1
    if i in (3,4) and not (nok and nt==ot): fails+=1   # 正常线路零回归
    if i==7 and not nok: fails+=1

# 记账模拟:过期源旧账 vs 新账排序
class Stat:
    def __init__(s): s.lat,s.succ,s.dead=400.0,0.95,False   # 曾经很快的酷我源
    def old_fail(s): s.succ*=0.7                            # 旧:lat不动
    def new_expired(s): s.succ*=0.25; s.lat=s.lat*0.5+4000; s.dead=True
    def score_old(s): return s.lat+(1-s.succ)*3000
    def score_new(s): return s.lat+(1-s.succ)*4000+(60000 if s.dead else 0)
healthy=1650.0  # 健康源排序分
a=Stat(); a.old_fail(); print(f"\n过期一次后排序分 旧={a.score_old():.0f}(仍排健康源{healthy:.0f}前={a.score_old()<healthy})",end=" ")
b=Stat(); b.new_expired(); print(f"新={b.score_new():.0f}(垫底={b.score_new()>healthy})")
if not (a.score_old()<healthy and b.score_new()>healthy): fails+=1
# 慢失败记真实耗时:lat 800的源连续3次超时3200ms
lat=800.0
for _ in range(3): lat=lat*0.6+3200*0.4
print(f"慢源3次超时后 latEWMA 旧=800(不记) 新={lat:.0f}(沉底)")
if lat<2000: fails+=1

# 过期分类正则:从Lx.kt原文提取验证
kt=open('app/src/main/java/com/wmusic/app/Lx.kt').read()
m=re.search(r'expiredRe=Regex\("(.+?)"\+',kt,re.S)
pat=''.join(re.findall(r'"([^"]*)"',kt[m.start():kt.index('IGNORE_CASE',m.start())]))
rx=re.compile(pat,re.I)
def kind(msg,ms=0):
    if '链接失效' in msg: return 1
    if rx.search(msg): return 2
    if '超时' in msg or ms>=3000: return 1
    return 0
tests=[("酷我账号已过期，请重新登录",2),("token expired",2),("HTTP 401 Unauthorized",2),
       ("该歌曲为VIP专享",2),("cookie失效",2),("链接失效(403)",1),
       ("超时（接口无响应或已失效）",1),("音源无返回（可能不支持该平台或音质）",0)]
for msg,want in tests:
    got=kind(msg); print(f"分类 {msg!r}: {got} 期望{want} {'OK' if got==want else 'FAIL'}")
    if got!=want: fails+=1

print("\nRESULT:", "ALL PASS" if fails==0 else f"{fails} FAIL")
sys.exit(1 if fails else 0)
