# 实验室三遍:分类去右下圆+字体照主页(0.3.280)
import base64,io,pathlib,statistics
import numpy as np
from PIL import Image
root=pathlib.Path('/home/hatch/workspace/wmusic'); before=pathlib.Path('/tmp/cat280-before')
def load(n,base=None):
 p=(base/f'{n}.b64') if base else (root/f'app/assets-b64/{n}.b64')
 return Image.open(io.BytesIO(base64.b64decode(p.read_text()))).convert('RGB')
def bbox(im,zone,thr=215):
 a=np.array(im).astype(int);x0,y0,x1,y1=zone;sub=a[y0:y1,x0:x1]
 mask=sub.min(axis=2)>thr;ys,xs=np.where(mask)
 return (x0+xs.min(),y0+ys.min(),x0+xs.max(),y0+ys.max()) if len(xs) else None
main=(root/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
gradle=(root/'app/build.gradle.kts').read_text(); apply=(root/'tools/cat_nocircle_apply.py').read_text()
for rnd in range(1,4):
 checks=[('版本0.3.280','0.3.280' in gradle and 'versionCode = 580' in gradle),
  ('标题宽体1.45','102,index=SC),94,282,1.45' in apply),('副标题宽体1.22','52,index=SC),92,434,1.22' in apply),
  ('右下圆去除','inpaint_disc(orig,910,458,60)' in apply),('小图标区原像素','paste(orig.crop((0,0,1044,280))' in apply),
  ('首行衔接不翻倍','top=if(ri==0)0.dp else W*0.016f' in main),('卡比例同主页','cardH=cardW*(528f/1044f)' in main),
  ('括号平衡',main.count('{')==main.count('}'))]
 rows=[];icon_diff=[];disc_diff=[]
 for i in range(5,54):
  c=load(f'catbg_{i:02d}');checks.append((f'卡{i}尺寸',c.size==(1044,528)))
  rows.append((bbox(c,(0,280,760,440)),bbox(c,(0,440,760,528))))
  if before.exists():
   b=load(f'catbg_{i:02d}',before)
   icon_diff.append(np.abs(np.array(c)[:250].astype(int)-np.array(b)[:250].astype(int)).mean())
   yy,xx=np.mgrid[0:528,0:1044];disc=((xx-910)**2+(yy-458)**2)<=56**2
   disc_diff.append(np.abs(np.array(c)[disc].astype(int)-np.array(b)[disc].astype(int)).mean())
 med=lambda j,k:statistics.median([r[j][k] for r in rows if r[j]])
 widths=[r[0][2]-r[0][0] for r in rows if r[0]]
 checks+=[('标题左~96',abs(med(0,0)-96)<=5),('标题顶主页位',abs(med(0,1)-283)<=5),
  ('副标题左~94',abs(med(1,0)-94)<=5),('副标题底不贴边',abs(med(1,3)-482)<=6),
  ('标题宽体中位>430',statistics.median(widths)>430)]
 if before.exists():
  checks+=[('小图标区未动(JPEG差<3)',max(icon_diff)<3),('右下圆区已改',statistics.median(disc_diff)>3)]
  # 粤语(6)背景:上部+右侧非文字非圆区与改前一致
  c=np.array(load('catbg_06')).astype(int);b=np.array(load('catbg_06',before)).astype(int)
  checks.append(('粤语背景图标未动',np.abs(c[:280]-b[:280]).mean()<3))
  home=load('home_cats');hb=load('home_cats',before)
  checks.append(('主页四卡尺寸',home.size==(1260,757)))
  checks.append(('主页右下圆区已改',np.abs(np.array(home)[340:425,500:585].astype(int)-np.array(hb)[340:425,500:585].astype(int)).mean()>2))
 bad=[n for n,ok in checks if not ok]
 print(f'第{rnd}遍 {len(checks)-len(bad)}/{len(checks)}','全过' if not bad else bad)
 assert not bad
print('标题中位左/顶/宽',med(0,0),med(0,1),statistics.median(widths),'副标题左/底',med(1,0),med(1,3),
      '图标区最大差',round(max(icon_diff),2) if icon_diff else None)
