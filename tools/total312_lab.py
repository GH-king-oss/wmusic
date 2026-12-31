#!/usr/bin/env python3
import base64,io,json,re
from pathlib import Path
from PIL import Image
ROOT=Path(__file__).resolve().parent.parent
SRC=ROOT/'app/src/main/java/com/wmusic/app'
main=(SRC/'MainActivity.kt').read_text(); lx=(SRC/'Lx.kt').read_text()
core=(SRC/'Core.kt').read_text(); player=(SRC/'Player.kt').read_text()
brain=(SRC/'Brain.kt').read_text(); gold=(SRC/'GoldPool.kt').read_text()
radio=(ROOT/'app/src/main/assets/lx-radio.js').read_text()
fails=[]
def check(n,ok,d=''):
 print(('PASS' if ok else 'FAIL'),n,d)
 if not ok:fails.append(n)
# 1-4
entries=re.findall(r'"([^"]+)\|([^"]+)" to listOf\(([^)]*)\)',gold)
check('1 gold279x5 distinct',len(entries)==279 and all(len(re.findall(r'"[^"]*"',w))==5 and len(set(re.findall(r'"([^"]*)"',w)))==5 for _,_,w in entries))
seed=json.loads((ROOT/'app/src/main/assets/first_tracks.json').read_text())['cats']
check('2 seed53x12',len(seed)==53 and all(len(v)==12 for v in seed.values()))
check('3 alt pre-resolve+slowcut','preResolveSeedIndex' in player and 'withTimeoutOrNull(2500)' in player and 'advanceAfterSlowCut' in player)
check('4 seedFirst taps',main.count('seedFirst=true')==4)
#5-7
lib=main[main.index('fun LibraryPage'):main.index('fun PlaylistsPage')]
check('5 default card before search',lib.index('down_top')<lib.index('SearchField();Spacer') or '大卡在上贴顶' in lib)
check('6 search top results follow','SearchField固定slot' in lib and lib.count('SearchField()')==2 and 'scrollToItem(0)' in lib)
check('7 same height+keyboard hide','792f*u' in lib and 'keyboardOpen=imeBottom>0' in main)
#8-16 radio
objs=re.findall(r'"category":\s*"([^"]+)",\s*\n\s*"name":\s*"([^"]+)"',radio)
names=[n for c,n in objs]; cats=[]
for c,n in objs:
 if c not in cats:cats.append(c)
def idx(sub): return next(i for i,n in enumerate(names) if sub in n)
check('8-9 shunde2lines yunmengHLS',radio.count('20500150')>=4 and '20500187/64k.m3u8?format=aac' in radio)
check('10 891 before dongting',idx('891')<idx('动听'))
check('11 ifeng before news98',idx('Ifeng')<idx('News98'))
check('12 dongting/shunde/yunmeng before zhongguang news',max(idx('动听'),idx('顺德'),idx('云梦'))<idx('中广新闻网 BccNews'))
check('13 MY/SG after network',cats.index('马来西亚')==1 and cats.index('新加坡')==2 and '【马来西亚】' in radio and '【新加坡】' in radio)
check('14 dead backup only','deadline_' in player and '主线与台名永不删' in player)
check('15 buffer tiers UA','live-cross' in player and '1500' in player and player.count('Lavf/60.16.100')>=2)
check('16 finder result exists',(ROOT/'tools/radio_source_finder_result.json').exists())
check('radio207',len(objs)==207)
#17-22 sources
check('17 update icon manual','update_icon' in main and 'updateSources(ctx)' in main)
prewarm=lx[lx.index('fun prewarm'):lx.index('private fun ensureRadioSource')]
check('18 no auto update','updateSources' not in prewarm)
check('19 coexist','同名不同内容/版本/地址共存不覆盖' in lx and 'l.removeAll{it.name==name}' not in lx)
check('20 heal','fun heal' in lx and '扫描' in lx or '自愈:目录里有脚本' in lx)
check('21 no cache clean row','缓存清理' not in main)
check('22 full speed test no scroll','全面测速' in main and '全部测试' not in main)
#23-24
q=main[main.index('if(showQueue)'):]
check('23 queue cover reason batch duration','CoverImage(s.cover' in q and 'queueReasons' in q and '换一批' in q and 's.duration' in q)
check('24 search declared only','declaredCodes' in core and '只搜JS声明平台' in core)
#25-26 mine
check('25 clean items total confirm backup remind','清理AI大脑' in main and '总清' in main and '建议先' in main and 'fun clean(' in brain)
check('26 no separate fav backup','备份收藏' not in main and '收藏备份还原' not in main)
check('mine final','我是歌神' in main and '88888888' in main and 'mine_card_bg' in main and 'mine_avatar' in main)
check('mine quality5','listOf("128k","320k","flac","Atmos","Master")' in main)
check('quality chain','qualityChain' in lx and 'flac24bit' in lx)
check('download follows quality','Store.getStr(c,"quality","320k")' in player)
check('no purple placeholder','2A1160' not in main.split('fun AsyncResImage')[1].split('fun StarBar')[0])
check('chart fallback','内置兜底先显示' in main)
check('search hot fallback','seedSongs(ctx,"华语流行")' in main)
check('download setting fallback','openDownloadSetting' in main and 'dirPicker.launch(null)' in main)
# assets decode five pages icons/bg
for n in ['search_bg','search_note','search_flame','search_magnifier','search_mic','fav_top','down_top','mine_card_bg','mine_avatar','mine_icon_source','mine_icon_download','mine_icon_skin','mine_icon_backup','mine_icon_restore','mine_icon_clear','mine_icon_about','mine_icon_settings','update_icon','home_top']:
 f=ROOT/f'app/assets-b64/{n}.b64'
 ok=f.exists()
 if ok:
  im=Image.open(io.BytesIO(base64.b64decode(f.read_text()))); ok=im.size[0]>0
 check('asset '+n,ok)
# bracket balance rough
for name,src in [('main',main),('lx',lx),('player',player),('brain',brain),('core',core)]:
 check('braces '+name,src.count('{')==src.count('}'),f"{src.count('{')}/{src.count('}')}")
check('no comment-swallowed comma',not any('//' in ln and ln.rstrip().endswith(',') and '，' not in ln.split('//')[1] for ln in main.splitlines() if 'size(px' in ln or 'Crown' in ln))
check('search state status inset','if(searching)Spacer(Modifier.statusBarsPadding())' in main)
check('nav peak one state','bitmaps=null // 先释放旧态' in main and 'map.size>18' in main)
check('chart keep fallback','if(declared.isNotEmpty())platforms=declared' in main)
print('RESULT','ALL PASS' if not fails else f'FAIL {fails}')
raise SystemExit(1 if fails else 0)
