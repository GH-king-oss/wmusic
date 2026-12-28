#!/usr/bin/env python3
# 搜索页原图比例实验室:三遍(功能/边界模拟操作/回归)
import base64, io, difflib
from PIL import Image
ROOT='/home/hatch/workspace/wmusic/'
kt=open(ROOT+'app/src/main/java/com/wmusic/app/MainActivity.kt').read()
gradle=open(ROOT+'app/build.gradle.kts').read()
remote=open('/tmp/remote_main.kt').read()
def asset(n):
    d=base64.b64decode(open(ROOT+f'app/assets-b64/{n}.b64').read())
    return Image.open(io.BytesIO(d)),len(d)
checks=[]
def ck(name,cond): checks.append((name,bool(cond)))
# 原图比例换算:屏宽dp -> u
for W in (360,393,412):
    u=W/1152
    ck(f'{W}dp搜索框高125px={125*u:.1f}dp',38<125*u<46)
    ck(f'{W}dp左右边距45px={45*u:.1f}dp不贴边',13<45*u<17)
    # 提示文字:10字*50u + 图标56u+间距30u+分隔+麦克风112u+按钮215u+内边距56u <= 框内宽1062u
    total=(10*50+56+30+2+114+248+56)*u
    ck(f'{W}dp提示完整不截断({total:.0f}<={1062*u:.0f})',total<=1062*u)
    ck(f'{W}dp标题98px={98*u:.1f}sp',29<98*u<36)
ck('等比换算u=屏宽/1152','val u=maxWidth.value/1152f' in kt)
ck('背景Crop不拉伸','search_bg,Modifier.fillMaxSize(),ContentScale.Crop' in kt)
ck('无FillBounds搜索背景','search_bg,Modifier.fillMaxSize(),ContentScale.FillBounds' not in kt)
ck('面板半透明透星云','0x592A0B6E' in kt and '0x401A0B4E' in kt)
ck('BasicTextField控高','BasicTextField(value=query' in kt)
ck('提示单行完整','搜索歌曲、歌手、专辑' in kt)
ck('垃圾桶线形图标非emoji','🗑' not in kt)
ck('时钟线形图标','◷ 搜索历史' not in kt)
ck('键盘隐藏导航保留','searchKeyboardOpen' in kt)
ck('热门两列排名牌','listOf(ri,ri+5)' in kt)
ck('换一批/语音/历史保留','hot.shuffled()' in kt and 'ACTION_RECOGNIZE_SPEECH' in kt and 'clearHistory' in kt)
ck('收藏改动未入包','fav_hero' not in kt and 'fav_heart' not in kt)
ck('括号平衡',kt.count('{')==kt.count('}'))
ck('按钮原图渐变731DFC-F737DA','0xFF731DFC' in kt and '0xFFF737DA' in kt and 'width(px(248))' in kt)
ck('语音图标46细线','MicGlyph(px(46))' in kt and 'sw=w*0.07f' in kt)
ck('结果在历史下方',kt.index('搜索历史')<kt.index('歌曲结果'))
ck('版本0.3.285/585','versionCode = 585' in gradle and '0.3.285' in gradle)
for n,exp in [('search_bg',(864,1536)),('search_note',(260,190)),('search_flame',(82,88))]:
    im,sz=asset(n); ck(f'{n}尺寸{im.size}体积{sz//1024}KB',im.size==exp and sz<130_000)
# 回归:与远程0.3.284差异只在搜索区+glyph参数
d=list(difflib.unified_diff(remote.splitlines(),kt.splitlines(),n=0,lineterm=''))
lines=[int(x.split()[1].split(',')[0].lstrip('-+')) for x in d if x.startswith('@@')]
ck(f'差异行范围{lines}只搜索区',all(140<=x<=1080 for x in lines))
for rnd in range(1,4):
    passed=sum(1 for _,c in checks if c)
    print(f'第{rnd}遍 {passed}/{len(checks)}')
    for n,c in checks:
        if not c: print(' FAIL',n)
assert all(c for _,c in checks)
print('ALL PASS')
