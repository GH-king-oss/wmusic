#!/usr/bin/env python3
"""0.3.279:三模式背景与定稿效果图一致(只清卡框内,卡缝/四周保留效果图原像素),
勾选盘与圆环同心重绘(选中/未选同圆心同半径,切换不跳位)。"""
import base64, io
import numpy as np
from PIL import Image, ImageDraw

B = '/home/hatch/workspace/wmusic/app/assets-b64/'
MOCK = '/home/hatch/workspace/your_files/主页听歌模式分类字体体系统一效果图模拟预览.jpg'

def load(n):
    return Image.open(io.BytesIO(base64.b64decode(open(B + n + '.b64').read()))).convert('RGBA')
def save(n, img, q=90):
    buf = io.BytesIO(); img.save(buf, 'WEBP', quality=q)
    open(B + n + '.b64', 'w').write(base64.b64encode(buf.getvalue()).decode())
    print(n, img.size, len(buf.getvalue()))

# 1) home_top:效果图原像素,只把三卡框内填成左右卡缝色插值(卡盖住不可见),
#    卡缝/边距/上下背景与效果图逐像素一致,不再整段平涂渐变+星点
im = Image.open(MOCK).convert('RGB')
assert im.size == (926, 2048)
top = im.crop((0, 0, 926, 714)).copy()
a = np.asarray(top).astype(float)
for x0 in (27, 322, 617):
    x1 = x0 + 282
    left = a[462:692, x0 - 3]; right = a[462:692, x1 + 2]
    for i in range(282):
        t = (i + 1) / 283
        a[462:692, x0 + i] = left * (1 - t) + right * t
top = Image.fromarray(a.astype(np.uint8)).resize((1260, 972), Image.LANCZOS)
save('home_top', top, 88)

# 2) 勾选同心:擦掉旧盘/旧环(扩散填充卡面底色),按同一圆心重绘
CX, CY, R_RING, R_DISK = 576, 79, 40, 32
def inpaint(img):
    arr = np.asarray(img.convert('RGB')).astype(float)
    yy, xx = np.mgrid[0:500, 0:660]
    mask = (((xx - CX) / 64) ** 2 + ((yy - CY) / 60) ** 2 < 1) & (xx < 638) & (yy > 14)
    known = ~mask
    for _ in range(300):
        avg = (np.roll(arr, 1, 0) + np.roll(arr, -1, 0) + np.roll(arr, 1, 1) + np.roll(arr, -1, 1)) / 4
        arr[mask] = avg[mask]
    out = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)).convert('RGBA')
    out.putalpha(img.getchannel('A'))
    return out

for name in ('mode_default_sel', 'mode_familiar_sel', 'mode_fresh_sel',
             'mode_default_unsel', 'mode_familiar_unsel', 'mode_fresh_unsel'):
    img = inpaint(load(name))
    d = ImageDraw.Draw(img, 'RGBA')
    if name.endswith('_sel'):
        # 奶油盘+勾,外环与盘同心
        for r in range(R_DISK, 0, -1):
            t = r / R_DISK
            d.ellipse([CX - r, CY - r, CX + r, CY + r],
                      fill=(int(246 - 18 * t), int(231 - 22 * t), int(196 - 30 * t), 255))
        d.ellipse([CX - R_RING, CY - R_RING, CX + R_RING, CY + R_RING],
                  outline=(245, 230, 190, 255), width=3)
        d.line([(CX - 15, CY + 1), (CX - 4, CY + 13), (CX + 17, CY - 14)],
               fill=(74, 52, 20, 255), width=8, joint='curve')
    else:
        d.ellipse([CX - R_DISK, CY - R_DISK, CX + R_DISK, CY + R_DISK],
                  fill=(255, 255, 255, 36))
        d.ellipse([CX - R_RING, CY - R_RING, CX + R_RING, CY + R_RING],
                  outline=(235, 228, 210, 200), width=3)
    save(name, img)
print('done')
