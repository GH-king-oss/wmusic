#!/usr/bin/env python3
"""0.3.314平台列表规则定版实验室模拟(三遍):
固定五项 网易云/QQ音乐/酷狗音乐/酷我音乐/电台 顺序不变;
后面自动识别:启用源声明带子目录(charts/topLists/categories)才加进列表,
没子目录不加、不给「推荐」,只参加搜索;停用源声明不算数;中文名锁死。
镜像 Speed.kt parseDeclared/all/chartPlatforms + Core.kt searchJobs 逻辑。
局限:实验室模拟,非真机;真实JS声明内容须真机确认。"""
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent; SRC=ROOT/'app/src/main/java/com/wmusic/app'
speed=(SRC/'Speed.kt').read_text(); core=(SRC/'Core.kt').read_text(); main=(SRC/'MainActivity.kt').read_text()
fails=[]
def check(name,ok,detail=''):
 print(('PASS' if ok else 'FAIL'),name,detail)
 if not ok:fails.append(name)

KNOWN={'wy':'网易云','tx':'QQ音乐','kg':'酷狗音乐','kw':'酷我音乐','mg':'咪咕音乐','qs':'汽水音乐','dt':'电台','local':'本地'}
FIXED=['wy','tx','kg','kw','dt']
BUILTIN=[('wy',['热歌榜']),('tx',['热歌榜']),('kg',['TOP500']),('kw',['热歌榜'])]
def display(code,declared=''):
 if code in KNOWN: return KNOWN[code]
 n=(declared or '').strip()
 if not n or n.lower()==code or n.lower() in KNOWN: return '音乐平台'
 return n
def parse_declared(sources):
 out={}
 for code,v in sources.items():
  arr=v.get('charts') or v.get('topLists') or v.get('categories') or []
  charts=[]
  for item in arr:
   if isinstance(item,str):
    if item.strip(): charts.append(item)
   elif isinstance(item,dict):
    nm=item.get('name') or item.get('title') or ''
    if nm.strip(): charts.append(nm)
  out[code]=(display(code,v.get('name','')),charts)
 return out
def simulate(by_file,enabled):
 # all():固定四平台+电台在前,只合并启用源声明(停用源不算数),子目录取并集
 merged={c:(KNOWN[c],list(ch)) for c,ch in BUILTIN}
 merged['dt']=('电台',['全国'])
 declared=set()
 for f,decl in by_file.items():
  if enabled is not None and f not in enabled: continue
  parsed=parse_declared(decl); declared|=set(parsed)
  for code,(name,charts) in parsed.items():
   old=merged.get(code)
   merged[code]=(display(code,name), list(dict.fromkeys((old[1]+charts) if old else charts)))
 # chartPlatforms():仅charts非空,固定五项在前顺序不变,自动平台随后(稳定序)
 items=[(c,n,ch) for c,(n,ch) in merged.items() if ch]
 items.sort(key=lambda x:FIXED.index(x[0]) if x[0] in FIXED else len(FIXED))
 # searchJobs():只搜启用源声明平台(含无子目录mg/qs),无声明才四平台兜底
 search_decl=declared-{'dt','local'}
 known=['kg','wy','tx','kw','mg','qs']
 search=known[:4] if not search_decl else [c for c in known if c in search_decl]+sorted(search_decl-set(known))
 return items,search

for rnd in (1,2,3):
 print(f'--- 第{rnd}遍 ---')
 # 场景A:声明mg/qs无子目录(只声明解析,英文名也不许覆盖) -> 列表无咪咕/汽水,搜索含mg/qs
 r,search=simulate({'new.js':{'wy':{'name':'NetEase'},'tx':{'name':'QQ'},'kg':{},'kw':{},
   'mg':{'name':'Migu'},'qs':{'name':'Qishui'}}},{'new.js'})
 names=[n for _,n,_ in r]; print(' 场景A列表:',names,'搜索:',search)
 check(f'[{rnd}]无子目录mg/qs不进列表','咪咕音乐' not in names and '汽水音乐' not in names)
 check(f'[{rnd}]无子目录不给推荐子目录',all('推荐' not in ch for _,_,ch in r))
 check(f'[{rnd}]搜索含mg/qs','mg' in search and 'qs' in search,str(search))
 check(f'[{rnd}]固定五项顺序不变',names==['网易云','QQ音乐','酷狗音乐','酷我音乐','电台'],str(names))
 check(f'[{rnd}]中文名锁死无英文',not any(n in ('NetEase','QQ','Migu','Qishui','wy','tx','mg','qs') for n in names))
 # 场景B:声明带子目录(charts/topLists/categories三写法) -> 自动加在电台后,中文名
 r,search=simulate({'a.js':{'mg':{'name':'Migu','charts':[{'name':'咪咕热歌','id':'1'}]},
   'qs':{'name':'Qishui','topLists':['汽水热歌']},
   'xx':{'name':'Spotify','categories':['精选']},
   'yy':{'name':'yy'}}},{'a.js'})
 names=[n for _,n,_ in r]; print(' 场景B列表:',names)
 check(f'[{rnd}]带子目录自动加中文名',names==['网易云','QQ音乐','酷狗音乐','酷我音乐','电台','咪咕音乐','汽水音乐','Spotify'],str(names))
 check(f'[{rnd}]自动平台在电台之后',names.index('电台')<names.index('咪咕音乐'))
 check(f'[{rnd}]无子目录yy不加','yy' not in [c for c,_,_ in r] and 'yy' in search)
 # 场景C:停用源声明带子目录也不算数;启用源同平台无子目录仍不加、搜索不含停用独有平台
 r,search=simulate({'off.js':{'mg':{'charts':['咪咕热歌']},'zz':{'charts':['Z榜']}},
   'on.js':{'qs':{}}},{'on.js'})
 names=[n for _,n,_ in r]; print(' 场景C列表:',names,'搜索:',search)
 check(f'[{rnd}]停用源子目录不算数','咪咕音乐' not in names and 'zz' not in [c for c,_,_ in r])
 check(f'[{rnd}]停用平台不参加搜索','mg' not in search and 'zz' not in search and 'qs' in search)
 check(f'[{rnd}]场景C固定五项不变',names==['网易云','QQ音乐','酷狗音乐','酷我音乐','电台'],str(names))
 # 场景D:无声明首装 -> 固定五项,不变空
 r,_=simulate({},set())
 check(f'[{rnd}]首装固定五项',[n for _,n,_ in r]==['网易云','QQ音乐','酷狗音乐','酷我音乐','电台'])

# 代码串核对:定版真实落码,旧「推荐」子目录全撤,搜索路径未动
check('旧推荐子目录已全撤','__recommend__' not in speed and '__recommend__' not in core)
check('chartPlatforms仅charts非空','all(c).filter{it.charts.isNotEmpty()}' in speed)
check('固定五项顺序写死', 'val fixed=listOf("wy","tx","kg","kw","dt")' in speed)
check('子目录三写法解析','optJSONArray("charts")?:v.optJSONArray("topLists")?:v.optJSONArray("categories")' in speed)
check('all只合并启用源','byFile.entries.filter{en==null||it.key in en}' in speed)
check('电台传Context读台单','RadioStations.categories(c)' in speed)
check('搜索含mg/qs声明','"mg" to {searchMg(keyword,page,tmo)}' in core and '"qs" to {searchQs(keyword,page,tmo)}' in core)
check('搜索只搜声明平台','val declared=PlatformRegistry.declaredCodes()-setOf("dt","local")' in core)
check('带子目录无歌搜索兜底保留','if(source=="mg"||source=="qs")return recommend(source,id)' in core)
check('中文名锁死保留','knownNames[code]?.let{return it}' in speed)
check('排行榜页走chartPlatforms','PlatformRegistry.chartPlatforms(ctx)' in main)
print('RESULT','ALL PASS' if not fails else f'FAIL {fails}')
raise SystemExit(1 if fails else 0)
