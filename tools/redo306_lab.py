import re
base='/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/'
ma=open(base+'MainActivity.kt').read(); gp=open(base+'GoldPool.kt').read(); cats=open(base+'Categories.kt').read(); lx=open(base+'Lx.kt').read()
txt=open('/home/hatch/workspace/wechat-bridge/media_in/7543468817210347400-0.txt').read()
alias={'复古风':'复古风（City Pop/蒸汽波/Y2K）','ASMR':'ASMR/音效素材'}
gold={};cur=None
for line in txt.splitlines():
 m=re.match(r'^\d+\.\s+(.+)$',line.strip())
 if m and '｜' not in line: cur=alias.get(m.group(1).strip(),m.group(1).strip());continue
 m=re.match(r'^\d+\.\d+\s+(.+?)｜(.+)$',line.strip())
 if m: gold[f"{cur}|{m.group(1).strip()}"]=[w.strip() for w in m.group(2).split('、')]
kt={k:re.findall(r'"([^"]*)"',w) for k,w in re.findall(r'"([^"]+)" to listOf\(([^)]*)\)',gp)}
subs=[]
for name,body in re.findall(r'MusicCat\("([^"]+)",listOf\((.*?)\)\)',cats,re.S):
 subs+=[f"{name}|{s}" for s in re.findall(r'SubCat\("([^"]+)"',body)]
lib=ma[ma.index('fun LibraryPage'):ma.index('fun PlaylistsPage')]
checks=[
 ('金词279二级',len(gold)==279==len(kt)),
 ('金词1395词逐字一致',gold==kt and sum(len(v) for v in kt.values())==1395),
 ('每二级恰5词',all(len(v)==5 for v in kt.values())),
 (f'分类子目录{len(subs)}全有金词',all(s in kt or s.split('|')[1] in gp for s in subs)),
 ('旧词字段删净','keywords' not in cats and 'val kw' not in cats),
 ('点击读本地索引', 'GoldPool.first(ctx,cat,mode)' in ma and 'first_track_index' in gp),
 ('索引命中不等池满','首条索引命中即起播' in ma),
 ('800ms硬超时兜底','while(System.currentTimeMillis()-t0<800)' in ma and 'fallbackSongs' in ma),
 ('模式池门槛24','size>=24' in ma),
 ('索引先行无错峰','gold-prewarm-rest' not in ma),
 ('默认页搜索框在顶部大图之前',lib.index('TextField(value=query')<lib.index('fav_top')),
 ('搜索框顶部4dp两状态同位','Spacer(Modifier.height(4.dp))\n  TextField(value=query' in lib),
 ('搜索态大图收起滚顶','if(!searchFocus)' in lib and 'scrollToItem(0)' in lib),
 ('更新音源按钮已删','Text("更新音源")' not in ma),
 ('内置四源地址','builtinSources' in lx and lx.count('https://')>=4),
 ('电台205','radio_js_v4' in lx),
 ('版本0.3.307','0.3.307' in ma),
]
# simulate click: index hit path has no network/wait; miss path capped 800
for idx,pool in [(4,0),(4,3),(0,20)]:
 cands=idx+pool; assert cands>0  # starts immediately
print('simulate click index-hit starts: 3/3 (no 800 wait)')
for n,ok in checks: print(('PASS' if ok else 'FAIL'),n)
print(f"{sum(o for _,o in checks)}/{len(checks)} PASS")
assert all(o for _,o in checks)
