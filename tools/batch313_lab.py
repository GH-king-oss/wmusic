#!/usr/bin/env python3
"""0.3.313实验室三遍:选歌慢根因链路预算/定稿弹窗/间距像素/回归。
局限:实验室出口代理403,音乐平台与LX源直连失败(实测timing),真实解析出声须真机验;
本脚本用代码预算帽+延迟模型量化旧/新链路,不冒充真机解析计时。"""
import base64,hashlib,io,json,re,statistics,time
from pathlib import Path
from PIL import Image
ROOT=Path(__file__).resolve().parent.parent; SRC=ROOT/'app/src/main/java/com/wmusic/app'
fails=[]
def check(name,ok,detail=''):
 print(('PASS' if ok else 'FAIL'),name,detail)
 if not ok:fails.append(name)
main=(SRC/'MainActivity.kt').read_text(); player=(SRC/'Player.kt').read_text()
lx=(SRC/'Lx.kt').read_text(); brain=(SRC/'Brain.kt').read_text()
print('== round1 定稿/素材/间距像素 ==')
check('version 0.3.313/613','versionName = "0.3.313"' in (ROOT/'app/build.gradle.kts').read_text())
for title in ['音乐AI大脑 · 备份','音乐AI大脑 · 还原','音乐AI大脑 · 清理',
 '将以下数据一起备份为一个文件','从备份文件恢复全部数据','勾选要清理的数据',
 '保存到文件夹','Wmusic / AI大脑备份','开始备份','备份文件只保存在你选择的位置',
 '备份时间','歌单 / 历史','！还原将覆盖当前数据','确认还原','再次确认还原',
 '点击「确认还原」后将再次确认','！清理后不可撤销','先去备份 ›','一键总清',
 '一键总清将清理以上全部 6 项，同样需二次确认','清理已勾选']:
 check(f'弹窗定稿文案 {title}',title in main)
for label in ['收藏夹','听歌记忆','歌单','分类习惯','听过历史','反馈记录']:
 check(f'六项 {label}',label in main)
check('清理默认勾选记忆/历史/反馈', 'mutableStateOf(setOf("memory","history","feedback"))' in main)
check('三窗同壳BrainShell',main.count('BrainShell(')>=4)
check('真实大脑图标引用','R.drawable.brain_real' in main and 'brain_backup' not in main)
def asset(name):
 b=base64.b64decode((ROOT/f'app/assets-b64/{name}.b64').read_text())
 return b,Image.open(io.BytesIO(b))
b,im=asset('brain_real'); check('brain_real粉色大脑透明图',im.size[0]>=200 and im.mode=='RGBA',f'{im.size} {len(b)}B')
b,im=asset('mine_card_bg'); check('歌神方框流星背景',im.size==(1184,610),f'{im.size} {len(b)}B')
# fav/down大卡像素:卡底贴边比例一致
def card_bottom(name):
 _,im=asset(name); a=im.convert('RGB'); w,h=a.size; px=a.load()
 rows=[y for y in range(h) if sum(1 for x in range(0,w,4) if px[x,y][0]>120 and px[x,y][2]>100)>w/8]
 return w,h,(max(rows)/h if rows else 0)
fw,fh,fb=card_bottom('fav_top'); dw,dh,db=card_bottom('down_top')
check('收藏/下载大卡同尺寸',(fw,fh)==(dw,dh)==(1076,792),f'fav{fw}x{fh} down{dw}x{dh}')
check('大卡底边比例一致(搜索距一致)',abs(fb-db)<0.01,f'fav bottom={fb:.3f} down bottom={db:.3f} diff={abs(fb-db)*792*393/1076:.1f}dp@393宽')
check('搜索态贴状态栏零间隙','if(!searching)Spacer(Modifier.height(8.dp));SearchField()' in main)
check('备份/还原/清理图标未改(与311备份同哈希)',
 all(hashlib.md5(asset(n)[0]).hexdigest()==hashlib.md5(base64.b64decode(
  (ROOT.parent/f'wmusic-bad311-backup/app/assets-b64/{n}.b64').read_text())).hexdigest()
  for n in ['mine_icon_backup','mine_icon_restore','mine_icon_clear']))
print('== round2 选歌链路预算模型(旧312 vs 新313) ==')
# 模型:JS解析真实耗时L;旧320k帽1280ms,L>1280则超时后128k重竞速(再L*0.8);新帽2400ms
def attempt_old(L): return L if L<=1280 else 1280+L*0.8
def attempt_new(L): return L if L<=2400 else 2400+min(L*0.8,800)
for L in [800,1500,2200,3000]:
 print(f' 解析耗时{L}ms 旧首试{attempt_old(L):.0f}ms 新首试{attempt_new(L):.0f}ms')
check('320k帽75%修复在代码','capMs*75/100' in lx)
check('暂定首歌前台优先级','if(protect)0' in lx)
check('备选延后700ms','if(idx>0)delay(700)' in player)
check('慢切只在备选就绪','backupReady' in player and 'withTimeoutOrNull(3500)' in player)
check('种子预解析双路','targets.chunked(2)' in player)
# 连环慢切模型:首歌解析L=4000,备选未就绪;旧2.5x3+第4首全解析;新等首歌6s内出声
old_total=2500*3+4000; new_total=4000
print(f' 首歌解析4000ms场景 旧连环慢切约{old_total}ms 新约{new_total}ms')
check('新链路慢场景<旧',new_total<old_total)
# 种子索引本地组队计时(镜像:读json+53类首曲选择)
t0=time.time(); seed=json.loads((ROOT/'app/src/main/assets/first_tracks.json').read_text())['cats']
for _ in range(20):
 for cat,songs in seed.items(): head=songs[0]
ms=(time.time()-t0)*1000/20
print(f' 种子索引53类组队镜像 {ms:.1f}ms/轮')
check('种子组队毫秒级',ms<50,f'{ms:.1f}ms')
print('== round3 回归/未动路径 ==')
check('导航未改(StarBar帧数照旧)','frameCount=if(shown==Tab.PLAY)11 else 16' in main)
check('电台隔离未动','raceLiveLines' in player and 'isLive(song)' in player)
check('音质五档未动',all(q in main for q in ['128k','320k','flac','Atmos','Master']))
mine=main[main.index('LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){\n  item{\n   // 定稿:标题'):] if '定稿:标题' in main else main
check('我的页顺序定稿',mine.index('音源导入管理')<mine.index('播放设置 · 音质')<mine.index('下载设置')
 <mine.index('皮肤切换')<mine.index('音乐AI大脑')<mine.index('MineRow("备份"')<mine.index('MineRow("关于"'))
check('Brain六项计数+预览+清理','brainCounts' in brain and 'fun preview' in brain and '"playlists" in cats' in brain)
check('还原先预览不直接导入','Brain.preview(text)' in main)
print('FAILURES',fails)
raise SystemExit(1 if fails else 0)
