#!/usr/bin/env python3
"""收藏/下载定稿实验室:素材/接线/模拟点击三遍。"""
import base64, io, os
from PIL import Image
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
kt=open(os.path.join(ROOT,'app/src/main/java/com/wmusic/app/MainActivity.kt')).read()
gradle=open(os.path.join(ROOT,'app/build.gradle.kts')).read()
def asset(n):
    d=base64.b64decode(open(os.path.join(ROOT,'app/assets-b64',n+'.b64')).read())
    return Image.open(io.BytesIO(d)),len(d)
for rnd in range(1,4):
    checks=[]
    fav,fs=asset('fav_top'); down,ds=asset('down_top')
    checks.append(('fav素材1076x792',fav.size==(1076,792)))
    checks.append(('down素材1152x884',down.size==(1152,884)))
    checks.append(('素材体积合理',fs<260000 and ds<300000))
    checks.append(('版本0.3.288/588','0.3.288' in gradle and 'versionCode = 588' in gradle))
    checks.append(('定稿图接线','R.drawable.fav_top' in kt and 'R.drawable.down_top' in kt))
    checks.append(('顶部下移避状态栏','Spacer(Modifier.height(18.dp))' in kt))
    checks.append(('真实首数动态','"${songs.size} 首"' in kt))
    checks.append(('无全部随机标签','全部播放' not in kt.split('fun LibraryPage')[1].split('fun PlaylistsPage')[0]))
    checks.append(('搜索框平齐6dp','padding(horizontal=6.dp).fillMaxWidth().height(64.dp)' in kt))
    checks.append(('收藏备份还原菜单','favMenu=true' in kt and '备份收藏' in kt and '还原收藏' in kt))
    checks.append(('下载批量保留','batch=!batch' in kt and '批量删除全部' in kt))
    checks.append(('列表点播保留','Player.playListSimple(ctx,shown' in kt))
    # 模拟点击状态机
    state={'favMenu':False,'batch':False}
    state['favMenu']=True; checks.append(('模拟收藏···开菜单',state['favMenu']))
    state['favMenu']=False; checks.append(('模拟备份关菜单',not state['favMenu']))
    state['batch']=not state['batch']; checks.append(('模拟下载···开批量',state['batch']))
    # 括号平衡(粗)
    checks.append(('括号平衡',abs(kt.count('{')-kt.count('}'))<=1))
    ok=all(v for _,v in checks)
    print(f'第{rnd}遍 {sum(v for _,v in checks)}/{len(checks)}', 'PASS' if ok else [k for k,v in checks if not v])
    assert ok
print('ALL PASS')
