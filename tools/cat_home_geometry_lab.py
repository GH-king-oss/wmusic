# 实验室三遍:分类展开卡照主页四卡几何(0.3.280)
# 主页目标(586x296实测换算1044x528):标题字形左96顶303底405,副标题左94顶450底500,
# 箭头圈854,402-966,514。白像素包围盒中位数比对(个别亮背景卡污染,用中位数)。
import base64,io,pathlib,statistics
import numpy as np
from PIL import Image
root=pathlib.Path('/home/hatch/workspace/wmusic')
def load(n): return Image.open(io.BytesIO(base64.b64decode((root/f'app/assets-b64/{n}.b64').read_text()))).convert('RGB')
def bbox(im,zone,thr=215):
 a=np.array(im).astype(int);x0,y0,x1,y1=zone;sub=a[y0:y1,x0:x1]
 mask=sub.min(axis=2)>thr;ys,xs=np.where(mask)
 return (x0+xs.min(),y0+ys.min(),x0+xs.max(),y0+ys.max()) if len(xs) else None
main=(root/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
gradle=(root/'app/build.gradle.kts').read_text()
apply=(root/'tools/cat_home_geometry_apply.py').read_text()
for rnd in range(1,4):
 checks=[('版本0.3.280','0.3.280' in gradle and 'versionCode = 580' in gradle),
  ('标题106号主页位','truetype(FB,106,index=SC),94,271' in apply),
  ('副标题主页位','truetype(FR,52,index=SC),92,434' in apply),
  ('箭头圈主页位','ellipse([854,402,966,514]' in apply),
  ('首行衔接不翻倍','top=if(ri==0)0.dp else W*0.016f' in main),
  ('卡比例同主页','cardH=cardW*(528f/1044f)' in main),
  ('括号平衡',main.count('{')==main.count('}'))]
 rows=[]
 for i in range(5,54):
  c=load(f'catbg_{i:02d}'); checks.append((f'卡{i}尺寸',c.size==(1044,528)))
  rows.append((bbox(c,(0,280,760,440)),bbox(c,(0,440,760,528)),bbox(c,(800,380,1044,528))))
 med=lambda j,k:statistics.median([r[j][k] for r in rows if r[j]])
 checks+=[('标题左~96',abs(med(0,0)-96)<=4),('标题顶~303',abs(med(0,1)-303)<=4),
  ('标题底~405',abs(med(0,3)-405)<=5),('副标题左~94',abs(med(1,0)-94)<=4),
  ('副标题顶~450',abs(med(1,1)-450)<=4),('副标题底~500不贴边',abs(med(1,3)-500)<=5),
  ('箭头左854',med(2,0)==854),('箭头右966不贴边',med(2,2)==966),
  ('箭头上下402-514',med(2,1)==402 and med(2,3)==514)]
 bad=[n for n,ok in checks if not ok]
 print(f'第{rnd}遍 {len(checks)-len(bad)}/{len(checks)}','全过' if not bad else bad)
 assert not bad
print('标题中位数左/顶/底',med(0,0),med(0,1),med(0,3),'副标题',med(1,0),med(1,1),med(1,3),'箭头',med(2,0),med(2,1),med(2,2),med(2,3))
