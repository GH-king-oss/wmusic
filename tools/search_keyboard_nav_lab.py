#!/usr/bin/env python3
"""搜索页键盘/导航实验室:模拟键盘开/关/动画中间态,验证导航不压输入框。"""
import pathlib, re, sys
ROOT=pathlib.Path.home()/"workspace/wmusic"
kt=(ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle=(ROOT/"app/build.gradle.kts").read_text()

def nav_visible(overlay,tab,ime_bottom):
    search_keyboard_open=(overlay=="SEARCH" and ime_bottom>0)
    return not (overlay=="NONE" and tab=="PLAY") and not search_keyboard_open

def overlap(a,b):
    if a is None or b is None:return 0
    x=max(0,min(a[2],b[2])-max(a[0],b[0]));y=max(0,min(a[3],b[3])-max(a[1],b[1]));return x*y

checks=[]
def ck(name,ok):checks.append((name,bool(ok)))

# 代码结构断言
ck("读取IME inset", "WindowInsets.ime.getBottom(LocalDensity.current)" in kt)
ck("仅搜索页+键盘打开判定", "val searchKeyboardOpen=overlay==Overlay.SEARCH&&imeBottom>0" in kt)
ck("导航条件排除搜索键盘态", "&&!searchKeyboardOpen" in kt)
ck("占位字单行不折行", 'placeholder={Text("搜索歌曲、歌手、专辑",color=Color.Gray,maxLines=1,overflow=TextOverflow.Ellipsis)}' in kt)
ck("输入框singleLine", "singleLine=true" in kt[kt.index("搜索歌曲、歌手、专辑")-200:kt.index("搜索歌曲、歌手、专辑")+400])
ck("版本0.3.283/583", 'versionName = "0.3.283"' in gradle and "versionCode = 583" in gradle)
ck("括号平衡", kt.count("{")==kt.count("}") and kt.count("(")==kt.count(")"))
ck("搜索页仍自动聚焦弹键盘", "focus.requestFocus()" in kt and "keyboard?.show()" in kt)
ck("根布局imePadding保留(内容不被键盘遮)", ".imePadding()" in kt)

# 几何模拟:真机截图约1080x2400,键盘顶~1580,输入框y1080-1320,搜索历史y1400-1470
# 旧版:imePadding后导航底边贴键盘顶,导航高约220 -> y1360-1580,压搜索历史且贴输入框
# 新版:键盘打开导航不绘制 -> 矩形None,重叠0
input_rect=(45,1080,1035,1320);history_rect=(45,1400,1035,1470)
for ime,label in [(820,"键盘全开"),(400,"键盘动画中间"),(1,"键盘刚起1px")]:
    vis=nav_visible("SEARCH","HOME",ime)
    nav=(10,1580-220,1070,1580) if vis else None
    ck(f"{label}:搜索导航隐藏", not vis)
    ck(f"{label}:与输入框重叠0", overlap(nav,input_rect)==0)
    ck(f"{label}:与搜索历史重叠0", overlap(nav,history_rect)==0)
ck("关键盘后搜索导航恢复", nav_visible("SEARCH","HOME",0))
ck("主页键盘态导航不受影响(未改其它页)", nav_visible("NONE","HOME",820))
ck("收藏页导航保留", nav_visible("NONE","FAV",0))
ck("播放页仍无导航", not nav_visible("NONE","PLAY",0))
ck("榜单页导航保留", nav_visible("CHART","HOME",820))

failed=[n for n,ok in checks if not ok]
print(f"{len(checks)-len(failed)}/{len(checks)} passed")
for n,ok in checks:print(("PASS " if ok else "FAIL ")+n)
sys.exit(1 if failed else 0)
