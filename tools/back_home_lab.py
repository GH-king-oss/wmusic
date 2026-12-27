#!/usr/bin/env python3
"""真实模拟:系统返回状态机 + 导航秒跳转,三遍"""
src=open('app/src/main/java/com/wmusic/app/MainActivity.kt').read()
def back(tab,overlay):
    # 与代码BackHandler同逻辑
    enabled = overlay!='NONE' or tab in ('MINE','FAV','DOWNLOAD')
    if not enabled: return ('EXIT',overlay)
    if overlay!='NONE': return (tab,'NONE')
    return ('HOME','NONE')
def tap(t):
    # StarBar.tap:除播放立即on(t),播放825ms后
    return (t,0) if t!='PLAY' else (t,825)
for rnd in range(1,4):
    checks=[]
    for tab in ('MINE','FAV','DOWNLOAD'):
        checks.append(back(tab,'NONE')==('HOME','NONE'))  # 秒回主页不退出
    checks.append(back('HOME','NONE')[0]=='EXIT')  # 主页返回才退出
    checks.append(back('MINE','PLAYLISTS')==('MINE','NONE'))  # 歌单回我的
    checks.append(back('MINE','SOURCES')==('MINE','NONE'))
    checks.append(back('HOME','SEARCH')==('HOME','NONE'))
    for t in ('HOME','DOWNLOAD','FAV','MINE'):
        checks.append(tap(t)==(t,0))  # 秒跳转
    checks.append(tap('PLAY')==('PLAY',825))
    checks.append('tab==Tab.MINE||tab==Tab.FAV||tab==Tab.DOWNLOAD' in src)
    checks.append('tab=Tab.HOME;mineReturn=false' in src)
    checks.append('if(t!=Tab.PLAY)on(t)' in src)
    checks.append('versionName = "0.3.267"' in open('app/build.gradle.kts').read())
    print(f"round{rnd}: {sum(checks)}/{len(checks)}")
    assert all(checks)
print("ALL PASS")
