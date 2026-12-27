#!/usr/bin/env python3
"""0.3.278 主页参照背景布局:定稿效果图(926x2048)裁 home_top/home_cats,
三模式卡区清背景(卡由代码同大满贴),分类原比例不变形,两行字体已在定稿图统一。"""
import base64, io, random
from PIL import Image, ImageDraw

SRC = '/home/hatch/workspace/your_files/主页听歌模式分类字体体系统一效果图模拟预览.jpg'
OUT = '/home/hatch/workspace/wmusic/app/assets-b64/'
im = Image.open(SRC).convert('RGB')
assert im.size == (926, 2048), im.size

# home_top: y0..714(标题/排行榜/搜索/听歌模式行/三卡区),卡区清成星云背景
top = im.crop((0, 0, 926, 714)).copy()
d = ImageDraw.Draw(top)
# 背景渐变:取卡区上方(y448)与下方(y706)平均色逐行过渡
import numpy as np
a = np.asarray(im).astype(float)
c0 = a[446:452].mean(axis=(0, 1)); c1 = a[704:710].mean(axis=(0, 1))
for y in range(452, 714):
    t = (y - 452) / 262
    d.line([(0, y), (926, y)], fill=tuple(int(c0[i] * (1 - t) + c1[i] * t) for i in range(3)))
rnd = random.Random(278)
for _ in range(260):  # 星点
    x, y = rnd.uniform(0, 926), rnd.uniform(452, 714)
    r = rnd.uniform(0.6, 1.8); b = rnd.randint(90, 210)
    d.ellipse([x - r, y - r, x + r, y + r], fill=(b, b, int(b * 0.92)))
# 羽化上下衔接
top = top.resize((1260, 972), Image.LANCZOS)

# home_cats: y714..1270(分类行+四卡原比例)
cats = im.crop((0, 714, 926, 1270)).resize((1260, 757), Image.LANCZOS)

for name, img in [('home_top', top), ('home_cats', cats)]:
    buf = io.BytesIO(); img.save(buf, 'WEBP', quality=88)
    open(OUT + name + '.b64', 'w').write(base64.b64encode(buf.getvalue()).decode())
    print(name, img.size, len(buf.getvalue()))
