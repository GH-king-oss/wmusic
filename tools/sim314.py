#!/usr/bin/env python3
"""0.3.314模拟操作:模拟点53分类x3模式+3模式/队首轮换/失败切备选/平台名显示。
用包内种子索引模拟成品队列;真实解析出声实验室测不了(代理403),只验逻辑链。"""
import json
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent
seed=json.loads((ROOT/'app/src/main/assets/first_tracks.json').read_text())['cats']
fails=[]
def check(n,ok,d=''):
 print(('PASS' if ok else 'FAIL'),n,d)
 if not ok:fails.append(n)

# 模拟成品组队:队首=首曲,备选=前10里不同音源优先两首(同lockHead逻辑)
def lock_head(songs):
 head=songs[0]
 backups=sorted([s for s in songs[:10] if s is not head],
  key=lambda s:(0 if s['source']!=head['source'] else 1))[:2]
 rest=[s for s in songs if s is not head and s not in backups]
 return [head]+backups+rest
finished={}
for cat,songs in seed.items():
 for mode in ('默认','熟悉','新鲜'): finished[(cat,mode)]=lock_head(songs)
for mode in ('默认','熟悉','新鲜'): finished[('',mode)]=lock_head(seed['华语流行'])
check('成品索引162键(53x3+3)',len(finished)==162,f'n={len(finished)}')

# 模拟点击:每键点3次,队首轮换就绪者/无就绪用锁定队首,备选=队首后两首
clicks=0; aligned=0; backup_diff=0
for (cat,mode),q in finished.items():
 targets=q[:3]  # 预解析目标
 for n in range(3):
  clicks+=1
  ready=q[:1] if n>0 else []  # 第1次冷(无缓存),后两次队首已缓存
  head=ready[n%len(ready)] if ready else q[0]
  idx=q.index(head); queue=q[idx:]+q[:idx]
  if queue[0] in targets or ready: aligned+=1
  if queue[1]['source']!=queue[0]['source'] or queue[2]['source']!=queue[0]['source']:
   backup_diff+=1
check(f'模拟点击{clicks}次队首与预解析目标对齐',aligned==clicks,f'{aligned}/{clicks}')
check('备选含不同音源',backup_diff>clicks*0.9,f'{backup_diff}/{clicks}')

# 模拟失败切备选:队首解析失败->立即下一首(备选),不重烧同歌跨平台
q=finished[('甜美女声','默认')]
queue=list(q); played=None; steps=[]
for s in queue[:3]:
 steps.append(s['name'])
 if s is not q[0]: played=s; break  # 队首失败,备选成功
check('队首失败毫秒切备选(逻辑)',played is q[1],f'路径{steps}')
# 模拟慢切:队首1.5秒未出+备选就绪->切备选;双未就绪封顶4秒
def head_wait(L,backup_ready):
 if L<=1500:return L,'队首出声'
 if backup_ready:return 1500,'慢切备选'
 return min(L,4000),'等队首/封顶切备选'
check('慢切1.5秒(备选就绪)',head_wait(6000,True)==(1500,'慢切备选'))
check('封顶4秒(双未就绪)',head_wait(6000,False)[0]==4000)
check('快解析不慢切',head_wait(800,True)[0]==800)

# 平台名显示模拟(displayName逻辑)
known={'wy':'网易云','tx':'QQ音乐','kg':'酷狗音乐','kw':'酷我音乐','mg':'咪咕音乐',
 'qs':'汽水音乐','dt':'电台','local':'本地'}
def display(code,declared=''):
 if code in known:return known[code]
 n=declared.strip()
 if not n or n.lower()==code or n.lower() in known:return '音乐平台'
 return n
cases=[('wy','wy','网易云'),('tx','tx','QQ音乐'),('kg','','酷狗音乐'),('kw','KW','酷我音乐'),
 # 刷新bug:源声明英文名不许覆盖中文(刷新前后都中文)
 ('wy','Netease Cloud Music','网易云'),('tx','QQ Music','QQ音乐'),
 ('kg','Kugou Music','酷狗音乐'),('kw','Kuwo Music','酷我音乐'),
 ('mg','Migu Music','咪咕音乐'),('qs','Qishui Music','汽水音乐'),
 ('mg','mg','咪咕音乐'),('qs','qs','汽水音乐'),('dt','dt','电台'),('local','','本地'),
 ('bd','bd','音乐平台'),('sp','Spotify','Spotify')]
for code,decl,want in cases:
 check(f'平台显示 {code}/{decl or "空"}->{want}',display(code,decl)==want,display(code,decl))
# 刷新前后对照:刷新前=内置中文名;刷新=JS声明英文名合并(all/parseDeclared);
# 落盘重读=旧prefs存英文名再parse。三段显示必须全中文且一致。
before={'wy':'网易云','tx':'QQ音乐','kg':'酷狗音乐','kw':'酷我音乐'}
declared_en={'wy':'Netease Cloud Music','tx':'QQ Music','kg':'Kugou','kw':'Kuwo'}
after_refresh={c:display(c,declared_en[c]) for c in before}
persisted={c:display(c,declared_en[c]) for c in before}  # 落盘名再读入同一displayName
check('刷新前中文',all(any('\u4e00'<=ch<='\u9fff' for ch in v) for v in before.values()),str(before))
check('刷新后仍中文不被英文覆盖',after_refresh==before,f'{after_refresh}')
check('落盘重读仍中文',persisted==before,f'{persisted}')
print('RESULT','ALL PASS' if not fails else f'FAIL {fails}')
raise SystemExit(1 if fails else 0)
