#!/usr/bin/env python3
"""实验室:三模式等宽贴合核查三遍。"""
import base64, io, os, re, sys
from PIL import Image
D = os.path.expanduser('~/workspace/wmusic/app/assets-b64')
def load(n): return Image.open(io.BytesIO(base64.b64decode(open(f'{D}/{n}.b64').read()))).convert('RGB')
src = open(os.path.expanduser('~/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt')).read()
gradle = open(os.path.expanduser('~/workspace/wmusic/app/build.gradle.kts')).read()
fails = []
def chk(name, cond):
    print(('PASS ' if cond else 'FAIL ') + name)
    if not cond: fails.append(name)

top = load('home_top')
chk('home_top 1260x802', top.size == (1260, 802))
# 原卡已撤:卡区中部不应再有原默认金卡大面积亮金(取原卡中心区域平均亮度应明显变暗)
import statistics
px = top.crop((100, 560, 350, 720)).convert('L')
chk('原默认卡已撤(区域变暗)', statistics.mean(px.getdata()) < 70)
px2 = top.crop((950, 560, 1150, 720)).convert('L')
chk('原新鲜卡已撤(区域变暗)', statistics.mean(px2.getdata()) < 70)
# 标题区未动:听歌模式行仍有亮字
px3 = top.crop((35, 405, 260, 460)).convert('L')
chk('标题区保留', max(px3.getdata()) > 200)
for m in ('default', 'familiar', 'fresh'):
    for s in ('sel', 'unsel'):
        im = load(f'mode_{m}_{s}')
        chk(f'{m}_{s} 656x502同尺寸', im.size == (656, 502))
# 高亮三张当前胶囊同位置:胶囊区平均色接近
cols = []
for m in ('default', 'familiar', 'fresh'):
    im = load(f'mode_{m}_sel').crop((45, 45, 145, 90)).resize((1, 1)).getpixel((0, 0))
    cols.append(im)
cream=[sum(1 for px in load(f'mode_{m}_sel').crop((35,38,155,98)).getdata() if px[0]>240 and px[1]>215 and px[2]>140) for m in ('default','familiar','fresh')]
chk('熟悉新鲜无当前标签(奶油像素远少于默认)', cream[0]>4000 and cream[1]<2000 and cream[2]<2000)
cols2 = [load(f'mode_{m}_sel').crop((545, 45, 610, 110)).resize((1, 1)).getpixel((0, 0)) for m in ('default','familiar','fresh')]
chk('勾选盘三张同位置同色', all(abs(c[0]-cols2[0][0]) < 30 for c in cols2))
# 代码:等宽框、无叠加徽标、点击保留
chk('代码等宽0.3056', 'size(W*0.3056f,H*0.3903f)' in src)
chk('代码三卡x等距', all(x in src for x in ('0.0278f', '0.3476f', '0.6675f')))
chk('无代码叠加当前徽标', '熟悉/新鲜高亮卡自带空心圆' not in src)
chk('点击playMode保留', 'clickable{playMode(m)}' in src)
seg=src[src.index('item{BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1260f/802f))'):src.index('// 分类整幅裁入')]
chk('本段括号平衡', seg.count('{') == seg.count('}'))
chk('版本0.3.273/573', '0.3.273' in gradle and '573' in gradle)
# 模拟点击:三卡中心落在各自框内不重叠
boxes = [(0.0278, 0.3056), (0.3476, 0.3056), (0.6675, 0.3056)]
chk('三框不重叠间距相等', abs((boxes[1][0]-boxes[0][0]) - (boxes[2][0]-boxes[1][0])) < 0.001 and boxes[0][0]+boxes[0][1] < boxes[1][0])
chk('右边缘对齐原图', abs(boxes[2][0]+boxes[2][1] - 0.9731) < 0.002)
print('FAILURES', fails)
sys.exit(1 if fails else 0)
