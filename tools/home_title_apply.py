import base64,io,pathlib,cv2,numpy as np
from PIL import Image,ImageDraw,ImageFont
root=pathlib.Path('/home/hatch/workspace/wmusic')
home=Image.open(io.BytesIO(base64.b64decode((root/'app/assets-b64/home_cats.b64').read_text()))).convert('RGB')
assert home.size==(1890,1119)
# 实测:分类 y95-174中心134.5,全部 y90-134中心112,卡顶181
DY_CAT,DY_ALL=36,14  # 分类上移拉开卡框;全部上移14与分类中心98.5平齐
rx0,rx1,ry0,ry1=1687,1867,90,140
patch=np.array(home.crop((rx0,ry0,rx1,ry1))).astype(np.float32)
alpha=np.clip((patch.mean(axis=2)-35)/170.,0,1)
a=np.array(home).astype(int); s=a.sum(axis=2)
pink=(a[:,:,0]>150)&(a[:,:,1]<150)&(a[:,:,2]>100)
mask=np.zeros(a.shape[:2],np.uint8)
left=np.zeros_like(mask); left[80:180,40:300]=((s[80:180,40:300]>140)|pink[80:180,40:300])*255
right=np.zeros_like(mask); right[80:145,1680:1875]=(s[80:145,1680:1875]>110)*255
mask=cv2.dilate(left|right,np.ones((7,7),np.uint8))
out=Image.fromarray(cv2.inpaint(np.array(home),mask,9,cv2.INPAINT_TELEA))
font=ImageFont.truetype(str(root/'app/src/main/res/font/lyric.ttf'),82)
tmp=Image.new('L',(450,210),0); ImageDraw.Draw(tmp).text((0,0),'分类',font=font,fill=255); bb=tmp.getbbox()
ImageDraw.Draw(out).text((63-bb[0],95-DY_CAT-bb[1]),'分类',font=font,fill=(246,246,249))
base=np.array(out).astype(np.float32)
reg=base[ry0-DY_ALL:ry1-DY_ALL,rx0:rx1]
base[ry0-DY_ALL:ry1-DY_ALL,rx0:rx1]=patch*alpha[...,None]+reg*(1-alpha[...,None])
new=Image.fromarray(np.clip(base,0,255).astype(np.uint8))
ha,na=np.array(home).astype(int),np.array(new).astype(int)
assert (np.abs(ha-na).max(axis=2)[181:,:]==0).all(),'cards/spacing changed'
buf=io.BytesIO(); new.save(buf,'WEBP',quality=92)
(root/'app/assets-b64/home_cats.b64').write_text(base64.b64encode(buf.getvalue()).decode())
bright=na.sum(axis=2)>560; yy,xx=np.where(bright[:180,0:330]); print('分类 y',yy.min(),yy.max(),'中心',(yy.min()+yy.max())/2)
lum=na.mean(axis=2); yy,xx=np.where(lum[:180,1695:1860]>70); print('全部 y',yy.min(),yy.max(),'中心',(yy.min()+yy.max())/2)
print('cards below181 untouched, saved')
