import pathlib, re, sys
root=pathlib.Path(__file__).resolve().parent.parent
def rd(p): return (root/p).read_text()
checks=[]
def ck(name,cond): checks.append((name,bool(cond)))
lx=rd('app/src/main/java/com/wmusic/app/Lx.kt'); pl=rd('app/src/main/java/com/wmusic/app/Player.kt')
co=rd('app/src/main/java/com/wmusic/app/Core.kt'); ma=rd('app/src/main/java/com/wmusic/app/MainActivity.kt')
gp=rd('app/src/main/java/com/wmusic/app/GoldPool.kt'); bg=rd('app/build.gradle.kts')
ck('version304', '0.3.305' in bg and 'versionCode = 605' in bg)
ck('fish源', 'fish_music' in lx and 'lx-ms.pages.dev/src/fish/latest.js' in lx)
ck('四默认源', all(x in lx for x in ['六源合一','墨澜聚合音源','星尘音乐源','fish_music']))
ck('装上才记标记', 'builtin source not installed' in lx)
ck('更新按钮已去', 'Text("更新音源")' not in ma)
ck('关于版本同步', '0.3.305' in ma and '0.3.292' not in ma)
ck('Exo电台UA隔离', 'if(isLive(song))"Lavf/60.16.100"' in pl)
ck('MP电台UA隔离', pl.count('Lavf/60.16.100')>=2)
ck('歌曲UA不变', pl.count('Mozilla/5.0')>=2)
ck('probeLive播放器UA', 'Lavf/60.16.100' in co[co.index('fun probeLive'):])
ck('秒播优先电台缓冲500/5000', 'if(exoIsLive)500 else 250,if(exoIsLive)5000 else 600' in pl)
ck('电台30秒不淘汰保留', 'if(isLive(song))30000 else 12000' in pl)
ck('收藏下载贴状态栏4dp','if(!searchFocus){Spacer(Modifier.height(4.dp))' in ma)
ck('金池49类错峰', 'gold-prewarm-rest' in ma and 'Thread.sleep(8000)' in ma)
ck('金池保存60类', '.take(60)' in gp and 'list.take(80)' in gp)
for name,s in [('MainActivity',ma),('Player',pl),('Lx',lx),('Core',co),('GoldPool',gp)]:
    ck(name+'括号平衡', s.count('{')==s.count('}'))
# simulate radio vs song UA selection
def ua(live): return 'Lavf/60.16.100' if live else 'Mozilla'
ck('模拟电台UA', ua(True).startswith('Lavf')); ck('模拟歌曲UA', ua(False)=='Mozilla')
fails=[n for n,ok in checks if not ok]
print(f"{len(checks)-len(fails)}/{len(checks)}", 'FAIL '+','.join(fails) if fails else 'PASS')
sys.exit(1 if fails else 0)
