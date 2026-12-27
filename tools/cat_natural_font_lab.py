# 实验室三遍:分类自然字形49卡(0.3.282)不压缩不拉伸
import base64,io,pathlib,statistics
import numpy as np
from PIL import Image
root=pathlib.Path('/home/hatch/workspace/wmusic');before=pathlib.Path('/tmp/cat282-before')
def load(n,base=None):
 p=(base/f'{n}.b64') if base else (root/f'app/assets-b64/{n}.b64')
 return Image.open(io.BytesIO(base64.b64decode(p.read_text()))).convert('RGB')
def bbox(im,zone):
 a=np.array(im).astype(int);x0,y0,x1,y1=zone;sub=a[y0:y1,x0:x1]
 m=sub.min(2)>215;ys,xs=np.where(m)
 return (x0+xs.min(),y0+ys.min(),x0+xs.max(),y0+ys.max()) if len(xs) else None
main=(root/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
gradle=(root/'app/build.gradle.kts').read_text();apply=(root/'tools/cat_natural_font_apply.py').read_text()
for rnd in range(1,4):
 checks=[('版本0.3.282','0.3.282' in gradle and 'versionCode = 582' in gradle),
  ('标题93自然','FB,93,index=SC)),(95,317)' in apply),
  ('副标题49自然','FR,49,index=SC)),(95,448)' in apply),
  ('新字无resize','alpha_composite(text_layer' in apply and '横向缩放系数=1.0' in apply),
  ('小图标区原像素','paste(orig.crop((0,0,1044,280))' in apply),
  ('括号平衡',main.count('{')==main.count('}'))]
 rows=[];icon=[];home=[]
 for i in range(1,5):
  c=load(f'catbg_{i:02d}');b=load(f'catbg_{i:02d}',before)
  home.append(np.abs(np.array(c).astype(int)-np.array(b).astype(int)).mean())
 checks.append(('主页四卡未动',max(home)<0.01))
 for i in range(5,54):
  c=load(f'catbg_{i:02d}');checks.append((f'卡{i}尺寸',c.size==(1044,528)))
  rows.append((bbox(c,(0,300,760,440)),bbox(c,(0,440,760,528))))
  b=load(f'catbg_{i:02d}',before)
  icon.append(np.abs(np.array(c)[:250].astype(int)-np.array(b)[:250].astype(int)).mean())
 med=lambda j,k:statistics.median([r[j][k] for r in rows if r[j]])
 checks+=[('标题左95±3',abs(med(0,0)-95)<=3),('标题顶317±3',abs(med(0,1)-317)<=3),
  ('标题高90±5',abs((med(0,3)-med(0,1)+1)-90)<=5),
  ('副标题左95±3',abs(med(1,0)-95)<=3),('副标题顶448±3',abs(med(1,1)-448)<=3),
  ('副标题高47±4',abs((med(1,3)-med(1,1)+1)-47)<=4),
  ('大小字间距41±5',abs((med(1,1)-med(0,3)-1)-41)<=5),
  ('底边距33±5',abs((528-1-med(1,3))-33)<=5),
  ('小图标区未动',max(icon)<3)]
 bad=[n for n,ok in checks if not ok]
 print(f'第{rnd}遍 {len(checks)-len(bad)}/{len(checks)}','全过' if not bad else bad)
 assert not bad
print('标题左/顶/高',med(0,0),med(0,1),med(0,3)-med(0,1)+1,'副标题左/顶/高/底边距',med(1,0),med(1,1),med(1,3)-med(1,1)+1,527-med(1,3),'小图标最大差',round(max(icon),3))
