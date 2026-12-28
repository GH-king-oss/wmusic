#!/usr/bin/env python3
"""收藏/下载定稿图上部分素材:原图裁切,擦示意首数(代码动态叠真实首数),无全部/随机标签。"""
import base64, io, os, random
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FAV = os.path.expanduser('~/workspace/user/files/1000503473_8_oqy7.jpg')   # 收藏定稿 1076x1692
DOWN = os.path.expanduser('~/workspace/user/files/1000503478_7_0toi.jpg')  # 下载定稿 1152x2048

def erase_count(im, box):
    """擦首数:克隆同列下方暗星云纹理+羽化,无矩形雾带。"""
    x0,y0,x1,y1 = box; w,h = x1-x0, y1-y0
    src = im.crop((x0, y1+150, x1, y1+150+h)).filter(ImageFilter.GaussianBlur(1.2))
    mask = Image.new('L',(w,h),0); d=ImageDraw.Draw(mask)
    d.rounded_rectangle([0,0,w-1,h-1],radius=18,fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(10))
    im.paste(src,(x0,y0),mask)
    # 补细星点
    rnd=random.Random(7); px=im.load()
    for _ in range(26):
        x,y=rnd.randint(x0+4,x1-5),rnd.randint(y0+4,y1-5)
        px[x,y]=(190,180,230)
    return im

def save_b64(im,name,q=86):
    buf=io.BytesIO(); im.save(buf,'JPEG',quality=q)
    data=buf.getvalue()
    open(os.path.join(ROOT,'app/assets-b64',name+'.b64'),'w').write(base64.b64encode(data).decode())
    print(name,im.size,len(data)//1024,'KB')
    return im

fav=Image.open(FAV).convert('RGB')
fav_top=erase_count(fav.crop((0,0,1076,792)),(52,412,205,472))   # 擦128首
down=Image.open(DOWN).convert('RGB')
down_top=erase_count(down.crop((0,0,1152,884)),(58,462,205,522)) # 擦18首
save_b64(fav_top,'fav_top'); save_b64(down_top,'down_top')

# 模拟预览:叠动态首数示意+搜索框平齐,非真机
outdir=os.path.expanduser('~/workspace/your_files/收藏下载定稿执行'); os.makedirs(outdir,exist_ok=True)
for im,count,search in [(fav_top,'128 首','搜索收藏的音乐'),(down_top,'18 首','搜索下载的音乐')]:
    W=1080; scale=W/im.width; H=int(im.height*scale)+300
    canvas=Image.new('RGB',(W,H),(10,5,32)); canvas.paste(im.resize((W,int(im.height*scale))),(0,40))
    d=ImageDraw.Draw(canvas)
    from PIL import ImageFont
    f=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',44)
    try: fc=ImageFont.truetype('/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc',46)
    except: fc=f
    cx,cy=(62,420) if im is fav_top else (68,470)
    d.text((cx*scale,40+cy*scale),count,fill=(240,180,255),font=fc)
    sy=40+int(im.height*scale)+26
    d.rounded_rectangle([16,sy,W-16,sy+150],radius=22,fill=(27,18,61))
    d.text((70,sy+48),search,fill=(150,145,170),font=fc)
    name='收藏定稿执行模拟预览.jpg' if im is fav_top else '下载定稿执行模拟预览.jpg'
    canvas.save(os.path.join(outdir,name),quality=90); print(name,canvas.size)
