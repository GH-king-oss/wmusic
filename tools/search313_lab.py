#!/usr/bin/env python3
"""0.3.313新增:搜索接通JS声明的四平台外平台(mg/qs等)实验室三遍。
局限:实验室出口代理403,咪咕/汽水接口直连失败(实测curl空回),真实出歌须真机验;
汽水PC搜索上游可能要求a_bogus签名,未签名空回不报错。本脚本用公开接口文档形状的
fixture镜像Kotlin解析+声明集过滤模拟,不冒充真机搜索结果。"""
import json
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent;SRC=ROOT/'app/src/main/java/com/wmusic/app'
core=(SRC/'Core.kt').read_text();speed=(SRC/'Speed.kt').read_text();lx=(SRC/'Lx.kt').read_text()
main=(SRC/'MainActivity.kt').read_text()
fails=[]
def check(n,ok,d=''):
 print(('PASS' if ok else 'FAIL'),n,d)
 if not ok:fails.append(n)

print('== round1 声明集过滤模拟(镜像searchJobs) ==')
KNOWN=['kg','wy','tx','kw','mg','qs']
def jobs(declared):
 d=set(declared)-{'dt','local'}
 if not d:return KNOWN[:4]
 return [c for c in KNOWN if c in d]+sorted(d-set(KNOWN))
check('六源声明搜六平台',jobs(['kg','wy','tx','kw','mg','qs','dt'])==KNOWN)
check('只声明mg只搜mg(旧版误搜四平台漏mg)',jobs(['mg'])==['mg'])
check('只声明qs只搜qs',jobs(['qs','dt'])==['qs'])
check('没声明mg/qs不搜mg/qs',jobs(['kg','wy'])==['kg','wy'])
check('无音乐声明四平台兜底',jobs(['dt'])==KNOWN[:4] and jobs([])==KNOWN[:4])
check('未知声明平台也进jobs(搜声明自带歌)',jobs(['kg','bd'])==['kg','bd'])
# 启用集过滤镜像declaredCodes
by_file={'a.js':{'kg','mg'},'b.js':{'qs'},'c.js':{'dt'}}
def declared_codes(enabled):
 return set().union(*[v for k,v in by_file.items() if enabled is None or k in enabled]) if by_file else set()
check('停用b后qs声明不算数','qs' not in declared_codes({'a.js','c.js'}))
check('启用集未同步按全部算','qs' in declared_codes(None))

print('== round2 mg/qs解析fixture(镜像parseMg/parseQs) ==')
mg_fix=json.dumps({"songResultData":{"result":[
 {"copyrightId":"60054701934","name":"晴天","singers":[{"name":"周杰伦"}],
  "albums":[{"name":"叶惠美"}],"imgItems":[{"img":"https://img.example/mg.jpg"}],"duration":269},
 {"id":"60054701935","name":"稻香","singers":[{"name":"周杰伦"},{"name":"杨瑞代"}],
  "albums":[],"imgItems":[],"duration":223000},
 {"name":"无id跳过","singers":[],"albums":[],"imgItems":[],"duration":10}]}})
def parse_mg(j):
 out=[]
 for o in json.loads(j).get('songResultData',{}).get('result',[]):
  cid=o.get('copyrightId') or o.get('id') or ''
  if not cid:continue
  dur=o.get('duration',0);dur=dur//1000 if dur>3600 else dur
  out.append((cid,o.get('name',''),'、'.join(s['name'] for s in o.get('singers',[])),dur))
 return out
r=parse_mg(mg_fix)
check('mg解析2首 id=copyrightId',len(r)==2 and r[0][0]=='60054701934',str(r))
check('mg多歌手拼接+毫秒时长归一',r[1][2]=='周杰伦、杨瑞代' and r[1][3]==223)
qs_fix=json.dumps({"data":{"tracks":[
 {"id":"7350000000000000001","name":"晴天","artists":[{"name":"周杰伦"}],
  "album":{"name":"叶惠美","url_cover":{"urls":["https://img.example/qs.jpg"]}},"duration":269000},
 {"track":{"id":7350000000000000002,"title":"稻香","artist":{"name":"周杰伦"},
  "album":{"name":"魔杰座"},"duration":223}},
 {"id":"","name":"无id跳过"}]}})
def parse_qs(j):
 if not j.strip():return []
 root=json.loads(j);data=root.get('data',root)
 arr=data.get('tracks') or data.get('list') or root.get('tracks') or []
 out=[]
 for o in arr:
  o=o.get('track',o);sid=str(o.get('id') or '')
  if not sid or sid=='0':continue
  dur=o.get('duration',0);dur=dur//1000 if dur>3600 else dur
  out.append((sid,o.get('name') or o.get('title',''),dur))
 return out
r=parse_qs(qs_fix)
check('qs解析2首 长id保字符串',len(r)==2 and r[0][0]=='7350000000000000001',str(r))
check('qs track包裹层+毫秒时长',r[1][1]=='稻香' and r[0][2]==269)
check('qs签名空回解析为空不崩',parse_qs('')==[] and parse_qs('{}')==[])

print('== round3 代码回归/未动路径 ==')
check('searchJobs含mg/qs+未知平台','"mg" to {searchMg' in core and '"qs" to {searchQs' in core
 and 'searchDeclared(code,keyword)' in core)
check('两处搜索共用searchJobs',core.count('val jobs=searchJobs(keyword,page,tmo)')==2)
check('旧allow写死四平台已删','declared.none{it in setOf("kg","wy","tx","kw")}' not in core)
check('线程池按jobs数不写死4','newFixedThreadPool(maxOf(1,jobs.size))' in core)
check('缓存键含声明集','declaredCodes().sorted()' in core)
check('只搜JS声明平台文案保留','只搜JS声明平台' in core)
check('启用集同步两处','PlatformRegistry.setEnabledFiles' in lx and lx.count('setEnabledFiles')>=2)
check('declaredCodes只算启用源','en==null||it.key in en' in speed)
check('mg解析与Lx songmid/copyrightId对齐','"mg"->{put("songmid",song.id);put("copyrightId",song.id)}' in lx)
check('导航未动(帧数照旧)','frameCount=if(shown==Tab.PLAY)11 else 16' in main)
check('版本仍0.3.313/613','versionName = "0.3.313"' in (ROOT/'app/build.gradle.kts').read_text()
 and 'versionCode = 613' in (ROOT/'app/build.gradle.kts').read_text())
for f,t in [('Core.kt',core),('Speed.kt',speed),('Lx.kt',lx)]:
 check(f'{f}括号平衡',t.count('{')==t.count('}'),f"{t.count('{')}/{t.count('}')}")
print('FAILURES',fails);raise SystemExit(1 if fails else 0)
