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
# 搜索胶囊:整块擦含上下辉光边缘(绘制胶囊位置与原图有偏移,残边会露出成多一条搜索栏)
mask[368:528, 36:1116] = True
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
# 历史胶囊整块擦(含填充,绘制位置偏移会露出残影)
mask[1440:1590, 36:604] = True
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

# 大块擦除区(搜索胶囊/历史胶囊)用下方星云条翻转克隆填纹理,避免平色矩形雾带
def clone_fill(img, x0, y0, x1, y1, src_y, src_x=None, flip=True, corr=1.0):
    h = y1 - y0
    sx = x0 if src_x is None else src_x
    strip = img.crop((sx, src_y, sx + (x1 - x0), src_y + h))  # 用已擦字图,防克隆出文字
    if flip:
        strip = strip.transpose(Image.FLIP_TOP_BOTTOM)
    # 边缘羽化 alpha
    ax = np.minimum(np.arange(x1 - x0), np.arange(x1 - x0)[::-1]) / 56
    ay = np.minimum(np.arange(h), np.arange(h)[::-1]) / 56
    alpha = np.clip(np.minimum(ay[:, None], ax[None, :]), 0, 1)
    base = np.asarray(img).astype(np.float32)
    region = base[y0:y1, x0:x1]
    tex = np.asarray(strip).astype(np.float32)
    # 低频校正:克隆纹理 + (扩散底色-纹理)的模糊差,色调贴合周围只留纹理
    diff = Image.fromarray(np.clip(region - tex + 128, 0, 255).astype(np.uint8)) \
        .filter(ImageFilter.GaussianBlur(36))
    tex = tex + (np.asarray(diff).astype(np.float32) - 128) * corr
    base[y0:y1, x0:x1] = region * (1 - alpha[..., None]) + tex * alpha[..., None]
    return Image.fromarray(np.clip(base, 0, 255).astype(np.uint8))

# 克隆区比擦除区外扩,羽化落在外扩带内,擦除矩形硬边被完全覆盖
img = clone_fill(img, 0, 332, 1152, 564, 760, flip=False)  # 搜索胶囊区:克隆面板内星云
img = clone_fill(img, 0, 1404, 640, 1626, 1404, src_x=512, flip=False, corr=0.3)  # 历史区:克隆右侧星空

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
