# 分类字体统一按主页甜美女声量化标准(0.3.281)
# 甜美女声卡582x305实测:标题左9.1% 顶60.0% 高17.0% 四字宽37.3%;副标题左9.1% 顶84.9% 高8.9% 底边距6.6%
# 换算展开卡1044x528:标题左95 顶317 高90 四字宽390;副标题左95 顶448 高47 底495 底边距33;大小字间距41
# 旧版横拉1.45/1.22过宽且上移34/13px,本版标题98号横拉0.95、副标题52号不横拉。小图标/背景/粤语不动,上部280原像素贴回。
import base64,io,pathlib,re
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
 buf=io.BytesIO();img.save(buf,'JPEG',quality=92)
 (root/f'app/assets-b64/{n}.b64').write_text(base64.b64encode(buf.getvalue()).decode())
def text_layer(txt,font,stretch):
 tmp=Image.new('RGBA',(1600,240),(0,0,0,0));d=ImageDraw.Draw(tmp)
 d.text((4,4),txt,font=font,fill=(0,0,0,190));d.text((2,1),txt,font=font,fill=(255,255,255,255))
 tmp=tmp.crop(tmp.getbbox())
 if stretch!=1:tmp=tmp.resize((int(tmp.width*stretch),tmp.height),Image.LANCZOS)
 return tmp
def old_mask(i):
 m=Image.new('L',(1044,528),0)
 for txt,font,x,y,st in [(TITLES[i-1],ImageFont.truetype(FB,102,index=SC),94,282,1.45),
                         (SUBS[i-1],ImageFont.truetype(FR,52,index=SC),92,434,1.22)]:
  layer=text_layer(txt,font,st).split()[3]
  m.paste(255,(x,y),layer)
 return ndimage.binary_dilation(np.array(m)>0,iterations=4)
def fix(i):
 orig=load(f'catbg_{i:02d}');assert orig.size==(1044,528)
 a=np.array(orig).astype(np.float32);tm=old_mask(i)
 _,idx=ndimage.distance_transform_edt(tm,return_indices=True)
 filled=a[idx[0],idx[1]]
 blur=np.array(Image.fromarray(np.clip(filled,0,255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))).astype(np.float32)
 a[tm]=blur[tm]
 img=Image.fromarray(np.clip(a,0,255).astype(np.uint8)).convert('RGBA')
 img.paste(orig.crop((0,0,1044,280)),(0,0))
 img.alpha_composite(text_layer(TITLES[i-1],ImageFont.truetype(FB,98,index=SC),0.95),(95,317))
 img.alpha_composite(text_layer(SUBS[i-1],ImageFont.truetype(FR,52,index=SC),1.0),(95,448))
 return img.convert('RGB')
if __name__=='__main__':
 for i in range(5,54):
  save(f'catbg_{i:02d}',fix(i));print(i,TITLES[i-1])
 print('done 49 expanded, home_cats untouched')
