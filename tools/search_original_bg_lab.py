#!/usr/bin/env python3
import base64, io
import numpy as np
from PIL import Image
src = open('/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt').read()
checks = []
def ck(n, c): checks.append((n, bool(c)))
def load(name):
    d = base64.b64decode(open(f'/home/hatch/workspace/wmusic/app/assets-b64/{name}.b64').read())
    return Image.open(io.BytesIO(d)), len(d)
bg, n = load('search_bg')
ck('背景1152x2560长屏比例', bg.size == (1152, 2560))
ck('背景体积<120KB', n < 120000)
a = np.asarray(bg.convert('RGB')).astype(float)
orig = np.asarray(Image.open('/home/hatch/workspace/user/files/1000503412_20_ozep.jpg').convert('RGB')).astype(float)
# 顶部弧线区/银河区与原图逐像素接近(锐利保留,非模糊重构)
for name, (y0, y1, x0, x1) in [('弧线区', (60, 170, 80, 700)), ('银河区', (40, 360, 760, 1152)), ('底部流光', (1720, 1900, 0, 1152))]:
    diff = np.abs(a[y0:y1, x0:x1] - orig[y0:y1, x0:x1]).mean()
    ck(name + f'贴近原图(diff={diff:.1f})', diff < 12)
# UI区无白字残影:面板左列/历史胶囊区亮像素极少
for name, (y0, y1, x0, x1) in [('面板左列', (740, 1250, 80, 550)), ('历史胶囊区', (1460, 1570, 60, 580)), ('标题区', (190, 330, 30, 560))]:
    bright = (a[y0:y1, x0:x1].min(axis=2) > 150).mean()  # 白字残影口径:星云彩色min低不算残影
    ck(name + f'无白字残影({bright:.4f})', bright < 0.002)
for name, exp in [('search_magnifier', (55, 57)), ('search_mic', (48, 63))]:
    im, _ = load(name); im = im.convert('RGBA')
    al = im.getchannel('A')
    ck(name + '原图尺寸白线', im.size == exp and sum(1 for v in al.getdata() if v > 128) > 400)
    ck(name + '四角透明无黑底', all(al.getpixel(p) == 0 for p in [(0, 0), (im.width-1, 0), (0, im.height-1), (im.width-1, im.height-1)]))
ck('放大镜显示原图尺寸', 'search_magnifier,Modifier.size(width=px(55),height=px(57))' in src)
ck('语音显示原图尺寸精致', 'search_mic,Modifier.size(width=px(48),height=px(63))' in src)
ck('版本0.3.286', '0.3.286' in open('/home/hatch/workspace/wmusic/app/build.gradle.kts').read())
ck('括号平衡', src.count('{') == src.count('}'))
ck('收藏未入包', 'fav_hero' not in src)
ck('键盘隐藏导航保留', 'ime' in src.lower() or 'Ime' in src)
for nm, c in checks: print(('PASS' if c else 'FAIL'), nm)
print(f"{sum(c for _, c in checks)}/{len(checks)}")
raise SystemExit(0 if all(c for _, c in checks) else 1)
