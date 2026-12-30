#!/usr/bin/env python3
"""308我的页+五档音质实验室(模拟非真机):点击路径/降级链模拟/素材体积/电台隔离回归。"""
import base64,io,pathlib
from PIL import Image
ROOT=pathlib.Path(__file__).resolve().parent.parent
K=ROOT/'app/src/main/java/com/wmusic/app'
main=(K/'MainActivity.kt').read_text(); lx=(K/'Lx.kt').read_text()
player=(K/'Player.kt').read_text(); brain=(K/'Brain.kt').read_text()
ok=fail=0
def check(n,c,x=""):
 global ok,fail; print(("PASS " if c else "FAIL ")+n+(f" {x}" if x else "")); ok+=bool(c); fail+=not c
mine=main[main.index("fun MinePage"):main.index("data class LyricLine")]
# UI定稿
for n,s in [("标题副题","MY MUSIC  ·  音乐让生活更动听"),("右上设置新图标","mine_icon_settings"),
 ("流星方框","mine_card_bg"),("头像融合","mine_avatar"),("我是歌神","我是歌神"),
 ("皇冠铂金8","CrownDiamondIcon(Color(0xFFE9E2D0)"),("8个8",'"88888888"'),
 ("统计真实动态","Store.fav(ctx).size" ),("统计点击收藏","0->openFav()"),("统计点击下载","1->openDownload()"),
 ("统计点击歌单","else->openPlaylists()"),("音源图标","mine_icon_source"),("下载新图标","mine_icon_download"),
 ("皮肤图标","mine_icon_skin"),("备份图标","mine_icon_backup"),("还原图标","mine_icon_restore"),
 ("清理图标","mine_icon_clear"),("关于图标","mine_icon_about"),("AI本地不上传","本地保存 · 不上传"),
 ("AI私有数据库","私有数据库记忆"),("AI真实数","Brain.fav(ctx).size"),("五档轨道","AudioQuality.tiers.forEach"),
 ("选中淡紫边","0xFFCDBDFF"),("底部青光","width(26.dp).height(2.dp)")]:
 check(n,s in mine)
check("无ID字无旧资料卡","ID:" not in mine and "mine_profile" not in mine)
check("无缓存清理/单独收藏备份","缓存清理" not in mine and "收藏备份还原（只收藏歌曲）" not in mine)
# 素材
total=0
for n in ["mine_card_bg","mine_avatar","mine_icon_source","mine_icon_skin","mine_icon_backup",
          "mine_icon_restore","mine_icon_clear","mine_icon_about","mine_icon_download","mine_icon_settings"]:
 data=base64.b64decode((ROOT/f'app/assets-b64/{n}.b64').read_text()); total+=len(data)
 im=Image.open(io.BytesIO(data)); check(f"素材 {n}",im.width>=224,f"{im.size} {len(data)}B")
check("新素材总体积<260KB",total<260_000,f"{total}B")
# 音质链模拟:源只支持集合,按候选顺序首个命中=实际请求结果
chains={"master":["master","flac24bit","hires","atmos","flac","320k","128k"],
 "atmos":["atmos","flac24bit","hires","flac","320k","128k"],"flac":["flac","320k","128k"],
 "320k":["320k","128k"],"128k":["128k"]}
def sim(tier,supported):
 for t in chains[tier]:
  if t in supported: return t
 return None
cases=[("master",{"master"},"master"),("master",{"flac24bit","320k"},"flac24bit"),
 ("master",{"atmos","flac"},"atmos"),("master",{"320k"},"320k"),("master",{"128k"},"128k"),
 ("atmos",{"atmos"},"atmos"),("atmos",{"flac","320k"},"flac"),("atmos",{"128k"},"128k"),
 ("flac",{"320k"},"320k"),("320k",{"128k"},"128k"),("128k",{"128k"},"128k")]
for tier,sup,exp in cases: check(f"降级模拟 {tier}支持{sup}->{exp}",sim(tier,sup)==exp)
for s in ['"master"->listOf("master","flac24bit","hires","atmos","flac","320k","128k")',
 '"atmos"->listOf("atmos","flac24bit","hires","flac","320k","128k")',
 'AudioQuality.candidates(quality)','quality degrade','UrlCache.put(song,t,u,song.source)']:
 check(f"代码链 {s[:40]}",s in lx)
check("播放用归一音质","AudioQuality.normalize(Store.getStr(ctx(),\"quality\"" in player)
check("下载走resolveUrl同音质",player.count('LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k"))')>=2)
check("Brain备份认新档","AudioQuality.tiers" in brain and "AudioQuality.normalize" in brain)
check("种子预解析同档缓存键","preResolveSeedIndex" in player)
check("309低档不冒充高档","UrlCache.put(song,tier" not in lx and "putUrl(" not in player)
check("309手动歌源竞速优先",lx.count("if(src.builtin)1 else 0")>=2)
# 电台隔离回归
check("电台UA隔离","Lavf/60.16.100" in player and "32KB断流" in player)
check("电台500/5000",'\"live-cn\"->500' in player and '\"live-cn\"->5000' in player)
check("跨境3500/6500",'\"live-cross\"->3500' in player and '\"live-cross\"->6500' in player)
check("309电台按台地区分档","RadioStations.isCrossBorder(song.name,url)" in player and "song.album in setOf" not in player)
check("歌曲UA不变","Chrome/120 Mobile" in player)
print(f"\n{ok}/{ok+fail} PASS"); raise SystemExit(1 if fail else 0)
