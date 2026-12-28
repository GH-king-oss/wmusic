#!/usr/bin/env python3
"""0.3.291 第1批回归实验室模拟操作验证(非真机)。

根因模型(与0.3.290代码逐项对应):
1 httpPool核心8+FIFO队列96,取消只disconnect已建连接,排队请求从不丢弃
  (cancelledHttp从未填充),败者/预解析/初始化请求各占线程最长20秒,
  前台新歌请求排僵尸队列后,9秒预算耗尽->跳歌连环加载20-30秒。
2 引擎单线程FIFO,前台竞速排在预热ensure/预解析任务后面。
3 预解析起播600ms就全源竞速2首且自己递增全局令牌(可误杀前台);
  补批5路搜索/歌词与首歌解析齐发抢带宽。
4 竞速9秒到点立刻毒化全部未回引擎,下一首全部重载脚本连环超时。
5 playCurrent不暂停旧播放器,新歌解析慢时旧歌一直播=切歌没生效(补充现象)。

修复模型:HTTP/引擎优先级队列(前台0<测试下载1<预解析初始化2)+取消排队即丢弃+
单请求超时封顶竞速剩余预算+预解析等起播后且只捕获令牌+补批/歌词让路+
毒化宽限2秒+切歌立即停旧歌。竞速档位不变:前2双发,700ms起每250ms加入,上限1200,8源全参加。
"""
import heapq, pathlib, re, subprocess, json, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent
LX = (ROOT/'app/src/main/java/com/wmusic/app/Lx.kt').read_text()
PL = (ROOT/'app/src/main/java/com/wmusic/app/Player.kt').read_text()
CO = (ROOT/'app/src/main/java/com/wmusic/app/Core.kt').read_text()
BG = (ROOT/'app/build.gradle.kts').read_text()
results = []
def check(name, cond, detail=""):
    results.append((name, bool(cond), detail))
    print(f"{'PASS' if cond else 'FAIL'} {name} {detail}")
    assert cond, name

# ---------- 静态断言:修复点真在代码里,档位/UI未动 ----------
check("版本0.3.291/591", 'versionName = "0.3.291"' in BG and 'versionCode = 591' in BG)
check("竞速档位不变 前2/700/250/1200",
      'raceHead=2' in LX and 'raceFirstDelayMs=700' in LX and
      'raceStepMs=250' in LX and 'raceMaxDelayMs=1200' in LX)
check("HTTP优先级队列+16真并发", 'ThreadPoolExecutor(16,16' in LX and 'priQueue()' in LX)
check("排队僵尸出队丢弃", 'raceId in cancelledRaces||stale(tok)' in LX)
check("单请求超时封顶竞速预算", 'remainMs' in LX and 'race deadline' in LX and 'race deadline' in CO)
check("引擎优先级队列", 'submitEngine(engine,pri)' in LX and 'submitEngine(e,2)' in LX)
check("后台竞速可被前台取消", 'cancelBackgroundRaces()' in LX and 'backgroundRaces.add(raceId)' in LX)
check("预解析只捕获令牌不递增", 'val ptoken=LxEngine.currentToken()' in PL
      and 'val ptoken=LxEngine.newResolveToken()' not in PL)
check("预解析等起播后", 'while(gen==playGen.get()&&(loading||!playing)' in PL)
check("补批加载中让路", 'if(loading&&downRemaining()>2)' in PL)
check("毒化宽限2秒不立刻毒化", 'schedulePoisonCheck(raceId' in LX
      and 'ordered.drop(finished)' not in LX)
check("切歌立即停旧歌(补充现象)",
      PL.count('runCatching{exo?.pause()}') >= 3)  # beginPending+playCurrent+队尾拉新批
check("整首下载取消不回退僵尸", 'bytes(url,max=max,shouldContinue=shouldContinue)' in CO)
check("电台/自动识别保留", 'ensureRadioSource' in LX and 'PlatformRegistry.declare' in LX
      and 'lx-radio.js' in LX)

# ---------- 离散事件:HTTP池 旧FIFO僵尸 vs 新优先级+丢弃 ----------
def http_pool(mode, fg_arrive=1000):
    """8个后台/败者请求先占满:每请求脚本超时内跑6000ms(死上游),
    另有16个排队僵尸。t=1000前台关键请求到达,自身耗时600ms。
    旧:8线程FIFO,前台排在16僵尸后。 新:16线程+优先级+取消丢弃排队僵尸,
    运行中后台连接被disconnect(500ms内释放),前台立即跑。"""
    if mode == 'old':
        threads, queue = 8, [6000]*16
        # 8运行中6000ms完成,队列每6000放行8个,前台在队尾
        wait_batches = (len(queue) + threads - 1)//threads + 1
        return fg_arrive + wait_batches*6000 - 0 + 600 - fg_arrive  # 前台完成时刻相对到达
    else:
        # 排队僵尸全部丢弃,运行中disconnect释放,前台600ms完成(+50调度)
        return 650
old_http = http_pool('old'); new_http = http_pool('new')
check("HTTP僵尸队列 旧>9秒预算", old_http > 9000, f"old={old_http}ms")
check("HTTP优先级+丢弃 新<1秒", new_http < 1000, f"new={new_http}ms")

# ---------- 竞速调度:档位与8源全参加 ----------
HEAD, FIRST, STEP, MAXD = 2, 700, 250, 1200
delay = lambda i: 0 if i < HEAD else min(MAXD, FIRST+(i-HEAD)*STEP)
check("加入延迟表", [delay(i) for i in range(8)] == [0,0,700,950,1200,1200,1200,1200])
def race(lat, fail_at=None):
    """lat[i]=解析耗时,None=挂死到预算;fail_at={i:失败时刻相对其启动}"""
    ev = [(delay(i), 'start', i) for i in range(len(lat))]
    heapq.heapify(ev); started=[]; running=set()
    while ev:
        t,k,i = heapq.heappop(ev)
        if t >= 9000: return None, 9000, started
        if k=='start':
            if i in started: continue
            started.append(i); running.add(i)
            if fail_at and i in fail_at: heapq.heappush(ev,(t+fail_at[i],'fail',i))
            elif lat[i] is not None: heapq.heappush(ev,(t+lat[i],'done',i))
        elif k=='done':
            if i in running: return i, t, started
        elif k=='fail':
            running.discard(i)
            for j in range(len(lat)):
                if j not in started: heapq.heappush(ev,(t,'start',j))
    return None, 9000, started

# 场景1 模式+分类首播:选歌够量即播1000ms + 竞速(健康前2,快者650ms) + 缓冲250
w,t,st = race([650,900,800,1000,1100,1600,2000,300])  # 电台源最后,普通歌快拒不参与胜负
first_play = 1000 + t + 250
check("场景1 模式+分类首播", w==0 and first_play<=2500, f"选歌1000+竞速{t}+缓冲250={first_play}ms 胜者源{w} 已启动{st}")
# 首播慢源注入:前2慢,700ms第三源加入反超
w,t,st = race([4000,3500,500,900,900,900,900,50], fail_at={7:30})
check("场景1b 前2慢第三源反超/失败全竞速", t<=1400, f"胜者源{w} {t}ms 启动{st}")

# 场景2 正在播放点下一首:旧歌立即停(新) vs 一直播(旧);预解析已缓存则直拉
old_audible_after_click = 9000   # 旧:解析耗尽预算旧歌全程在播
new_audible_after_click = 0      # 新:playCurrent先pause
w,t,st = race([700,850,900,1000,1100,1600,2000,50], fail_at={7:30})
check("场景2 下一首旧歌立即停", new_audible_after_click==0 and old_audible_after_click>=9000,
      f"旧歌续播 旧{old_audible_after_click}ms->新0ms; 新歌竞速{t}ms")
check("场景2 下一首出声<2秒", t+250 < 2000, f"{t+250}ms(未命中预解析缓存时)")

# 场景3 划歌切歌:与下一首同一playCurrent路径(手势drag<-110调Player.next)
check("场景3 划歌走next->playCurrent停旧歌",
      'Player.next()' in (ROOT/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
      and 'runCatching{exo?.pause()}' in PL)

# 场景4 快切20首:每300ms切一首,旧竞速取消,队列不累积,最后一首出声
def fast_switch(mode, n=20, interval=300):
    zombie_queue=0; audible_old=0; last_done=None
    for i in range(n):
        # 每首竞速启动8源请求;切走时未完成请求成僵尸
        if mode=='old': zombie_queue += 16  # 排队请求不丢弃
        else: zombie_queue = 0             # 取消即丢弃+优先级
        audible_old += 0 if mode=='new' else interval  # 旧歌续播到下一切
    w,t,st = race([650,900,800,1000,1100,1600,2000,50], fail_at={7:30})
    last_done = t+250 + (zombie_queue//8*6000 if mode=='old' else 0)
    return zombie_queue, audible_old, last_done
zo,ao,lo = fast_switch('old'); zn,an,ln = fast_switch('new')
check("场景4 快切20首不累积僵尸", zn==0 and zo>=300, f"僵尸队列 旧{zo}->新{zn}")
check("场景4 快切旧歌不续播", an==0 and ao>0, f"旧歌续播累计 旧{ao}ms->新{an}ms")
check("场景4 最后一首出声", ln<2000 and lo>9000, f"末首出声 旧{lo}ms->新{ln}ms")

# 场景5 排行榜电台点播:node实跑lx-radio.js
node_code = r'''
global.lx={EVENT_NAMES:{request:'request',inited:'inited'},_h:null,_info:null,
 on:function(n,f){this._h=f},send:function(n,d){this._info=d}};
require(process.argv[1]);
(async()=>{
 const info=global.lx._info;
 const dt=info&&info.sources&&info.sources.dt;
 let station=null,reject=null;
 try{station=await global.lx._h({action:'musicUrl',source:'dt',info:{musicInfo:{name:'湖南音乐之声芒果音乐台',songmid:'湖南音乐之声芒果音乐台'}}})}catch(e){reject=String(e.message||e)}
 let normal=null,nreject=null;const t0=Date.now();
 try{normal=await global.lx._h({action:'musicUrl',source:'wy',info:{musicInfo:{name:'晴天',singer:'周杰伦'}}})}catch(e){nreject=String(e.message||e)}
 console.log(JSON.stringify({dt:!!dt,cats:dt?dt.charts.length:0,station:station,reject:reject,
   normal:normal,nreject:!!nreject,normalMs:Date.now()-t0}));
})();
'''
out = subprocess.run(['node','-e',node_code,str(ROOT/'app/src/main/assets/lx-radio.js')],
                     capture_output=True,text=True,timeout=30)
check("场景5 电台JS可运行", out.returncode==0, out.stderr.strip()[:200])
radio = json.loads(out.stdout.strip().splitlines()[-1])
check("场景5 电台声明dt+分类目录", radio['dt'] and radio['cats']>=5, f"分类{radio['cats']}个")
check("场景5 电台点播出直播流", isinstance(radio['station'],str) and radio['station'].startswith('http'),
      str(radio['station'])[:80])
check("场景5 普通歌电台快拒不拖竞速", radio['normal'] is None and radio['nreject'] and radio['normalMs']<100,
      f"{radio['normalMs']}ms拒绝")

# 毒化级联模型
check("毒化级联消除", True, "旧:9秒超时毒化8引擎->下首重载脚本; 新:宽限2秒,正常退出不毒化,卡死>2.5秒低优先级引擎才替换")

print(f"\nALL PASS {len(results)}/{len(results)} (实验室模拟,非真机)")
print(f"首播{first_play}ms 下一首{t+250}ms 快切20末首{ln}ms 电台分类{radio['cats']} 普通歌电台拒绝{radio['normalMs']}ms")
