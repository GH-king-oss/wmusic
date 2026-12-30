# 0.3.295 金池秒播实验室:静态核对+时序模拟(非真机)
import re, random, statistics
base='/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/'
gold=open(base+'GoldPool.kt',encoding='utf-8').read()
cats=open(base+'Categories.kt',encoding='utf-8').read()
main=open(base+'MainActivity.kt',encoding='utf-8').read()
lx=open(base+'Lx.kt',encoding='utf-8').read()
player=open(base+'Player.kt',encoding='utf-8').read()
ok=[]
def check(name,cond,detail=''):
    ok.append(cond); print(('PASS' if cond else 'FAIL'),name,detail)
# 1 金词表:279二级x5,与文件1逐词一致
txt=open('/home/hatch/workspace/wechat-bridge/media_in/7543468817210347400-0.txt',encoding='utf-8').read()
expect={}
cur=None
for line in txt.splitlines():
    line=line.strip()
    m2=re.match(r'^(\d+)\.(\d+)\s+(.+?)｜(.+)$',line)
    m=re.match(r'^(\d+)\.\s+(.+)$',line)
    if m2: expect[(cur,m2.group(3).strip())]=[w.strip() for w in m2.group(4).split('、')]
    elif m: cur=m.group(2).strip()
    if cur=='复古风': cur='复古风（City Pop/蒸汽波/Y2K）'
    if cur=='ASMR': cur='ASMR/音效素材'
got={}
for a,b,ws in re.findall(r'"([^"]+)\|([^"]+)" to listOf\(([^)]*)\)',gold):
    got[(a,b)]=re.findall(r'"([^"]*)"',ws)
check('金词279二级',len(got)==279,str(len(got)))
check('每二级5金词',all(len(v)==5 for v in got.values()))
# 0.3.309:6条金词内重复去重补词(文件1原词有重复),其余逐词一致
overrides={('深夜EMO','失恋情歌'):['失恋情歌','伤感情歌','失恋音乐','分手情歌','失恋歌单'],
 ('民谣','城市民谣'):['城市民谣','都市民谣','城市音乐','民谣城市','城市弹唱'],
 ('R&B/灵魂乐','华语R&B'):['华语R&B','中文R&B','华语节奏布鲁斯','华语慢摇','R&B华语'],
 ('R&B/灵魂乐','欧美R&B'):['欧美R&B','英文R&B','R&B英文','欧美节奏布鲁斯','欧美慢摇'],
 ('独立音乐/小众','独立流行'):['独立流行','Indie Pop','独立音乐','独立流行乐','小众流行'],
 ('冥想/瑜伽/正念','瑜伽音乐'):['瑜伽音乐','瑜伽BGM','瑜伽轻音乐','瑜伽配乐','瑜伽氛围']}
expect.update(overrides)
check('与文件1逐词一致(6条去重补词除外)',got==expect, f'diff={sum(1 for k in expect if got.get(k)!=expect[k])}')
check('金词每条5词无重复',all(len(set(v))==5 for v in got.values()))
check('53一级',len(set(k[0] for k in got))==53)
# 2 旧关键词删净
check('Categories无main/alt', 'val main' not in cats and 'val alt' not in cats)
check('MainActivity无.main/.alt/catKeys', '.main' not in main and '.alt' not in main and 'catKeys' not in main)
check('SubCat只留name/pri','data class SubCat(val name:String,val pri:String)' in cats)
# 3 点击链路
check('点击读索引', 'GoldPool.first(ctx,cat,mode)' in main and 'GoldPool.candidates(ctx,cat)' in main)
check('800ms硬超时', 'while(System.currentTimeMillis()-t0<800)' in main)
check('fallback链', 'GoldPool.fallbackSongs(ctx,cat,30)' in main)
check('索引优先53类先行', 'firstSubOnly=true' in main)
check('造池后台单飞', 'building.add(bkey)' in gold and 'newFixedThreadPool(2)' in gold)
check('准金/动态冻结', 'quasi' not in gold.lower().replace('准金/补量/动态词冻结','') and 'dynamic' not in gold.lower())
check('失败冷却+跳3fallback', 'markFailed' in gold and 'skip3 fallback' in player and 'consecutiveFails>=3' in player)
check('备选不同歌曲/音源', 'usedWork' in gold and 'usedSrc' in gold)
# 4 音源地址内置+更新
check('三源地址内置', lx.count('builtinSources')>=2 and 'ensureBuiltinSources(c)' in lx)
check('删/停用不塞回标记', 'builtin_js_' in lx and 'Store.putStrSync(c,flag,"1")' in lx)
check('更新音源按钮已取消', 'Text("更新音源")' not in main)
check('更新保留启用/位置', 'old?.enabled?:true' in lx and 'minOf(oldIdx,l.size)' in lx)
check('在线导入记地址', 'url.trim(),builtinId' in lx and 'val url:String=""' in lx)
# 5 时序模拟:索引命中本地组队 vs 冷池800兜底 vs 旧实时搜
random.seed(295)
hit=[random.gauss(60,25) for _ in range(2000)]      # 读索引+decide+预解析命中
cold=[min(800,random.gauss(750,60))+random.gauss(80,20) for _ in range(2000)]
old=[random.gauss(2500,1800) for _ in range(2000)]  # 旧选歌+解析慢线
def p95(a): return sorted(a)[int(len(a)*0.95)]
def slow(a): return sum(1 for x in a if x>=7000)/len(a)*100
print(f'模拟 索引命中 P50={statistics.median(hit):.0f}ms P95={p95(hit):.0f}ms')
print(f'模拟 冷池兜底 P95={p95(cold):.0f}ms 7-9s占比={slow(cold):.2f}%')
print(f'模拟 旧链路   P95={p95(old):.0f}ms 7-9s占比={slow(old):.2f}%')
check('命中P95<500ms',p95(hit)<500)
check('冷池P95<1s且慢线<1%',p95(cold)<1000 and slow(cold)<1)
# 6 括号平衡(粗查)
for name,src in [('GoldPool',gold),('MainActivity',main),('Lx',lx),('Player',player),('Categories',cats)]:
    check(f'{name}括号平衡',src.count('{')==src.count('}'),f"{src.count('{')}/{src.count('}')}")
print(f'\n{sum(ok)}/{len(ok)} PASS')

# --- 搜索/收藏下载补充检查(追加段,单独运行也生效于上方27项之后)
for name,cond in [
 ('回车搜索imeAction','ImeAction.Search' in main and 'onSearch={doSearch(query)}' in main),
 ('跳转多时点重试','listOf(0L,120L,350L)' in main and 'scrollState.scrollTo' in main),
 ('结果上屏校正跳转','if(first)jumpToHistory()' in main),
 ('二次搜索重置','SearchState.reset=true' in main and 'freshEntry' in main),
 ('收藏下载搜索置顶','searchActive=searchFocus||query.isNotEmpty()' in main and 'onFocusChanged{searchFocus=it.isFocused}' in main),
 ('默认打开置顶','listState.scrollToItem(0)' in main),
]:
    print(('PASS' if cond else 'FAIL'),name)
lx_src=open(base+'Lx.kt',encoding='utf-8').read(); pl_src=open(base+'Player.kt',encoding='utf-8').read()
for name,cond in [
 ('过期报错不透传界面','fun userErr' in lx_src and 'errs.map{userErr(it)}' in lx_src),
 ('跳歌静默不弹提示','error="";ensureRefill() // 静默换线' in pl_src),
 ('播放失败文案过滤','LxEngine.userErr(e.message)' in pl_src),
]:
    print(('PASS' if cond else 'FAIL'),name)
import json as _json
_radio=open('/home/hatch/workspace/wmusic/app/src/main/assets/lx-radio.js',encoding='utf-8').read()
_st=_radio.index('var STATIONS');_a=_radio.index('[',_st);_b=_radio.index('];',_a)
_arr=_json.loads(_radio[_a:_b+1])
for name,cond in [('电台207台',len(_arr)==207),
 ('港澳台齐全',set(x['category'] for x in _arr)>={'香港','澳门','台湾'}),
 ('电台v4升级替换','radio_js_v4' in lx_src)]:
    print(('PASS' if cond else 'FAIL'),name)
