#!/usr/bin/env python3
"""三模式卡撤原图重占: home_top擦掉原三卡只留背景;三卡等宽等高同位置;
熟悉/新鲜高亮图烘入与默认高亮同位置的「当前」胶囊+勾选盘,代码不再叠加。"""
import base64, io, os
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance

D = os.path.expanduser('~/workspace/wmusic/app/assets-b64')
def load(name):
    return Image.open(io.BytesIO(base64.b64decode(open(f'{D}/{name}.b64').read()))).convert('RGB')
def save(im, name, q=90):
    buf = io.BytesIO(); im.save(buf, 'JPEG', quality=q)
    open(f'{D}/{name}.b64', 'w').write(base64.b64encode(buf.getvalue()).decode())
    return len(buf.getvalue())

# --- 1. home_top: 擦掉原三模式卡(y>=482),背景用标题带星空条镜像延展+压暗,无原卡残影
top = load('home_top'); W, H = top.size  # 1260x802
strip = top.crop((0, 360, W, 482)).transpose(Image.FLIP_TOP_BOTTOM)  # 122高
bg = Image.new('RGB', (W, H - 482))
y = 0; flip = False
while y < bg.height:
    s = strip.transpose(Image.FLIP_TOP_BOTTOM) if flip else strip
    bg.paste(s, (0, y)); y += strip.height; flip = not flip
bg = ImageEnhance.Brightness(bg.filter(ImageFilter.GaussianBlur(1.2))).enhance(0.55)
top.paste(bg, (0, 482))
# 接缝柔化
seam = top.crop((0, 470, W, 500)).filter(ImageFilter.GaussianBlur(3))
top.paste(seam, (0, 470))
print('home_top', save(top, 'home_top'))

# --- 2. 熟悉/新鲜高亮: 烘入当前胶囊+勾选盘(取自默认高亮同坐标)
dsel = load('mode_default_sel')  # 656x502
pill = dsel.crop((28, 32, 160, 102))          # 当前胶囊
mask = Image.new('L', pill.size, 0)
ImageDraw.Draw(mask).rounded_rectangle([2, 2, pill.width - 3, pill.height - 3], 34, fill=255)
disc = dsel.crop((528, 28, 628, 128))         # 勾选盘
dmask = Image.new('L', disc.size, 0)
ImageDraw.Draw(dmask).ellipse([3, 3, disc.width - 4, disc.height - 4], fill=255)
for name in ('mode_familiar_sel', 'mode_fresh_sel'):
    im = load(name)
    # 熟悉/新鲜不要当前标签,高亮就可以
    im.paste(disc, (528, 28), dmask)
    print(name, save(im, name))

# --- 3. 预览合成(模拟): 等宽三卡占原位置,三种选中态
# 布局与代码一致: x=.0278/.3474/.6669 w=.3053 y=.6085 h=.3903 (1260x802坐标)
xs = [35, 438, 840]; cw, cy, ch = 385, 488, 313
cards = {m: (load(f'mode_{m}_sel'), load(f'mode_{m}_unsel')) for m in ('default', 'familiar', 'fresh')}
order = ['default', 'familiar', 'fresh']
rows = []
for sel in order:
    canvas = top.copy()
    for i, m in enumerate(order):
        c = cards[m][0] if m == sel else cards[m][1]
        c = c.resize((cw, ch), Image.LANCZOS)
        msk = Image.new('L', (cw, ch), 0)
        ImageDraw.Draw(msk).rounded_rectangle([0, 0, cw - 1, ch - 1], 26, fill=255)
        canvas.paste(c, (xs[i], cy), msk)
    rows.append(canvas.crop((0, 400, W, H)))
prev = Image.new('RGB', (W, sum(r.height for r in rows) + 16), (10, 8, 20))
yy = 0
for r in rows:
    prev.paste(r, (0, yy)); yy += r.height + 8
out = os.path.expanduser('~/workspace/your_files/三模式卡等宽贴合效果图模拟预览.jpg')
prev.save(out, quality=88); print(out, prev.size)
