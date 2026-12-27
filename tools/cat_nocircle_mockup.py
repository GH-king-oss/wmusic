# 效果图:分类卡去右下圆 + 展开卡字体照主页四卡(宽体比例) ; 不改素材不推送
import base64,io,pathlib,re
import numpy as np
from PIL import Image,ImageDraw,ImageFont,ImageFilter
from scipy import ndimage
root=pathlib.Path('/home/hatch/workspace/wmusic')
src=(root/'tools/cat_uniform_fix.py').read_text()
TITLES=re.search(r'TITLES="([^"]+)"',src).group(1).split('|')
SUBS=re.search(r'SUBS="([^"]+)"',src).group(1).split('|')
FB='/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc'
FR='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
SC=2
def load(n): return Image.open(io.BytesIO(base64.b64decode((root/f'app/assets-b64/{n}.b64').read_text()))).convert('RGB')
def inpaint_disc(img,cx,cy,r,iters=0):
 # 镜像纹理填充:左邻背景翻转补圆区,向外羽化,无涂抹痕
 a=np.array(img).astype(np.float32); h,w=a.shape[:2]
 yy,xx=np.mgrid[0:h,0:w]
 m=((xx-cx)**2+(yy-cy)**2)<=r*r
 sx=2*(cx-r)-xx; sy=yy
 dist_out=ndimage.distance_transform_edt(~m)
 alpha=np.where(m,1.0,np.clip(1-dist_out/14,0,1))[...,None]
 filled=a.copy()
 valid=(alpha[...,0]>0)&(sx>=0)&(sx<w)
 filled[valid]=a[sy[valid],sx[valid]]
 out=a*(1-alpha)+filled*alpha
 return Image.fromarray(np.clip(out,0,255).astype(np.uint8))
def glyph_mask(items):
 m=Image.new('L',(1044,528),0); d=ImageDraw.Draw(m)
 for txt,f,x,y in items:
  d.text((x+2,y+3),txt,font=f,fill=255); d.text((x,y),txt,font=f,fill=255)
 return np.array(m)>0
def draw_stretched(base,txt,font,x,y,stretch):
 # 渲染文字层后横向拉伸,模拟主页宽体字(主页标题字宽/字高~1.7,普通黑体~1.05)
 tmp=Image.new('RGBA',(1400,220),(0,0,0,0)); d=ImageDraw.Draw(tmp)
 d.text((4,4),txt,font=font,fill=(0,0,0,190))
 d.text((2,1),txt,font=font,fill=(255,255,255,255))
 bbox=tmp.getbbox(); tmp=tmp.crop(bbox)
 tmp=tmp.resize((int(tmp.width*stretch),tmp.height),Image.LANCZOS)
 base.alpha_composite(tmp,(x,y))
 return tmp.width,tmp.height
def fix_expanded(i):
 orig=load(f'catbg_{i:02d}')
 img=inpaint_disc(orig,910,458,60)
 a=np.array(img).astype(np.float32)
 tm=glyph_mask([(TITLES[i-1],ImageFont.truetype(FB,106,index=SC),94,271),
                (SUBS[i-1],ImageFont.truetype(FR,52,index=SC),92,434)])
 tm=ndimage.binary_dilation(tm,iterations=3)
 _,idx=ndimage.distance_transform_edt(tm,return_indices=True)
 filled=a[idx[0],idx[1]]
 blur=np.array(Image.fromarray(np.clip(filled,0,255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))).astype(np.float32)
 a[tm]=blur[tm]
 img=Image.fromarray(np.clip(a,0,255).astype(np.uint8)).convert('RGBA')
 img.paste(orig.crop((0,0,1044,280)),(0,0))  # 小图标区原像素不动(圆在y402以下不受影响)
 # 标题:主页字形左96/顶314/高91(换算1044卡);102号+横拉1.45 -> 字宽接近主页61%卡宽
 tw,th=draw_stretched(img,TITLES[i-1],ImageFont.truetype(FB,102,index=SC),94,282,1.45)
 # 副标题:主页左94/顶450/底496;52号+横拉1.22
 sw,sh=draw_stretched(img,SUBS[i-1],ImageFont.truetype(FR,52,index=SC),92,434,1.22)
 print(i,TITLES[i-1],'title',tw,th,'sub',sw,sh)
 return img.convert('RGB')
# 主页四卡去圆
home=load('home_cats')
for cx,cy in [(542,382),(1149,382),(542,693),(1149,693)]:
 home=inpaint_disc(home,cx,cy,42)
W=1080
home_s=home.resize((W,int(757*W/1260)),Image.LANCZOS)
cardW,cardH=501,253; margin,gap=30,17
rows=4
H=home_s.height+rows*cardH+(rows-1)*gap+24
canvas=Image.new('RGB',(W,H),(8,6,20))
canvas.paste(home_s,(0,0))
mask=Image.new('L',(cardW,cardH),0); md=ImageDraw.Draw(mask)
md.rounded_rectangle([0,0,cardW-1,cardH-1],radius=24,fill=255)
for r in range(rows):
 for c in range(2):
  i=5+r*2+c
  card=fix_expanded(i).resize((cardW,cardH),Image.LANCZOS)
  x=margin+c*(cardW+gap); y=home_s.height+r*(cardH+gap)
  canvas.paste(card,(x,y),mask)
  ov=Image.new('RGBA',canvas.size,(0,0,0,0)); d=ImageDraw.Draw(ov)
  d.rounded_rectangle([x,y,x+cardW-1,y+cardH-1],radius=24,outline=(255,255,255,64),width=1)
  canvas.paste(Image.alpha_composite(canvas.convert('RGBA'),ov).convert('RGB'),(0,0))
out='/home/hatch/workspace/your_files/分类卡去右下圆字体照主页效果图模拟预览.jpg'
canvas.save(out,quality=92)
print(out,canvas.size)
