#!/usr/bin/env python3
"""0.3.313新增:音源按钮漏字+新源CDN共存实验室三遍。
局限:实验室出口代理403,新源地址直连下载失败(实测),脚本内部名/真实解析
须真机验;本脚本镜像Kotlin身份/判重逻辑模拟操作,不冒充真机下载计时。"""
import hashlib,re
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent;SRC=ROOT/'app/src/main/java/com/wmusic/app'
main=(SRC/'MainActivity.kt').read_text();lx=(SRC/'Lx.kt').read_text()
fails=[]
def check(n,ok,d=''):
 print(('PASS' if ok else 'FAIL'),n,d)
 if not ok:fails.append(n)
print('== round1 按钮几何(漏字根因/修复) ==')
# 旧:Material3 Button默认左右内边距24dp;新:2dp,15sp四字约60dp(1sp~1dp宽/字)
for w in (320,360,393,430):
 btn=(w-32-20)/3
 old_text=btn-48; new_text=btn-4
 print(f' 屏宽{w}dp 每钮{btn:.1f}dp 旧文字区{old_text:.1f}dp 新文字区{new_text:.1f}dp 需约60dp(字体放大1.3需78dp)')
 check(f'{w}dp新文字区够四字',new_text>=60)
check('320dp旧文字区不够(漏字复现)',(320-32-20)/3-48<60)
check('三钮等分weight+小内边距+不换行',
 main.count('contentPadding=btnPad')==3 and 'PaddingValues(horizontal=2.dp,vertical=10.dp)' in main
 and main.count('softWrap=false,fontSize=15.sp')==3)
check('三钮文案完整',all(t in main for t in ['"在线导入"','"本地导入"','"全面测速"']))
print('== round2 共存身份模拟(镜像importScript/ensure/delete) ==')
def md5(s):return hashlib.md5(s.encode()).hexdigest()
class Src:
 def __init__(s,name,url,file,enabled=True):s.name,s.url,s.file,s.enabled=name,url,file,enabled
 def __repr__(s):return f'{s.name}<{s.url.split("/")[2] if s.url else "本地"}>'
def import_script(lst,name,script,url='',front=True):
 f=md5(name+url+script[:500])+'.js'
 old=next((i for i,x in enumerate(lst) if x.file==f or (url and x.url==url)),-1)
 src=Src(name,url or (lst[old].url if old>=0 else ''),f,lst[old].enabled if old>=0 else True)
 if old>=0:
  lst.pop(old);lst.insert(0 if front else min(old,len(lst)),src)
 elif front:lst.insert(0,src)
 else:lst.append(src)
 return src
S='/*lx*/'+'x'*600
lst=[]
import_script(lst,'六源合一',S,'https://hebijunge.github.io/musicfree-plugins/plugins/lx.plugin.js',front=False)
import_script(lst,'六源合一',S,'https://cdn.jsdelivr.net/gh/hebijunge/musicfree-plugins/plugins/lx.plugin.js',front=False)
import_script(lst,'六源合一',S,'https://fastly.jsdelivr.net/gh/hebijunge/musicfree-plugins/plugins/lx.plugin.js',front=False)
check('同名同内容三地址共存不覆盖',len(lst)==3 and len({x.file for x in lst})==3,str(lst))
import_script(lst,'音聚合',S,'https://cdn.jsdelivr.net/gh/pdone/lx-music-source@main/allinone/latest.js',front=False)
import_script(lst,'聚合源',S,'https://cdn.jsdelivr.net/gh/liuyunss/LX-source@master/juhe.js',front=False)
import_script(lst,'落雪',S,'https://cdn.jsdelivr.net/gh/moxi5445/lx-music-cloud@main/lx-cloud.js',front=False)
check('新源追加在后不抢位',lst[0].name=='六源合一' and len(lst)==6)
# 手动添加同一CDN地址:原位身份替换并提到最前,不新增重复条
import_script(lst,'六源合一',S+'v2','https://fastly.jsdelivr.net/gh/hebijunge/musicfree-plugins/plugins/lx.plugin.js',front=True)
check('手动重加同地址提最前不重复',len(lst)==6 and 'fastly' in lst[0].url)
# 手动更新(front=False)同一地址保持位置,只换自己
pos=next(i for i,x in enumerate(lst) if 'cdn.jsdelivr' in x.url and x.name=='六源合一')
import_script(lst,'六源合一',S+'v3','https://cdn.jsdelivr.net/gh/hebijunge/musicfree-plugins/plugins/lx.plugin.js',front=False)
check('手动更新保持原位',next(i for i,x in enumerate(lst) if 'cdn.jsdelivr' in x.url and x.name=='六源合一')==pos and len(lst)==6)
# 本地导入同内容:无地址身份与在线不同,共存且手动最前
import_script(lst,'六源合一',S,'',front=True)
check('本地同内容共存手动最前',len(lst)==7 and lst[0].url=='')
# 删除一条CDN:只删该条,其余同名保留
lst=[x for x in lst if not(x.name=='六源合一' and 'fastly' in x.url)]
check('删一条备用不连坐',len(lst)==6 and sum(x.name=='六源合一' for x in lst)==3)
print('== round3 内置清单/代码回归 ==')
builtins=re.findall(r'"([^"]+)" to "(https://[^"]+)"',lx[lx.index('val builtinSources'):lx.index('@Volatile private var builtinStarted')])
print(' 内置地址',len(builtins),'条:',[n for n,_ in builtins])
check('内置12地址无重复URL',len(builtins)==12 and len({u for _,u in builtins})==12)
for label in ['音聚合·cdn','音聚合·fastly','多合一·cdn','多合一·fastly','聚合源·cdn','聚合源·fastly','落雪·cdn','落雪·fastly']:
 check(f'新源内置 {label}',any(n==label for n,_ in builtins))
check('旧四源保留',all(any(n==x for n,_ in builtins) for x in ['六源合一','墨澜聚合音源','星尘音乐源','fish_music']))
check('按地址判重不按名字','sources(c).any{it.url==url}' in lx and 'exist=sources(c).firstOrNull{it.name==name}' not in lx)
check('身份含地址','Net.md5(name+url+script.take(500))' in lx)
check('删除按地址记标记','builtinSources.firstOrNull{it.second==s.url}' in lx)
check('添加地址自动下载JS本地','Net.getLimited(url.trim(),2_000_000)' in lx and 'scriptFile.readText()' in lx)
check('手动优先front','if(front)l.add(0,src)' in lx)
check('版本仍0.3.313/613','versionName = "0.3.313"' in (ROOT/'app/build.gradle.kts').read_text())
for f in ['MainActivity.kt','Lx.kt']:
 t=(SRC/f).read_text();check(f'{f}括号平衡',t.count('{')==t.count('}'),f"{t.count('{')}/{t.count('}')}")
print('FAILURES',fails);raise SystemExit(1 if fails else 0)
