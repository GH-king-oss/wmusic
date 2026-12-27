import base64,io,pathlib,cv2,numpy as np
from PIL import Image,ImageDraw,ImageFont
import importlib.util
spec=importlib.util.spec_from_file_location('u','/home/hatch/workspace/wmusic/tools/cat_uniform_fix.py')
u=importlib.util.module_from_spec(spec); spec.loader.exec_module(u)
root=pathlib.Path('/home/hatch/workspace/wmusic')
FB='/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc'
FR='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
SC=2  # Noto Sans CJK SC简体,复字偏旁正确(index0=JP变体)
assert u.TITLES[40]=='复古风'
def load(n): return Image.open(io.BytesIO(base64.b64decode((root/f'app/assets-b64/{n}.b64').read_text()))).convert('RGB')
def save(n,img,fmt='JPEG',q=92):
 buf=io.BytesIO(); img.save(buf,fmt,quality=q) if fmt=='JPEG' else img.save(buf,fmt)
 (root/f'app/assets-b64/{n}.b64').write_text(base64.b64encode(buf.getvalue()).decode())
# --- home_cats标题:分类调高去圆点,全部与分类平齐(截图1260x746逻辑x1.5=1890x1119) ---
home=load('home_cats'); assert home.size==(1890,1119),home.size
S=1.5; DY_CAT,DY_ALL=int(24*S),int(8*S)
a=np.array(home).astype(int)
rx0,rx1,ry0,ry1=[int(v*S) for v in (1125,1245,488,532)]
patch=np.array(home.crop((rx0,ry0,rx1,ry1))).astype(np.float32)
alpha=np.clip((patch.mean(axis=2)-35)/170.,0,1)
mask=np.zeros(a.shape[:2],np.uint8); s=a.sum(axis=2)
pink=(a[:,:,0]>150)&(a[:,:,1]<150)&(a[:,:,2]>100)
y0,y1,x0,x1=[int(v*S) for v in (485,552,25,195)]
left=np.zeros_like(mask); left[y0:y1,x0:x1]=((s[y0:y1,x0:x1]>140)|pink[y0:y1,x0:x1])*255
y0,y1,x0,x1=[int(v*S) for v in (485,535,1125,1245)]
right=np.zeros_like(mask); right[y0:y1,x0:x1]=(s[y0:y1,x0:x1]>110)*255
mask=cv2.dilate(left|right,np.ones((7,7),np.uint8))
out=Image.fromarray(cv2.inpaint(np.array(home),mask,9,cv2.INPAINT_TELEA))
font=ImageFont.truetype(str(root/'app/src/main/res/font/lyric.ttf'),int(55*S))
tmp=Image.new('L',(450,210),0); ImageDraw.Draw(tmp).text((0,0),'分类',font=font,fill=255); bb=tmp.getbbox()
ImageDraw.Draw(out).text((int(42*S)-bb[0],int(498*S)-DY_CAT-bb[1]),'分类',font=font,fill=(246,246,249))
base=np.array(out).astype(np.float32)
reg=base[ry0-DY_ALL:ry1-DY_ALL,rx0:rx1]
base[ry0-DY_ALL:ry1-DY_ALL,rx0:rx1]=patch*alpha[...,None]+reg*(1-alpha[...,None])
home_new=Image.fromarray(np.clip(base,0,255).astype(np.uint8))
# 卡片区(标题带以下)必须原样:图间距不动
ha,na=np.array(home).astype(int),np.array(home_new).astype(int)
assert (np.abs(ha-na).max(axis=2)[int(555*S):,:]==0).all(),'cards changed'
save('home_cats',home_new,'WEBP',92)
print('home_cats title done, cards untouched')
# --- 主图4张从home原图整卡裁回原样 ---
boxes=[(56,181,934,621),(962,181,1839,621),(56,646,934,1086),(962,646,1839,1086)]
for i,bx in enumerate(boxes,1):
 save(f'catbg_{i:02d}',home.crop(bx).resize((1044,528),Image.LANCZOS))
print('home4 restored verbatim')
# --- 其余49张:只改文字照主页标准(SC字体),小图标/背景/右下圈不动 ---
for i in range(5,54):
 orig=load(f'catbg_{i:02d}'); assert orig.size==(1044,528)
 m=Image.new('L',(1044,528),0); md=ImageDraw.Draw(m)
 for txt,f,x,y in [(u.TITLES[i-1],ImageFont.truetype(FB,74,index=SC),38,350),
                   (u.SUBS[i-1],ImageFont.truetype(FR,40,index=SC),40,444),
                   (u.TITLES[i-1],ImageFont.truetype(FB,100,index=SC),93,295),
                   (u.SUBS[i-1],ImageFont.truetype(FR,52,index=SC),95,450)]:
  md.text((x+2,y+3),txt,font=f,fill=255); md.text((x,y),txt,font=f,fill=255)
 mask=cv2.dilate(np.array(m),np.ones((7,7),np.uint8))
 filled=cv2.inpaint(cv2.cvtColor(np.array(orig),cv2.COLOR_RGB2BGR),mask,5,cv2.INPAINT_NS)
 img=Image.fromarray(cv2.cvtColor(filled,cv2.COLOR_BGR2RGB)).convert('RGBA')
 d=ImageDraw.Draw(img)
 for txt,f,x,y in [(u.TITLES[i-1],ImageFont.truetype(FB,100,index=SC),93,295),
                   (u.SUBS[i-1],ImageFont.truetype(FR,52,index=SC),95,450)]:
  d.text((x+2,y+3),txt,font=f,fill=(0,0,0,180)); d.text((x,y),txt,font=f,fill=(255,255,255,255))
 img=img.convert('RGB')
 img.paste(orig.crop((0,0,1044,300)),(0,0))          # 小图标上部原样
 img.paste(orig.crop((820,300,1044,528)),(820,300)) # 右下圈原样
 oa,ia=np.array(orig).astype(int),np.array(img).astype(int)
 dd=np.abs(oa-ia).max(axis=2)>0
 assert not dd[:300,:].any() and not dd[300:,820:].any(),i
 save(f'catbg_{i:02d}',img)
print('49 cards text-only done (SC font, 复古风 included)')
