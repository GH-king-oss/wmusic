# 搜索栏图标原图修复: 白线图标此前抠图把白线抠透明只剩蓝光残影(真机截图证实)
# 正确提取: 白度=min(R,G,B), 背景蓝紫 min 低, 白线 min 高 -> alpha=白度映射, 颜色纯白
from PIL import Image
import numpy as np, base64, io, os
SRC='/home/hatch/workspace/user/files/1000503412_36_2v5i.jpg'  # 定稿原图1152x2048
im=np.array(Image.open(SRC).convert('RGB')).astype(float)
mn=im.min(axis=2)
# (名称, 搜索窗, 输出尺寸含2px边) 尺寸=原图图标实测bbox
jobs=[('search_magnifier',(85,405,175,500)),('search_mic',(760,400,850,495))]
for name,(x0,y0,x1,y1) in jobs:
    sub=mn[y0:y1,x0:x1]>150
    ys,xs=np.where(sub)
    bx0,bx1,by0,by1=x0+xs.min(),x0+xs.max(),y0+ys.min(),y0+ys.max()
    print(name,'原图bbox',bx0,by0,bx1,by1,'w',bx1-bx0+1,'h',by1-by0+1)
    pad=3
    crop=mn[by0-pad:by1+pad+1,bx0-pad:bx1+pad+1]
    alpha=np.clip((crop-80)/(210-80),0,1)
    rgba=np.zeros((*crop.shape,4),dtype=np.uint8)
    rgba[...,0]=255;rgba[...,1]=255;rgba[...,2]=255
    rgba[...,3]=(alpha*255).astype(np.uint8)
    out=Image.fromarray(rgba,'RGBA')
    buf=io.BytesIO(); out.save(buf,format='PNG',optimize=True)
    data=buf.getvalue()
    open(f'/home/hatch/workspace/wmusic/app/assets-b64/{name}.b64','w').write(base64.b64encode(data).decode())
    out.save(f'/tmp/sicons/{name}_new.png')
    print(name,'输出',out.size,len(data),'bytes alpha>128像素',int((alpha>0.5).sum()))
