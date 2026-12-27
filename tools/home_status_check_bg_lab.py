#!/usr/bin/env python3
"""0.3.279实验室三遍:状态栏透背景/勾选同心/三模式背景同效果图,模拟合成审核。"""
import base64, io, sys
import numpy as np
from PIL import Image, ImageDraw

B = '/home/hatch/workspace/wmusic/app/assets-b64/'
def load(n): return Image.open(io.BytesIO(base64.b64decode(open(B + n + '.b64').read()))).convert('RGBA')
mock = Image.open('/home/hatch/workspace/your_files/主页听歌模式分类字体体系统一效果图模拟预览.jpg').convert('RGB')
code = open('/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt').read()
gradle = open('/home/hatch/workspace/wmusic/app/build.gradle.kts').read()
CX, CY = 576, 79

def cream_center(img):
    a = np.asarray(img.convert('RGB')).astype(int)[20:140, 520:620]
    m = (a[:, :, 0] > 205) & (a[:, :, 1] > 185) & (a[:, :, 0] - a[:, :, 2] > 25)
    ys, xs = np.where(m)
    return (xs.min() + xs.max()) / 2 + 520, (ys.min() + ys.max()) / 2 + 20, xs.max() - xs.min() + 1

def run(rnd):
    ok = []
    def chk(n, c): ok.append((n, bool(c)))
    top = load('home_top').resize((926, 714)).convert('RGB')
    a = np.asarray(top).astype(float); m = np.asarray(mock).astype(float)
    # 卡缝/边距/卡上下背景与效果图逐像素接近(旧版整段平涂差很多)
    for name, sl in [('左卡缝', (slice(462, 692), slice(309, 322))),
                     ('右卡缝', (slice(462, 692), slice(604, 617))),
                     ('左边距', (slice(462, 692), slice(0, 27))),
                     ('右边距', (slice(462, 692), slice(899, 926))),
                     ('卡上方背景', (slice(430, 462), slice(0, 926))),
                     ('卡下方背景', (slice(692, 714), slice(0, 926))),
                     ('顶部背景', (slice(0, 430), slice(0, 926)))]:
        chk(name + '同效果图', abs(a[sl] - m[sl]).mean() < 6)
    # 勾选同心:三选中盘心=圆心,盘径一致;未选环同心
    for n in ('mode_default_sel', 'mode_familiar_sel', 'mode_fresh_sel'):
        cx, cy, d = cream_center(load(n))
        chk(n + '盘同心', abs(cx - CX) <= 2 and abs(cy - CY) <= 2)
        chk(n + '环径80', 76 <= d <= 84)
    # 状态栏:主页无padding背景延伸,其它页保留
    chk('主页状态栏透背景', 'if(overlay==Overlay.NONE&&tab==Tab.HOME)Modifier else Modifier.statusBarsPadding()' in code)
    chk('根Box无statusBarsPadding挡背景', '.imePadding()){' in code and 'Bg))).statusBarsPadding()' not in code)
    chk('状态栏透明', 'SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)' in code)
    # 模拟合成:状态栏区(上90px)直接是home_top背景+三模式轮流选中
    modes = [('mode_default_sel', 'mode_default_unsel'), ('mode_familiar_sel', 'mode_familiar_unsel'),
             ('mode_fresh_sel', 'mode_fresh_unsel')]
    for sel in range(3):
        c = top.copy()
        for i, (s, u) in enumerate(modes):
            img = load(s if i == sel else u).resize((282, 230))
            c.paste(img, (27 + i * 295, 462), img)
        if rnd == 1 and sel == 1:
            sim = c.crop((0, 0, 926, 714))
            d = ImageDraw.Draw(sim)
            d.text((30, 28), '05:28', fill=(255, 255, 255))
            sim.save('/home/hatch/workspace/your_files/主页状态栏背景勾选对齐模拟预览.jpg', quality=90)
        arr = np.asarray(c).astype(int)
        chk(f'选中{sel}卡缝同效果图', abs(arr[462:692, 309:322].astype(float) - m[462:692, 309:322]).mean() < 8)
    chk('点击保留', 'playMode(m)' in code and 'openChart()' in code and 'openSearch()' in code)
    seg = code
    chk('全文件括号平衡', seg.count('{') == seg.count('}'))
    chk('版本0.3.279/579', '"0.3.279"' in gradle and 'versionCode = 579' in gradle)
    p = sum(1 for _, v in ok if v)
    print(f'第{rnd}遍 {p}/{len(ok)}', [n for n, v in ok if not v])
    return p == len(ok)

sys.exit(0 if all(run(r) for r in (1, 2, 3)) else 1)
