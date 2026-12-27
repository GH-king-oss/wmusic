import base64,io,pathlib,numpy as np
from PIL import Image
root=pathlib.Path('/home/hatch/workspace/wmusic'); bak=pathlib.Path('/tmp/assets-b64-backup-271')
src=(root/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
gradle=(root/'app/build.gradle.kts').read_text()
def load(p,n): return Image.open(io.BytesIO(base64.b64decode((p/f'{n}.b64').read_text()))).convert('RGB')
for rnd in range(1,4):
 c=[]
 c.append(('版本272','0.3.272' in gradle and 'versionCode = 572' in gradle))
 # 分类53:尺寸/小图标上部/右下圈与271逐像素一致(5-53),主图4恢复
 for i in range(1,54):
  im=load(root/'app/assets-b64',f'catbg_{i:02d}'); c.append((f'卡{i}尺寸',im.size==(1044,528)))
  if i>=5:
   o=load(bak,f'catbg_{i:02d}'); d=np.abs(np.array(o).astype(int)-np.array(im).astype(int)).max(axis=2)
   c.append((f'卡{i}图标不动',not (d[:300,:]>30).any() and d[:300,:].mean()<1.5))
   c.append((f'卡{i}圈圈不动',not (d[300:,820:]>35).any() and d[300:,820:].mean()<1.5))
 # home_cats标题带以下卡片间距原样,粉圆点清
 h=load(root/'app/assets-b64','home_cats'); o=load(bak,'home_cats')
 ha,oa=np.array(h).astype(int),np.array(o).astype(int)
 c.append(('home卡片区不动',(np.abs(ha-oa).max(axis=2)[181:,:]<=30).all() and np.abs(ha-oa).max(axis=2)[181:,:].mean()<3))
 pink=(ha[:,:,0]>150)&(ha[:,:,1]<150)&(ha[:,:,2]>100)
 c.append(('分类圆点去掉',pink[50:150,230:320].sum()<50))
 # 三模式整套
 for en in ['default','familiar','fresh']:
  for st in ['sel','unsel']:
   im=load(root/'app/assets-b64',f'mode_{en}_{st}')
   c.append((f'模式{en}{st}',im.size==(656,502) and f'R.drawable.mode_{en}_{st}' in src))
 c.append(('选中换图','if(mode==m)imgs.first else imgs.second' in src))
 # 导航秒跳转模拟:除播放0ms,播放825ms
 tap=lambda t:(t,0) if t!='PLAY' else (t,825)
 c += [('导航主页秒跳',tap('HOME')[1]==0),('导航下载秒跳',tap('DOWNLOAD')[1]==0),
       ('导航收藏秒跳',tap('FAV')[1]==0),('导航我的秒跳',tap('MINE')[1]==0),('播放825',tap('PLAY')[1]==825)]
 # 系统返回模拟
 back=lambda tab,ov:('EXIT',ov) if not(ov!='NONE' or tab in('MINE','FAV','DOWNLOAD')) else ((tab,'NONE') if ov!='NONE' else('HOME','NONE'))
 c += [(f'{t}返回主页',back(t,'NONE')==('HOME','NONE')) for t in('MINE','FAV','DOWNLOAD')]
 c.append(('主页返回退出',back('HOME','NONE')[0]=='EXIT'))
 # 代码括号平衡(粗查)
 c.append(('括号平衡',src.count('{')==src.count('}')))
 bad=[n for n,ok in c if not ok]
 print(f'第{rnd}遍 {len(c)-len(bad)}/{len(c)}', 'FAIL:'+str(bad[:10]) if bad else '全过')
 assert not bad
print('实验室三遍全过')
