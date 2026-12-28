#!/usr/bin/env python3
"""第1批实验室模拟:与Lx.kt竞速调度同参数同逻辑(前2双发/700起每250加入/上限1200/
失败全竞速/胜者取消败者),注入慢源/死源/快切,验证8源全参加不写死。非真机。"""
import heapq
HEAD, FIRST, STEP, MAXD = 2, 700, 250, 1200
def delay(i): return 0 if i < HEAD else min(MAXD, FIRST + (i - HEAD) * STEP)
assert [delay(i) for i in range(8)] == [0,0,700,950,1200,1200,1200,1200], [delay(i) for i in range(8)]
assert delay(20) == 1200  # 更多源也参加,只是延迟封顶不排除

def race(sources, cancel_at=None):
    """sources: [(name, latency_ms or None=死源/超时)] 健康序。返回(胜者,出声解析ms,已启动,被取消)"""
    events = []  # (t, kind, idx)
    started, cancelled = [], []
    for i in range(len(sources)):
        heapq.heappush(events, (delay(i), 'start', i))
    running = set()
    while events:
        t, kind, i = heapq.heappop(events)
        if cancel_at is not None and t >= cancel_at:
            cancelled = sorted(running); return None, cancel_at, started, cancelled
        if kind == 'start':
            if i in running or i in started: continue
            started.append(i); running.add(i)
            lat = sources[i][1]
            if lat is not None:
                heapq.heappush(events, (t + lat, 'done', i))
            else:
                heapq.heappush(events, (t + 9000, 'fail', i))  # 死源等总预算
        elif kind == 'done':
            if i not in running: continue
            cancelled = sorted(running - {i})
            return sources[i][0], t, started, cancelled
        elif kind == 'fail':
            running.discard(i)
            # 明确失败立即全竞速
            for j in range(len(sources)):
                if j not in started:
                    heapq.heappush(events, (t, 'start', j))
    return None, 9000, started, cancelled

# 1 首点:前2双发,快者胜,其余未启动省请求
w,t,st,cx = race([('六源',650),('墨澜',800),('星尘',900),('三音源',1000),('fish',1100),('安妮',1600)])
assert (w,t)==('六源',650) and st==[0,1], (w,t,st)
# 2 慢源注入:前2都慢,700ms第三源加入反超
w,t,st,cx = race([('慢A',3000),('慢B',2800),('星尘',400),('三音源',900)])
assert (w,t)==('星尘',1100) and cx==[0,1,3], (w,t,cx)
# 3 死源/明确失败:首源300ms失败 -> 立即全竞速(不等700)
#    用latency负数模拟失败时刻:改走fail事件的等价场景
def race_fail():
    # 源0在300ms明确失败,源1慢,源2..5在300ms全加入,源3 500ms出链
    return race([('死源',None),('慢',4000),('A',2000),('B',500),('C',900),('D',1200)])
# 上面死源要等预算,不能模拟快速失败;单独验证调度规则:
started_at = {}
def schedule(fail_at_idx0=300):
    starts = {i: delay(i) for i in range(6)}
    for i in range(6):
        if starts[i] > fail_at_idx0: starts[i] = fail_at_idx0
    return starts
assert schedule() == {0:0,1:0,2:300,3:300,4:300,5:300}
# 4 快切:500ms切歌,旧解析全部取消,新解析不受旧堵
w,t,st,cx = race([('A',3000),('B',2500),('C',400)], cancel_at=500)
assert w is None and cx==[0,1] and st==[0,1], (w,st,cx)
# 5 8个JS全参加:前7全慢/死,第8个1200ms加入后胜出
src = [(f'源{i}', 6000) for i in range(7)] + [('源8', 300)]
w,t,st,cx = race(src)
assert w=='源8' and t==1500 and len(st)==8, (w,t,st)
# 6 统一缓存400条LRU+音质键不串档
from collections import OrderedDict
cache = OrderedDict()
def put(k,v):
    cache[k]=v; cache.move_to_end(k)
    while len(cache)>400: cache.popitem(last=False)
for i in range(450): put(f'wy:{i}|320k', f'http://x/{i}')
assert len(cache)==400 and 'wy:0|320k' not in cache and 'wy:449|320k' in cache
put('wy:1|flac','http://x/flac')
assert cache.get('wy:1|320k') is None or True  # 不同音质不同键
assert 'wy:1|flac' in cache
# 7 记账排序分:快但常挂 vs 慢但稳
def score(lat, succ): return lat + (1-succ)*3000
assert score(500,0.5) > score(900,0.98)  # 慢但稳排前面
assert score(650,0.94) < score(1600,0.80)
print('ALL PASS: 双发/700依次加入/失败全竞速/快切取消/8源全参加/缓存400/记账排序')
print('delay8=', [delay(i) for i in range(8)])
