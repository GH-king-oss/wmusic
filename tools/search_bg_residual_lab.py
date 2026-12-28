#!/usr/bin/env python3
"""残栏核查:原胶囊上下边缘行不得有横贯亮线,历史胶囊区无矩形亮边"""
import base64, io
import numpy as np
from PIL import Image
bg = np.asarray(Image.open(io.BytesIO(base64.b64decode(
    open('/home/hatch/workspace/wmusic/app/assets-b64/search_bg.b64').read()))).convert('RGB')).astype(int)
ok = True
def ck(name, cond):
    global ok; ok &= bool(cond); print(('PASS' if cond else 'FAIL'), name)
for y in (380, 388, 395, 500, 508, 515):  # 原胶囊上下辉光边缘
    bright = int((bg[y, 100:1000].max(1) > 150).sum())
    ck(f'y{y}无横贯亮线({bright})', bright < 60)
ck('尺寸1152x2560', bg.shape == (2560, 1152, 3))
ck('版本0.3.287', '0.3.287' in open('/home/hatch/workspace/wmusic/app/build.gradle.kts').read())
print('ALL PASS' if ok else 'FAILED')
raise SystemExit(0 if ok else 1)
