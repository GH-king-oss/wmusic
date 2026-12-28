import base64,io
from PIL import Image
src=open('/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt').read()
checks=[]
def ck(n,c): checks.append((n,bool(c)))
for name,exp in [('search_magnifier',(55,57)),('search_mic',(48,63))]:
    d=base64.b64decode(open(f'/home/hatch/workspace/wmusic/app/assets-b64/{name}.b64').read())
    im=Image.open(io.BytesIO(d)).convert('RGBA')
    ck(name+'尺寸原图',im.size==exp)
    a=im.getchannel('A'); ck(name+'白线像素充足',sum(1 for v in a.getdata() if v>128)>400)
    ck(name+'四角透明',all(a.getpixel(p)==0 for p in [(0,0),(im.width-1,0),(0,im.height-1),(im.width-1,im.height-1)]))
    ck(name+'纯白线',all(im.getpixel((x,y))[:3]==(255,255,255) for y in range(im.height) for x in range(im.width) if a.getpixel((x,y))>200))
ck('放大镜显示原图尺寸','search_magnifier,Modifier.size(width=px(55),height=px(57))' in src)
ck('语音显示原图尺寸','search_mic,Modifier.size(width=px(48),height=px(63))' in src)
ck('版本0.3.286','0.3.286' in open('/home/hatch/workspace/wmusic/app/build.gradle.kts').read())
ck('括号平衡',src.count('{')==src.count('}'))
ck('收藏未入包','fav_hero' not in src)
for n,c in checks: print(('PASS' if c else 'FAIL'),n)
print(f"{sum(c for _,c in checks)}/{len(checks)}")
raise SystemExit(0 if all(c for _,c in checks) else 1)
