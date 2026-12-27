#!/usr/bin/env python3
"""0.3.278实验室:模拟主页合成(参照背景+三模式同大满贴+分类原比例+两行字体统一)三遍。"""
import base64, io, sys
import numpy as np
from PIL import Image

B = '/home/hatch/workspace/wmusic/app/assets-b64/'
def load(n): return Image.open(io.BytesIO(base64.b64decode(open(B + n + '.b64').read()))).convert('RGBA')
mock = Image.open('/home/hatch/workspace/your_files/主页听歌模式分类字体体系统一效果图模拟预览.jpg').convert('RGB')
code = open('/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt').read()
gradle = open('/home/hatch/workspace/wmusic/app/build.gradle.kts').read()

def run(rnd):
    ok = []
    def chk(name, cond): ok.append((name, bool(cond)))
    top, cats = load('home_top'), load('home_cats')
    chk('home_top尺寸1260x972', top.size == (1260, 972))
    chk('home_cats尺寸1260x757', cats.size == (1260, 757))
    chk('分类比例不变形926/556', abs(1260/757 - 926/556) < 0.002)
    # 合成926宽: top 714高 + cats 556高
    canvas = Image.new('RGB', (926, 714 + 556), (10, 8, 24))
    canvas.paste(top.resize((926, 714)).convert('RGB'), (0, 0))
    canvas.paste(cats.resize((926, 556)).convert('RGB'), (0, 714))
    # 三模式同大满贴模拟轮流选中
    modes = [('mode_default_sel','mode_default_unsel'),('mode_familiar_sel','mode_familiar_unsel'),('mode_fresh_sel','mode_fresh_unsel')]
    xs = [27, 322, 617]
    for sel in range(3):
        c = canvas.copy()
        for i, (s, u) in enumerate(modes):
            img = load(s if i == sel else u).resize((282, 230))
            c.paste(img, (xs[i], 462), img)
        if rnd == 1 and sel == 0:
            c.save('/home/hatch/workspace/your_files/主页参照背景执行模拟预览.jpg', quality=90)
        a = np.asarray(c).astype(int)
        chk(f'选中{sel}卡缝无残影', a[470:685, 311:320].mean() < 60 and a[470:685, 606:615].mean() < 60)
    chk('三卡等宽282等高230', xs[1]-xs[0] == xs[2]-xs[1] == 295)
    # 两行标题与定稿图一致(听歌模式行y405-455/分类行y730-790像素接近)
    a = np.asarray(canvas).astype(float); m = np.asarray(mock).astype(float)
    chk('听歌模式行同定稿', abs(a[405:455] - m[405:455]).mean() < 12)
    chk('分类行同定稿', abs(a[16+714:76+714] - m[730:790]).mean() < 12)
    chk('顶部背景同参照', abs(a[0:400] - m[0:400]).mean() < 12)
    chk('分类四卡同定稿', abs(a[89+714:541+714] - m[803:1255]).mean() < 12)
    chk('代码三卡同大满贴', 'W*0.3045f,H*0.322f' in code and 'y=H*0.647f' in code)
    chk('代码分类FillBounds不变形', 'aspectRatio(1260f/757f)' in code)
    chk('点击保留', 'playMode(m)' in code and 'openChart()' in code and 'openSearch()' in code and 'onCategoryClick(c)' in code)
    seg = code[code.index('LazyColumn(contentPadding'):code.index('// 新歌速递')]
    chk('本段括号平衡', seg.count('{') == seg.count('}'))
    chk('版本0.3.278/578', '"0.3.278"' in gradle and 'versionCode = 578' in gradle)
    passed = sum(1 for _, v in ok if v)
    print(f'第{rnd}遍 {passed}/{len(ok)}', [n for n, v in ok if not v])
    return passed == len(ok)

sys.exit(0 if all(run(r) for r in (1, 2, 3)) else 1)
