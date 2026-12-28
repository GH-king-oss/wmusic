#!/usr/bin/env python3
"""搜索背景去雾化:只擦UI字形/图标笔画(扩散填充小面积),其余原图像素原样保留,
顶部弧线/银河/星点锐利不雾化。画布1152x2560适配长屏。"""
import base64, io
import numpy as np
from PIL import Image, ImageFilter

ORIG = '/home/hatch/workspace/user/files/1000503412_20_ozep.jpg'
B64 = '/home/hatch/workspace/wmusic/app/assets-b64/search_bg.b64'
orig = Image.open(ORIG).convert('RGB')
assert orig.size == (1152, 2048)
a = np.asarray(orig).astype(np.int16)
mx, mn = a.max(2), a.min(2)
mask = np.zeros((2048, 1152), bool)

def ink(x0, y0, x1, y1, cond):
    sub = cond[y0:y1, x0:x1]
    mask[y0:y1, x0:x1] |= sub

white = mn > 70                      # 白字/白线图标
bright = mx > 150                    # 彩色图标/排名牌
# 音符图标区(无银河):亮像素全擦
ink(15, 175, 270, 345, mx > 45)
# 搜索+SEARCH白字
ink(270, 175, 575, 345, mn > 32)
# 搜索胶囊:只擦胶囊本体精确范围(绘制胶囊覆盖),周围原图保留
mask[388:512, 48:1104] = True
# 火焰+热门搜索
ink(35, 585, 120, 675, mx > 55)
ink(120, 585, 350, 675, mn > 32)
# 换一批
ink(905, 595, 1115, 670, mn > 30)
# 面板边框线:只擦边框像素(亮线)
ink(24, 694, 1128, 730, mx > 110)
ink(24, 1254, 1128, 1294, mx > 110)
ink(24, 694, 62, 1294, mx > 110)
ink(1090, 694, 1128, 1294, mx > 110)
# 面板内:排名牌小块全擦 + 白字/分隔线擦,星云保留
for i in range(3):
    y = 730 + i * 112
    mask[y:y+78, 82:150] = True
ink(70, 730, 1100, 1260, mn > 36)
ink(70, 730, 1100, 1260, (mx > 170) & (mn > 40))   # 火焰/热字
# 时钟+搜索历史+垃圾桶
ink(45, 1355, 365, 1435, mn > 30)
ink(1035, 1355, 1105, 1435, mn > 30)
# 历史胶囊本体
ink(40, 1448, 598, 1582, mn > 32)
ink(40, 1448, 598, 1582, mx > 130)
# 面板分隔线整行擦(绘制面板自带Divider,背景残线会双线)
for yy in (839, 943, 1043, 1147):
    mask[yy-3:yy+4, 80:1072] = True
# 排名数字列(4-10紫字)
ink(82, 730, 152, 1260, mx > 85)
ink(595, 730, 665, 1260, mx > 85)

# 膨胀2px去字形边缘
m = Image.fromarray((mask * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(7))
mask = np.asarray(m) > 0
print('mask px', int(mask.sum()), f"{mask.mean()*100:.1f}%")

# 扩散填充仅mask像素(全分辨率,邻域迭代)
fill = np.asarray(orig).astype(np.float32)
known = ~mask
fill[mask] = fill[known].mean(axis=0)
for i in range(400):
    avg = (np.roll(fill, 1, 0) + np.roll(fill, -1, 0) + np.roll(fill, 1, 1) + np.roll(fill, -1, 1)) / 4
    fill[mask] = avg[mask]
img = Image.fromarray(np.clip(fill, 0, 255).astype(np.uint8))

canvas = Image.new('RGB', (1152, 2560), (5, 2, 24))
canvas.paste(img, (0, 0))
tail = img.crop((0, 1900, 1152, 2048)).resize((1152, 660), Image.LANCZOS)
tail = tail.filter(ImageFilter.GaussianBlur(6))
grad = Image.linear_gradient('L').resize((1152, 660))
dark = Image.new('RGB', (1152, 660), (4, 1, 20))
tail = Image.composite(dark, tail, grad.point(lambda v: int(v * 0.75)))
canvas.paste(tail, (0, 1900))

buf = io.BytesIO()
canvas.save(buf, 'WEBP', quality=87, method=6)
data = buf.getvalue()
open(B64, 'w').write(base64.b64encode(data).decode())
canvas.save('/tmp/search_bg_nofog.jpg', quality=92)
print('size', canvas.size, 'bytes', len(data))
