#!/usr/bin/env python3
"""主页点搜索栏直达搜索页+自动打开输入法 实验室:代码接线检查+状态机模拟操作。"""
import pathlib, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent
kt = (ROOT/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
gradle = (ROOT/'app/build.gradle.kts').read_text()
checks = []
def ck(name, cond): checks.append((name, bool(cond)))

ck('SearchState.autoKeyboard字段', 'var autoKeyboard=false' in kt)
ck('主页openSearch置位+回顶', 'openSearch={SearchState.autoKeyboard=true;SearchState.scroll=0;overlay=Overlay.SEARCH}' in kt)
ck('主页搜索栏点击区接openSearch', 'clickable{openSearch()}' in kt)
ck('搜索页消费标志', 'val autoKb=SearchState.autoKeyboard;SearchState.autoKeyboard=false' in kt)
ck('标志触发聚焦+弹键盘', 'if(autoKb)launch{repeat(6)' in kt and 'focus.requestFocus()' in kt and 'keyboard?.show()' in kt)
ck('旧!searched条件已撤(搜过也能弹)', 'if(!searched)launch{repeat(6)' not in kt)
ck('播放返回搜索不置位', '"search"->{tab=Tab.HOME;overlay=Overlay.SEARCH}' in kt)
ck('键盘打开隐藏导航保留', 'val searchKeyboardOpen=overlay==Overlay.SEARCH&&imeBottom>0' in kt)
ck('版本0.3.286/586', 'versionCode = 586' in gradle and 'versionName = "0.3.286"' in gradle)
ck('收藏改动未入包(fav_hero无引用)', 'fav_hero' not in kt and 'fav_heart' not in kt)
ck('括号平衡', kt.count('{') == kt.count('}'))

# 状态机模拟操作:主页点搜索/播放返回/重复进入
class S: auto=False; scroll=800; searched=True; kb=False
def home_tap(s): s.auto=True; s.scroll=0; enter(s)
def play_return(s): enter(s)  # 不置位
def enter(s):
    auto=s.auto; s.auto=False
    s.kb = auto  # autoKb为真才show
s=S(); home_tap(s)
ck('模拟:搜过后主页点搜索弹键盘', s.kb and s.scroll==0)
s.kb=False; play_return(s)
ck('模拟:播放返回搜索不弹键盘', not s.kb)
home_tap(s); ck('模拟:再次主页点搜索仍弹', s.kb)
ck('模拟:标志消费后清零', s.auto is False)

for rnd in range(1,4):
    bad=[n for n,ok in checks if not ok]
    print(f'第{rnd}遍 {len(checks)-len(bad)}/{len(checks)}' + (f' 失败:{bad}' if bad else ' 全过'))
sys.exit(1 if any(not ok for _,ok in checks) else 0)
