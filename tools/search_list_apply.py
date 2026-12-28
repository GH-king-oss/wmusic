#!/usr/bin/env python3
# 搜索列表批:原图图标透明抠图(无黑底)+背景弧线提亮(位置不动,按原图)
import base64, io
import numpy as np
from PIL import Image, ImageFilter, ImageEnhance
ROOT='/home/hatch/workspace/wmusic/app/assets-b64/'
def save(name,img,fmt='PNG',q=88):
 buf=io.BytesIO(); img.save(buf,fmt,quality=q) if fmt=='JPEG' else img.save(buf,fmt)
 d=buf.getvalue(); open(ROOT+name+'.b64','w').write(base64.b64encode(d).decode())
 print(name,img.size,len(d)//1024,'KB')
src=Image.open('/home/hatch/workspace/user/files/1000503412_20_ozep.jpg').convert('RGB')
def screen_crop(name,box,thr=18):
 c=src.crop(box); a=np.asarray(c).astype(float)
 alpha=np.clip((a.max(axis=2)-thr)*(255/max(1,255-thr)),0,255)
 alpha=np.asarray(Image.fromarray(alpha.astype('uint8')).filter(ImageFilter.GaussianBlur(1.2))).astype(float)
 yy,xx=np.mgrid[0:alpha.shape[0],0:alpha.shape[1]]; edge=np.minimum(np.minimum(xx,alpha.shape[1]-1-xx),np.minimum(yy,alpha.shape[0]-1-yy)); alpha*=np.clip(edge/6,0,1)
 save(name,Image.fromarray(np.dstack([a,alpha]).astype('uint8'),'RGBA'))
screen_crop('search_note',(18,162,278,352))
screen_crop('search_flame',(34,584,116,672))
screen_crop('search_magnifier',(82,462,168,550),thr=120)
screen_crop('search_mic',(750,458,802,548),thr=140)
# 背景:沿用比例版生成法,底部流光弧线原图提亮35%+饱和,不抬高
bg=src.filter(ImageFilter.GaussianBlur(46)); bg=ImageEnhance.Brightness(bg).enhance(0.72); bg=ImageEnhance.Color(bg).enhance(1.12)
def feather(base,patch,xy,feather):
 yy,xx=np.mgrid[0:patch.height,0:patch.width]
 edge=np.minimum(np.minimum(xx,patch.width-1-xx),np.minimum(yy,patch.height-1-yy))
 m=Image.fromarray((np.clip(edge/feather,0,1)*255).astype('uint8')).filter(ImageFilter.GaussianBlur(24))
 base.paste(patch,xy,m)
feather(bg,src.crop((0,0,1152,165)),(0,0),80)
feather(bg,src.crop((560,0,1152,380)),(560,0),150)
arc=src.crop((0,1620,1152,2048)); arc=ImageEnhance.Brightness(arc).enhance(1.38); arc=ImageEnhance.Color(arc).enhance(1.25)
feather(bg,arc,(0,1620),150)
arr=np.asarray(bg).astype(float); yy,xx=np.mgrid[0:2048,0:1152]
mask=np.clip((620-xx)/260,0,1)*np.clip((yy-90)/120,0,1)*np.clip((400-yy)/140,0,1)
arr*=(1-0.72*mask)[:,:,None]
bg=Image.fromarray(arr.astype('uint8')).resize((864,1536),Image.LANCZOS)
save('search_bg',bg,'JPEG',87)
print('done')
