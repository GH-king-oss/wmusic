#!/usr/bin/env python3
# 搜索页定稿(用户图1000503412)+粤语广州塔完整+广场舞好图背景,只换背景字体统一
import base64, io, random
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance

ROOT='/home/hatch/workspace/wmusic/app/assets-b64/'
def save_b64(name, img, fmt='JPEG', q=85):
    buf=io.BytesIO(); img.save(buf, fmt, quality=q) if fmt=='JPEG' else img.save(buf, fmt)
    data=buf.getvalue()
    open(ROOT+name+'.b64','w').write(base64.b64encode(data).decode())
    print(name, img.size, len(data))

src=Image.open('/home/hatch/workspace/user/files/1000503412_20_ozep.jpg').convert('RGB')  # 1152x2048 定稿
W,H=864,1536
# 背景:深紫底+右上粉紫银河(定稿原图裁切羽化)+底部流光波浪(定稿原图裁切羽化)+星尘
bg=Image.new('RGB',(W,H),(8,4,32))
grad=Image.linear_gradient('L').resize((W,H))
top=Image.new('RGB',(W,H),(9,3,36)); bot=Image.new('RGB',(W,H),(5,2,24))
bg=Image.composite(bot,top,grad)
def feather_paste(base, patch, xy, feather=90):
    m=Image.new('L',patch.size,255)
    d=ImageDraw.Draw(m); d.rectangle([feather,feather,patch.width-feather,patch.height-feather],fill=255)
    m=m.filter(ImageFilter.GaussianBlur(feather/2))
    # 边缘渐隐:用距离近似——四边线性
    import numpy as np
    a=np.asarray(m).astype(float)
    yy,xx=np.mgrid[0:patch.height,0:patch.width]
    edge=np.minimum(np.minimum(xx,patch.width-1-xx),np.minimum(yy,patch.height-1-yy))
    a=np.clip(edge/feather,0,1)*255
    m=Image.fromarray(a.astype('uint8')).filter(ImageFilter.GaussianBlur(30))
    base.paste(patch,xy,m)
galaxy=src.crop((640,0,1152,355)).resize((760,527))
feather_paste(bg,galaxy,(W-720,-90),230)
wave=src.crop((0,1680,1152,2048)).resize((W,276))
feather_paste(bg,wave,(0,H-300),80)
# 中段淡淡青粉雾(不横切)
for cx,cy,r,col in [(700,760,340,(40,20,110)),(150,1050,300,(20,30,100)),(760,1200,280,(70,15,80))]:
    glow=Image.new('RGB',(W,H),(0,0,0)); d=ImageDraw.Draw(glow)
    d.ellipse([cx-r,cy-r//2,cx+r,cy+r//2],fill=col)
    glow=glow.filter(ImageFilter.GaussianBlur(120))
    bg=Image.fromarray(__import__('numpy').clip(__import__('numpy').asarray(bg).astype(int)+__import__('numpy').asarray(glow).astype(int),0,255).astype('uint8'))
random.seed(7); d=ImageDraw.Draw(bg)
for _ in range(260):
    x,y=random.randrange(W),random.randrange(H); r=random.choice([1,1,1,2])
    c=random.choice([(255,255,255),(170,200,255),(255,170,230)])
    d.ellipse([x-r,y-r,x+r,y+r],fill=c)
save_b64('search_bg',bg,'JPEG',86)
bg.save('/tmp/search_bg_preview.jpg',quality=88)

def glow_png(name, box, size):
    c=src.crop(box).resize(size)
    import numpy as np
    a=np.asarray(c).astype(float)
    lum=a.max(axis=2)
    alpha=np.clip((lum-18)*3.2,0,255).astype('uint8')
    out=Image.fromarray(np.dstack([a.astype('uint8'),alpha]).astype('uint8'),'RGBA')
    save_b64(name,out,'PNG')
    out.save(f'/tmp/{name}.png')
glow_png('search_note',(35,175,255,340),(220,165))
glow_png('search_flame',(35,585,115,670),(120,128))

# 分类卡:定稿卡直接入(文字图标已统一标准),压缩控制体积
for name,path in [('catbg_06','/home/hatch/workspace/your_files/粤语广场舞修复效果图/粤语广州塔完整修复效果图模拟预览.jpg'),
                  ('catbg_36','/home/hatch/workspace/your_files/广场舞压缩卡/广场舞压缩卡效果图模拟预览.jpg')]:
    im=Image.open(path).convert('RGB'); assert im.size==(1044,528), (name,im.size)
    save_b64(name,im,'JPEG',84)
print('done')
