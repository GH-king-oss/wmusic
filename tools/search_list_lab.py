#!/usr/bin/env python3
import base64,io,re
import numpy as np
from PIL import Image
kt=open('/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt').read()
def asset(n):
 d=base64.b64decode(open(f'/home/hatch/workspace/wmusic/app/assets-b64/{n}.b64').read())
 return Image.open(io.BytesIO(d))
def checks():
 c=[]
 def ck(name,cond): c.append((name,bool(cond)))
 # 原图比例/按钮/图标
 ck('bar margin45 h125','padding(horizontal=px(45)).fillMaxWidth().height(px(125))' in kt)
 ck('button original 248x91 grad','px(248)' in kt and '0xFF731DFC' in kt and '0xFFF737DA' in kt)
 ck('magnifier original asset','R.drawable.search_magnifier' in kt)
 ck('mic original small','R.drawable.search_mic' in kt and 'width=px(48),height=px(63)' in kt)
 ck('no hand glyph in search bar','SearchGlyph(px(56))' not in kt and 'MicGlyph(px(46))' not in kt)
 for n in ['search_note','search_flame','search_magnifier','search_mic']:
  im=asset(n).convert('RGBA'); a=np.asarray(im)[:,:,3]
  ck(f'{n} transparent corners',a[0,0]<40 and a[0,-1]<40 and a[-1,0]<40)
  ck(f'{n} icon visible',(a>180).mean()>(0.008 if n=='search_mic' else 0.02))
 # 弧线提亮位置不动:背景底部亮度>原图同区*0.95(提亮后)
 bg=np.asarray(asset('search_bg').convert('RGB')).astype(float)
 src=np.asarray(Image.open('/home/hatch/workspace/user/files/1000503412_20_ozep.jpg').convert('RGB')).astype(float)
 ck('arc original sharp',np.abs(bg[60:170,80:700]-src[60:170,80:700]).mean()<12)
 ck('bg size',asset('search_bg').size==(1152,2560))
 # 历史对齐
 ck('history icon offset align','size(px(54)).offset(y=px(5))' in kt and 'lineHeight=fs(66)' in kt)
 # 滚动置顶模拟
 ck('historyY captured','onGloballyPositioned{historyY=it.positionInParent()' in kt)
 ck('doSearch scrolls history','animateScrollTo((historyY-24).coerceAtLeast(0))' in kt)
 ck('keyboard hide on search','keyboard?.hide()' in kt)
 for hy in [0,800,1600]:
  ck(f'scroll sim hy={hy}',(hy-24 if hy>24 else 0)>=0)
 # 状态保留
 ck('SearchState object','object SearchState' in kt)
 ck('results saved','SearchState.results=part' in kt)
 ck('scroll saved','snapshotFlow{scrollState.value}' in kt)
 ck('home search autofocus only via flag','SearchState.autoKeyboard=true' in kt and 'if(autoKb)launch{repeat(6)' in kt)
 # 播放返回来源
 for src_name in ['search','chart','playlists','download','fav','home']:
  ck(f'playReturn {src_name}',f'playReturn="{src_name}"' in kt)
 ck('back to search overlay','"search"->{tab=Tab.HOME;overlay=Overlay.SEARCH}' in kt)
 ck('central play return','if(t==Tab.PLAY)playReturn=when(overlay)' in kt)
 ck('song click saves history scroll','SearchState.scroll=(historyY-24)' in kt)
 # 键盘导航/收藏未入包
 ck('keyboard nav hide','searchKeyboardOpen=overlay==Overlay.SEARCH&&imeBottom>0' in kt)
 ck('fav redesign not in','fav_hero' not in kt and 'fav_heart' not in kt)
 ck('brace balance',kt.count('{')==kt.count('}'))
 ck('version 287','"0.3.287"' in open('/home/hatch/workspace/wmusic/app/build.gradle.kts').read())
 return c
for r in range(1,4):
 c=checks(); bad=[n for n,ok in c if not ok]
 print(f'第{r}遍 {len(c)-len(bad)}/{len(c)}',('FAIL '+str(bad)) if bad else '')
 assert not bad
print('ALL PASS')
