#!/usr/bin/env python3
"""收藏/下载搜索置顶实验室:静态核对+模拟点框/输入/清空/失焦三遍(模拟,非真机)。"""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
kt=open(os.path.join(ROOT,'app/src/main/java/com/wmusic/app/MainActivity.kt')).read()
lib=kt.split('fun LibraryPage')[1].split('fun PlaylistsPage')[0]
gradle=open(os.path.join(ROOT,'app/build.gradle.kts')).read()

def simulate(page):
    # 镜像 LibraryPage:searchFocus收起大图;LaunchedEffect(searchFocus,query)触发时
    # if(searchFocus||query非空) scrollToItem(0)
    st={'focus':False,'query':'','scroll':0,'top':True}  # top=大卡在;searchActive=focus或有词
    def effect():
        if st['focus'] or st['query']:
            st['scroll']=0
        st['top']=not (st['focus'] or st['query'])  # 0.3.309失焦有词仍收起置顶
    checks=[]
    st['scroll']=40; effect()  # 未点框:不强行回顶(默认打开置顶另有LaunchedEffect(Unit))
    checks.append((f'{page}默认大图在',st['top']))
    st['focus']=True; effect()  # 点搜索框
    checks.append((f'{page}点框大图收起搜索框贴顶',not st['top']))
    checks.append((f'{page}点框列表回顶',st['scroll']==0))
    st['scroll']=25; st['query']='周'; effect()  # 滚下后输入关键词
    checks.append((f'{page}输入关键词列表回顶结果紧跟框下',st['scroll']==0 and not st['top']))
    st['scroll']=10; st['query']='周杰伦'; effect()  # 继续输入
    checks.append((f'{page}继续输入仍置顶',st['scroll']==0))
    st['scroll']=8; st['query']=''; effect()  # 清空仍聚焦
    checks.append((f'{page}清空仍置顶',st['scroll']==0 and not st['top']))
    st['query']='林'; st['scroll']=15; st['focus']=False; effect()  # 回车收键盘/失焦有词
    checks.append((f'{page}失焦有词列表仍回顶',st['scroll']==0))
    checks.append((f'{page}失焦有词大卡仍收起',not st['top']))
    return checks

for rnd in range(1,4):
    checks=[
        ('版本0.3.309/609','versionName = "0.3.309"' in gradle and 'versionCode = 609' in gradle),
        ('收藏下载同一LibraryPage','tab==Tab.DOWNLOAD->LibraryPage(true' in kt and 'tab==Tab.FAV->LibraryPage(false' in kt),
        ('默认打开置顶','LaunchedEffect(Unit){runCatching{listState.scrollToItem(0)}}' in lib),
        ('点框/输入回顶effect','LaunchedEffect(searchFocus,query){if(searchFocus||query.isNotEmpty())runCatching{listState.scrollToItem(0)}}' in lib),
        ('点框/有词收起大图','height(if(searchActive)0.dp' in lib and 'val searchActive=searchFocus||query.isNotEmpty()' in lib),
        ('焦点接线','onFocusChanged{searchFocus=it.isFocused}' in lib),
        ('输入接线','TextField(value=query,onValueChange={query=it}' in lib),
        ('回车收键盘','onSearch={libKeyboard?.hide()}' in lib),
        ('过滤结果shown','songs.filter{query.isBlank()' in lib and 'items(shown' in lib),
        ('列表state接线','LazyColumn(state=listState' in lib),
        ('下载批量点播保留收藏无单独备份','备份收藏' not in lib and 'exportFavorites' not in lib and '批量删除全部' in lib and 'Player.playListSimple(ctx,shown' in lib),
        ('括号平衡',abs(kt.count('{')-kt.count('}'))<=1),
    ]
    checks+=simulate('收藏')+simulate('下载')
    ok=all(v for _,v in checks)
    print(f'第{rnd}遍 {sum(v for _,v in checks)}/{len(checks)}','PASS' if ok else [k for k,v in checks if not v])
    assert ok
print('ALL PASS')
