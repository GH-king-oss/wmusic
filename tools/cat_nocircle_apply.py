# 分类卡去右下圆 + 展开卡字体照主页四卡宽体比例(0.3.280,用户2026-12-28批准效果图执行)
# 小图标不改、粤语背景/图标不改:上部280px原像素贴回,只动文字区与右下圆区。
import base64,io,pathlib,re,sys
import numpy as np
from PIL import Image,ImageDraw,ImageFont,ImageFilter
from scipy import ndimage
root=pathlib.Path('/home/hatch/workspace/wmusic')
src=(root/'tools/cat_uniform_fix.py').read_text()
TITLES=re.search(r'TITLES="([^"]+)"',src).group(1).split('|')
SUBS=re.search(r'SUBS="([^"]+)"',src).group(1).split('|')
assert len(TITLES)==53 and TITLES[5]=='粤语' and TITLES[40]=='复古风'
FB='/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc'
FR='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
SC=2
def load(n): return Image.open(io.BytesIO(base64.b64decode((root/f'app/assets-b64/{n}.b64').read_text()))).convert('RGB')
def save(n,img):
 buf=io.BytesIO(); img.save(buf,'JPEG',quality=92)
 (root/f'app/assets-b64/{n}.b64').write_text(base64.b64encode(buf.getvalue()).decode())
def inpaint_disc(img,cx,cy,r):
 a=np.array(img).astype(np.float32); h,w=a.shape[:2]
 yy,xx=np.mgrid[0:h,0:w]
 m=((xx-cx)**2+(yy-cy)**2)<=r*r
 sx=2*(cx-r)-xx; sy=yy
 dist_out=ndimage.distance_transform_edt(~m)
 alpha=np.where(m,1.0,np.clip(1-dist_out/14,0,1))[...,None]
 filled=a.copy(); valid=(alpha[...,0]>0)&(sx>=0)&(sx<w)
 filled[valid]=a[sy[valid],sx[valid]]
 return Image.fromarray(np.clip(a*(1-alpha)+filled*alpha,0,255).astype(np.uint8))
def glyph_mask(items):
 m=Image.new('L',(1044,528),0); d=ImageDraw.Draw(m)
 for txt,f,x,y in items:
  d.text((x+2,y+3),txt,font=f,fill=255); d.text((x,y),txt,font=f,fill=255)
 return np.array(m)>0
def draw_stretched(base,txt,font,x,y,stretch):
 tmp=Image.new('RGBA',(1400,220),(0,0,0,0)); d=ImageDraw.Draw(tmp)
 d.text((4,4),txt,font=font,fill=(0,0,0,190)); d.text((2,1),txt,font=font,fill=(255,255,255,255))
 tmp=tmp.crop(tmp.getbbox()); tmp=tmp.resize((int(tmp.width*stretch),tmp.height),Image.LANCZOS)
 base.alpha_composite(tmp,(x,y)); return tmp.width,tmp.height
def fix_expanded(i):
 orig=load(f'catbg_{i:02d}'); assert orig.size==(1044,528)
 img=inpaint_disc(orig,910,458,60)  # 右下圆去掉,镜像纹理补
 a=np.array(img).astype(np.float32)
 tm=glyph_mask([(TITLES[i-1],ImageFont.truetype(FB,106,index=SC),94,271),
                (SUBS[i-1],ImageFont.truetype(FR,52,index=SC),92,434)])
 tm=ndimage.binary_dilation(tm,iterations=3)
 _,idx=ndimage.distance_transform_edt(tm,return_indices=True)
 filled=a[idx[0],idx[1]]
 blur=np.array(Image.fromarray(np.clip(filled,0,255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))).astype(np.float32)
 a[tm]=blur[tm]
 img=Image.fromarray(np.clip(a,0,255).astype(np.uint8)).convert('RGBA')
 img.paste(orig.crop((0,0,1044,280)),(0,0))  # 小图标区原像素不动
 draw_stretched(img,TITLES[i-1],ImageFont.truetype(FB,102,index=SC),94,282,1.45)
 draw_stretched(img,SUBS[i-1],ImageFont.truetype(FR,52,index=SC),92,434,1.22)
 return img.convert('RGB')
if __name__=='__main__':
 home=load('home_cats')
 for cx,cy in [(542,382),(1149,382),(542,693),(1149,693)]:
  home=inpaint_disc(home,cx,cy,42)
 save('home_cats',home); print('home_cats done',home.size)
 for i in range(5,54):
  save(f'catbg_{i:02d}',fix_expanded(i)); print(i,TITLES[i-1])
 print('done 49 expanded + home_cats')
