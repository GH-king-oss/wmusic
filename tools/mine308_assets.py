#!/usr/bin/env python3
"""308我的页素材:定稿效果图裁流星卡底+头像圆,5+2小图标圆裁透明,压缩进assets-b64。"""
import base64, io, os
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance
SRC=os.path.expanduser("~/workspace/your_files/我的页下载图标重新设计效果图模拟预览.png")
ICONS=os.path.expanduser("~/workspace/your_files/我的页小图标素材")
OUT=os.path.expanduser("~/workspace/wmusic/app/assets-b64")
def save(name,im,fmt="WEBP",q=82):
 b=io.BytesIO(); im.save(b,fmt,quality=q,method=6)
 data=b.getvalue(); open(os.path.join(OUT,name+".b64"),"w").write(base64.encodebytes(data).decode())
 print(name,im.size,fmt,len(data))
def circle(im,size,r_frac=0.465,feather=3):
 im=im.convert("RGBA"); w,h=im.size; s=min(w,h)
 im=im.crop(((w-s)//2,(h-s)//2,(w-s)//2+s,(h-s)//2+s)).resize((size,size),Image.LANCZOS)
 mask=Image.new("L",(size*4,size*4),0); d=ImageDraw.Draw(mask)
 r=size*4*r_frac; c=size*2; d.ellipse([c-r,c-r,c+r,c+r],fill=255)
 mask=mask.resize((size,size),Image.LANCZOS).filter(ImageFilter.GaussianBlur(feather/2))
 im.putalpha(mask); return im
mock=Image.open(SRC).convert("RGB")
# 流星卡底:取定稿卡右半流星区(无头像/文字/数字)放大铺满,左下压暗保文字清晰
bg=mock.crop((785,518,1322,892)).resize((1280,868),Image.LANCZOS).crop((0,90,1280,744))
bg=ImageEnhance.Contrast(ImageEnhance.Brightness(bg).enhance(1.28)).enhance(1.12)
ov=Image.new("L",(1280,654),0); px=ov.load()
for x in range(1280):
 for y in range(0,654,4):
  v=int(90*max(0,1-x/760)+55*max(0,(y-360)/294))
  for yy in range(y,min(y+4,654)): px[x,yy]=min(150,v)
bg=Image.composite(Image.new("RGB",(1280,654),(16,8,44)),bg,ov)
glow=Image.new("L",(1280,654),0); gp=glow.load()
for y in range(654):
 v=int(120*max(0,(y-330)/324)**1.5)
 for x in range(0,1280,2): gp[x,y]=v; gp[min(x+1,1279),y]=v
bg=Image.composite(Image.new("RGB",(1280,654),(96,64,190)),bg,glow)
save("mine_card_bg",bg,"JPEG",84)
# 头像:定稿圆心(235,695)半径约150,连紫圈散光一起圆裁透明
av=mock.crop((235-175,695-175,235+175,695+175)).resize((352,352),Image.LANCZOS).convert("RGBA")
mask=Image.new("L",(1408,1408),0); d=ImageDraw.Draw(mask); d.ellipse([24,24,1384,1384],fill=255)
av.putalpha(mask.resize((352,352),Image.LANCZOS).filter(ImageFilter.GaussianBlur(1.2)))
save("mine_avatar",av,"WEBP",86)
mapping={"mine_icon_source":"icon_1.png","mine_icon_skin":"icon_3.png","mine_icon_backup":"icon_4.png",
 "mine_icon_restore":"icon_5.png","mine_icon_clear":"icon_6.png","mine_icon_about":"icon_7.png",
 "mine_icon_download":"icon_download_redesign.png","mine_icon_settings":"icon_settings_new.png"}
for name,f in mapping.items():
 save(name,circle(Image.open(os.path.join(ICONS,f)),224),"WEBP",84)
