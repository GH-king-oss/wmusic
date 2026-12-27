# 分类字体自然字形49卡(0.3.282):不压缩不拉伸,横向缩放系数=1.0
# 甜美女声标准(1044x528):标题左95顶317高90;副标题左95顶448高47底495底边距33;间距41
# 自然字形:标题93号,副标题49号。小图标/背景/粤语不动,上部280原像素贴回,主页四卡不动。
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
def text_layer(txt,font):
 tmp=Image.new('RGBA',(1600,240),(0,0,0,0));d=ImageDraw.Draw(tmp)
 d.text((4,4),txt,font=font,fill=(0,0,0,190));d.text((2,1),txt,font=font,fill=(255,255,255,255))
 return tmp.crop(tmp.getbbox())  # 自然字形,只绘制不resize
def old_mask(i):
 # 擦除0.3.281文字:标题98号横拉0.95@(95,317),副标题52号@(95,448)
 m=Image.new('L',(1044,528),0)
 for txt,font,x,y,st in [(TITLES[i-1],ImageFont.truetype(FB,98,index=SC),95,317,0.95),
                         (SUBS[i-1],ImageFont.truetype(FR,52,index=SC),95,448,1.0)]:
  layer=text_layer(txt,font)
  if st!=1: layer=layer.resize((int(layer.width*st),layer.height),Image.LANCZOS)
  m.paste(255,(x,y),layer.split()[3])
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
 img.alpha_composite(text_layer(TITLES[i-1],ImageFont.truetype(FB,93,index=SC)),(95,317))
 img.alpha_composite(text_layer(SUBS[i-1],ImageFont.truetype(FR,49,index=SC)),(95,448))
 return img.convert('RGB')
if __name__=='__main__':
 for i in range(5,54):
  save(f'catbg_{i:02d}',fix(i));print(i,TITLES[i-1])
 print('done 49 expanded natural font, home untouched')
