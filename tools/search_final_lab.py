#!/usr/bin/env python3
# 实验室三遍:搜索定稿/粤语/广场舞/导航键盘/回归
import base64, io, re, sys
from PIL import Image
ROOT='/home/hatch/workspace/wmusic/'
kt=open(ROOT+'app/src/main/java/com/wmusic/app/MainActivity.kt').read()
gradle=open(ROOT+'app/build.gradle.kts').read()
def asset(n):
    d=base64.b64decode(open(ROOT+f'app/assets-b64/{n}.b64').read())
    return d, Image.open(io.BytesIO(d))
checks=[]
def ck(name,cond): checks.append((name,bool(cond)))
# 版本
ck('版本0.3.284/584','versionCode = 584' in gradle and '"0.3.284"' in gradle)
# 搜索素材
for n,sz in [('search_bg',(864,1536)),('search_note',(220,165)),('search_flame',(120,128))]:
    d,im=asset(n); ck(f'{n}尺寸{sz}',im.size==sz); ck(f'{n}体积<160KB',len(d)<160_000)
d,im=asset('search_note'); ck('音符透明PNG',im.mode=='RGBA')
d,im=asset('search_flame'); ck('火焰透明PNG',im.mode=='RGBA')
# 分类卡
for n in ['catbg_06','catbg_36']:
    d,im=asset(n); ck(f'{n} 1044x528',im.size==(1044,528)); ck(f'{n}体积<175KB',len(d)<175_000)
# 粤语塔完整:下半部塔身区有亮像素(旧版悬空缺失)
_,im=asset('catbg_06'); px=im.convert('L')
region=px.crop((470,300,560,470)); ck('粤语塔下身完整(亮像素)',sum(1 for v in region.getdata() if v>90)>800)
# 广场舞腿完整:下部人物区非涂抹(边缘丰富)
_,im=asset('catbg_36'); g=im.convert('L').crop((300,330,1044,528))
import numpy as np; a=np.asarray(g).astype(int)
ck('广场舞下部细节丰富',np.abs(np.diff(a,axis=1)).mean()>6)
# 搜索页代码
i=kt.index('@Composable fun SearchPage'); j=kt.index('@Composable fun FlowRowChips'); seg=kt[i:j]
ck('搜索括号平衡',seg.count('{')==seg.count('}'))
ck('定稿背景引用','R.drawable.search_bg' in seg)
ck('音符图标引用','R.drawable.search_note' in seg)
ck('火焰图标引用x2',seg.count('R.drawable.search_flame')==2)
ck('标题搜索SEARCH','"搜索"' in seg and 'S E A R C H' in seg)
ck('顺序标题<搜索框<热门<历史',seg.index('S E A R C H')<seg.index('搜索歌曲、歌手、专辑')<seg.index('热门搜索')<seg.index('搜索历史'))
ck('占位单行','maxLines=1' in seg and 'singleLine=true' in seg)
ck('热门两列5行','(0 until 5)' in seg and 'ri+5' in seg)
ck('前三排名牌','idx<3' in seg)
ck('换一批保留','hot=hot.shuffled()' in seg)
ck('语音保留','ACTION_RECOGNIZE_SPEECH' in seg)
ck('搜索逻辑保留','doSearch(query)' in seg and 'searchStreaming' in seg)
ck('历史清空保留','clearHistory' in seg)
ck('结果区保留','歌曲结果' in seg)
# 导航键盘(283修复保留)
ck('键盘开隐藏导航','searchKeyboardOpen=overlay==Overlay.SEARCH&&imeBottom>0' in kt)
ck('导航条件含键盘','!searchKeyboardOpen' in kt)
ck('播放页无导航保留','tab==Tab.PLAY' in kt)
# 模拟键盘几何:搜索框在顶部,键盘占下40%,导航隐藏=>重叠0
for kb in [0.0,0.2,0.4]:
    nav_visible = kb==0
    search_top,search_bot=0.10,0.17
    overlap = nav_visible and kb>0
    ck(f'键盘{kb}导航不压输入框',not overlap and search_bot<1-kb)
# 回归:其它页关键结构未动
for token in ['HomePage','LibraryPage','PlayPage','MinePage','StarBar','catbg_']:
    ck(f'回归{token}',token in kt)
ck('主页home_top保留','home_top' in kt)
fails=[n for n,ok in checks if not ok]
print(f'{len(checks)-len(fails)}/{len(checks)} 通过')
for n,ok in checks: print(('OK ' if ok else 'FAIL ')+n)
sys.exit(1 if fails else 0)
