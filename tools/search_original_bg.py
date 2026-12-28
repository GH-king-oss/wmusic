#!/usr/bin/env python3
"""搜索背景按原图重做:非UI区原图锐利像素(顶部弧线/右上银河/星点/面板中部星云/底部流光),
UI区多尺度扩散填充(无硬边/无残影);画布延长1152x2560适配手机长屏,Crop不裁左右。"""
import base64, io
import numpy as np
from PIL import Image, ImageFilter

ORIG = '/home/hatch/workspace/user/files/1000503412_20_ozep.jpg'
B64 = '/home/hatch/workspace/wmusic/app/assets-b64/search_bg.b64'

orig = Image.open(ORIG).convert('RGB')
assert orig.size == (1152, 2048), orig.size

rects = [
    (15, 175, 575, 345),      # 音符+搜索标题+SEARCH
    (25, 362, 1125, 538),     # 搜索胶囊
    (35, 585, 350, 675),      # 火焰+热门搜索
    (905, 595, 1115, 670),    # 换一批
    (24, 694, 1128, 730),     # 面板上边框
    (24, 1254, 1128, 1294),   # 面板下边框
    (24, 694, 62, 1294),      # 面板左边框
    (1090, 694, 1128, 1294),  # 面板右边框
    (70, 730, 562, 1260),     # 面板左列文字/排名/分隔线
    (580, 730, 1100, 1260),   # 面板右列
    (45, 1355, 365, 1435),    # 时钟+搜索历史
    (1035, 1355, 1105, 1435), # 垃圾桶
    (40, 1448, 598, 1582),    # 历史胶囊
]
mask = np.zeros((2048, 1152), bool)
for x0, y0, x1, y1 in rects:
    mask[y0:y1, x0:x1] = True

# 多尺度扩散填充:1/4分辨率迭代拉普拉斯,已知像素固定
small = np.asarray(orig.resize((288, 512), Image.LANCZOS)).astype(np.float32)
smask = np.asarray(Image.fromarray((mask * 255).astype(np.uint8)).resize((288, 512), Image.BOX)) > 30
fill = small.copy()
fill[smask] = small[~smask].mean(axis=0)
for _ in range(3000):
    avg = (np.roll(fill, 1, 0) + np.roll(fill, -1, 0) + np.roll(fill, 1, 1) + np.roll(fill, -1, 1)) / 4
    fill[smask] = avg[smask]
fill_img = Image.fromarray(np.clip(fill, 0, 255).astype(np.uint8)).resize((1152, 2048), Image.BICUBIC)
fill_img = fill_img.filter(ImageFilter.GaussianBlur(4))

fa=np.asarray(fill_img).astype(np.float32); fa[694:1294,24:1128]*=0.72; fill_img=Image.fromarray(np.clip(fa,0,255).astype(np.uint8))
m = Image.fromarray((mask * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(6))
img = Image.composite(fill_img, orig, m)

# 延长到1152x2560:底部暗区拉伸渐暗,流光位置不变
canvas = Image.new('RGB', (1152, 2560), (5, 2, 24))
canvas.paste(img, (0, 0))
tail = img.crop((0, 1900, 1152, 2048)).resize((1152, 660), Image.LANCZOS)
tail = tail.filter(ImageFilter.GaussianBlur(6))
grad = Image.linear_gradient('L').resize((1152, 660))
dark = Image.new('RGB', (1152, 660), (4, 1, 20))
tail = Image.composite(dark, tail, grad.point(lambda v: int(v * 0.75)))
canvas.paste(tail, (0, 1900))

buf = io.BytesIO()
canvas.save(buf, 'WEBP', quality=90, method=6)
data = buf.getvalue()
open(B64, 'w').write(base64.b64encode(data).decode())
canvas.save('/tmp/search_bg_new.jpg', quality=92)
print('size', canvas.size, 'bytes', len(data))
