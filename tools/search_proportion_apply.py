#!/usr/bin/env python3
# 搜索页按原图(1152x2048)适配比例:背景取原图星云(模糊去字+顶部银河/底部流光原图羽化),
# 图标原图矩形裁切羽化边缘(不再亮度抠图变形),UI尺寸在代码里按屏宽/1152等比换算
import base64, io
import numpy as np
from PIL import Image, ImageFilter, ImageEnhance

ROOT = '/home/hatch/workspace/wmusic/app/assets-b64/'
def save_b64(name, img, fmt='JPEG', q=87):
    buf = io.BytesIO()
    img.save(buf, fmt, quality=q) if fmt == 'JPEG' else img.save(buf, fmt)
    data = buf.getvalue()
    open(ROOT + name + '.b64', 'w').write(base64.b64encode(data).decode())
    print(name, img.size, len(data) // 1024, 'KB')

src = Image.open('/home/hatch/workspace/user/files/1000503412_20_ozep.jpg').convert('RGB')
assert src.size == (1152, 2048)
# 背景:整图高斯模糊去文字/面板字,保留星云流光走向;压暗保证文字可读
bg = src.filter(ImageFilter.GaussianBlur(46))
bg = ImageEnhance.Brightness(bg).enhance(0.72)
bg = ImageEnhance.Color(bg).enhance(1.12)
def feather_paste(base, patch, xy, feather):
    a = np.ones((patch.height, patch.width), float)
    yy, xx = np.mgrid[0:patch.height, 0:patch.width]
    edge = np.minimum(np.minimum(xx, patch.width - 1 - xx),
                      np.minimum(yy, patch.height - 1 - yy))
    a = np.clip(edge / feather, 0, 1)
    # 顶部银河只羽化下边/左右,上边贴齐
    m = Image.fromarray((a * 255).astype('uint8')).filter(ImageFilter.GaussianBlur(24))
    base.paste(patch, xy, m)
# 顶部银河原图(标题区上方,无文字行 y<170 全幅 + 右上银河)
feather_paste(bg, src.crop((0, 0, 1152, 165)), (0, 0), 80)
feather_paste(bg, src.crop((560, 0, 1152, 380)), (560, 0), 150)
# 底部流光波浪原图
feather_paste(bg, src.crop((0, 1620, 1152, 2048)), (0, 1620), 150)
# 压暗标题区文字模糊残影
arr=np.asarray(bg).astype(float)
yy,xx=np.mgrid[0:2048,0:1152]
mask=np.clip((620-xx)/260,0,1)*np.clip((yy-90)/120,0,1)*np.clip((400-yy)/140,0,1)
arr*= (1-0.72*mask)[:,:,None]
bg=Image.fromarray(arr.astype('uint8'))
bg = bg.resize((864, 1536), Image.LANCZOS)
save_b64('search_bg', bg, 'JPEG', 87)
bg.save('/tmp/search_bg_new.jpg', quality=88)

def feather_crop(name, box, feather=26):
    c = src.crop(box).convert('RGBA')
    a = np.ones((c.height, c.width), float)
    yy, xx = np.mgrid[0:c.height, 0:c.width]
    edge = np.minimum(np.minimum(xx, c.width - 1 - xx),
                      np.minimum(yy, c.height - 1 - yy))
    alpha = (np.clip(edge / feather, 0, 1) * 255).astype('uint8')
    arr = np.dstack([np.asarray(c)[:, :, :3], alpha]).astype('uint8')
    out = Image.fromarray(arr, 'RGBA')
    save_b64(name, out, 'PNG')
    out.save(f'/tmp/{name}_new.png')
# 星光音符原图位置 x20-270 y170-345;火焰 x30-120 y580-675
feather_crop('search_note', (20, 170, 270, 345), 30)
feather_crop('search_flame', (30, 580, 120, 675), 22)
print('assets done')
