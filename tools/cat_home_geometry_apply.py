# 分类展开卡照主页四卡几何一模一样(0.3.280)
# 主页卡实测(home_cats内卡586x296):标题字形左54顶170高57,副标题左53顶252高26底边距18,
# 右下箭头圈x479-542/y225-288(直径63,右边距44);小图标与展开卡同大同位,不动。
# 旧展开卡(1044x528):标题100号字形顶326高91,副标题顶467底513底边距15,箭头圈中心962右边距27
# ->文字偏小偏下贴边、箭头贴右边。按主页比例sx=1044/586,sy=528/296换算重绘:
# 标题106号@(94,271)字形左96顶303高102;副标题52号@(92,434)字形左94顶450底500;
# 箭头圈中心(910,458)直径112,右边距78/底边距14,与主页同比例。背景/小图标不动。
import base64,io,pathlib,re,sys
import numpy as np
from PIL import Image,ImageDraw,ImageFont,ImageFilter
from scipy import ndimage
root=pathlib.Path('/home/hatch/workspace/wmusic')
src=(root/'tools/cat_uniform_fix.py').read_text()
TITLES=re.search(r'TITLES="([^"]+)"',src).group(1).split('|')
SUBS=re.search(r'SUBS="([^"]+)"',src).group(1).split('|')
assert len(TITLES)==53 and len(SUBS)==53 and TITLES[40]=='复古风'
FB='/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc'
FR='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
SC=2
def load(n): return Image.open(io.BytesIO(base64.b64decode((root/f'app/assets-b64/{n}.b64').read_text()))).convert('RGB')
def save(n,img):
 buf=io.BytesIO(); img.save(buf,'JPEG',quality=92)
 (root/f'app/assets-b64/{n}.b64').write_text(base64.b64encode(buf.getvalue()).decode())
def glyph_mask(items):
 m=Image.new('L',(1044,528),0); d=ImageDraw.Draw(m)
 for txt,f,x,y in items:
  d.text((x+2,y+3),txt,font=f,fill=255); d.text((x,y),txt,font=f,fill=255)
 return np.array(m)>0
def fix(i):
 orig=load(f'catbg_{i:02d}'); assert orig.size==(1044,528)
 a=np.array(orig).astype(np.float32)
 # 1) 旧箭头圈整盘擦除:小区域扩散填充(拉普拉斯迭代),背景自然延续
 yy,xx=np.mgrid[0:528,0:1044]
 disc=((xx-962)**2+(yy-448)**2)<=58**2
 x0,x1,y0,y1=895,1044,380,528
 sub=a[y0:y1,x0:x1].copy(); m=disc[y0:y1,x0:x1]
 sub[m]=sub[~m].mean(axis=0)
 for _ in range(400):
  avg=(np.roll(sub,1,0)+np.roll(sub,-1,0)+np.roll(sub,1,1)+np.roll(sub,-1,1))/4
  sub[m]=avg[m]
 a[y0:y1,x0:x1]=sub
 # 2) 旧文字擦除:字形掩膜膨胀后最近邻填充+模糊融合,只动字形处,背景/图标不动
 tm=glyph_mask([(TITLES[i-1],ImageFont.truetype(FB,100,index=SC),93,295),
                (SUBS[i-1],ImageFont.truetype(FR,52,index=SC),95,450)])
 tm=ndimage.binary_dilation(tm,iterations=3)
 _,idx=ndimage.distance_transform_edt(tm,return_indices=True)
 filled=a[idx[0],idx[1]]
 blur=np.array(Image.fromarray(np.clip(filled,0,255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))).astype(np.float32)
 a[tm]=blur[tm]
 img=Image.fromarray(np.clip(a,0,255).astype(np.uint8)).convert('RGBA')
 # 上部小图标区原像素贴回,保证不动(JPEG重编码前)
 img.paste(orig.crop((0,0,1044,280)),(0,0))
 d=ImageDraw.Draw(img)
 for txt,f,x,y in [(TITLES[i-1],ImageFont.truetype(FB,106,index=SC),94,271),
                   (SUBS[i-1],ImageFont.truetype(FR,52,index=SC),92,434)]:
  d.text((x+2,y+3),txt,font=f,fill=(0,0,0,180)); d.text((x,y),txt,font=f,fill=(255,255,255,255))
 # 3) 箭头圈照主页位置:中心(910,458)直径112
 ov=Image.new('RGBA',img.size,(0,0,0,0)); od=ImageDraw.Draw(ov)
 od.ellipse([854,402,966,514],fill=(10,10,24,70),outline=(255,255,255,235),width=3)
 od.line([(902,436),(926,458),(902,480)],fill=(255,255,255,255),width=5,joint='curve')
 return Image.alpha_composite(img,ov).convert('RGB')
if __name__=='__main__':
 idx=[int(x) for x in sys.argv[1:]] or list(range(5,54))
 for i in idx: save(f'catbg_{i:02d}',fix(i))
 print('done',idx)
