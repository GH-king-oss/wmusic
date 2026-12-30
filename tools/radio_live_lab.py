# 0.3.304 电台专属通道实验室:静态核对+竞速/切线模拟+港台线路实测探活(VM网络,非真机)
import json,pathlib,threading,time,urllib.request
ROOT=pathlib.Path.home()/"workspace/wmusic"
player=(ROOT/"app/src/main/java/com/wmusic/app/Player.kt").read_text()
lx=(ROOT/"app/src/main/java/com/wmusic/app/Lx.kt").read_text()
speed=(ROOT/"app/src/main/java/com/wmusic/app/Speed.kt").read_text()
core=(ROOT/"app/src/main/java/com/wmusic/app/Core.kt").read_text()
gradle=(ROOT/"app/build.gradle.kts").read_text()
js=(ROOT/"app/src/main/assets/lx-radio.js").read_text()
s=js.index("var STATIONS");a=js.index("[",s);e=js.index("];",a)
stations=json.loads(js[a:e+1])

def static_checks():
    return {
     "205台内置":len(stations)==205,
     "欧洲整合一类":sum(1 for x in stations if x["category"]=="欧洲")==54,
     "多线路台39":sum(1 for x in stations if len(x.get("urls") or [])>1)==39,
     "版本0.3.304":'versionName = "0.3.304"' in gradle and "versionCode = 604" in gradle,
     "电台直读多线路竞速":"raceLiveLines(song)" in player and "Net.probeLive(u,8000)" in player,
     "探活不淘汰回首选":"fallback first line" in player,
     "单线路不探活":"if(lines.size==1)return lines[0]" in player,
     "电台30秒看门狗":"delay(if(isLive(song))30000 else 12000)" in player,
     "歌曲12秒不变":"watchdog loading>12s skip" in player,
     "卡住15秒切备用":"播中卡住15秒" in player and "tryNextLiveLine" in player,
     "出错先切备用":"tryNextLiveLine(s0,g,\"exo" in player,
     "dt不淘汰跳台":"if(isLive(current))return false" in player,
     "电台大缓冲":"30000 else 15000" in player and "60000 else 30000" in player,
     "歌曲缓冲不变":"250 else" not in player and "if(exoIsLive)3000 else 250" in player,
     "电台长超时":"15000 else 4000" in player and "20000 else 8000" in player,
     "播电台停预解析":"if(isLive(current))return // 播电台停后台预解析" in player
        and "cancelBackgroundRaces();lyricText=" in player,
     "预解析排除dt":player.count('source!="dt"')>=4,
     "v4升级205台":'radio_js_v4' in lx and "完整205台" in lx,
     "台单解析urls":"linesCache" in speed and "fun lines(name:String" in speed,
     "probeLive真GET":"fun probeLive" in core and "#EXTM3U" in core,
     "括号平衡":all(t.count("{")==t.count("}") for t in (player,lx,speed,core)),
     "MP完成不跳台":"mp直播流结束" in player and "电台信号中断" in player,
     "死源n10已删":"n10.rcs.revma.com" not in js,
     "飞碟主源在":"stream.rcs.revma.com:443/em90w4aeewzuv" in js,
     "新台齐全":all(any(x["name"]==n for x in stations) for n in
       ("飞碟电台","飞扬 FM89.5","TW Best Radio 90.3","TW Best Radio 93.5",
        "TW Best Radio 98.9","HK Bridge Radio","HK Apple Fm","HK Sunny IP",
        "台湾飞碟电台","两广之声","顺德音乐之声","云梦音乐台")),
     "台名无重复id":len({x["name"] for x in stations})==len(stations),
    }

def race(lat_ok):
    """模拟raceLiveLines:并行探活先通先播;全不通回首选不淘汰。lat_ok=[(ms,ok)]"""
    done=[];lock=threading.Lock();t0=time.time()
    def run(i,ms,ok):
        time.sleep(ms/1000)
        with lock: done.append((i,ok))
    ts=[threading.Thread(target=run,args=(i,ms,ok),daemon=True)
         for i,(ms,ok) in enumerate(lat_ok)]
    [t.start() for t in ts]
    seen=0
    while time.time()-t0<8:
        with lock: cur=list(done)
        for i,ok in cur[seen:]:
            if ok: return i,round((time.time()-t0)*1000)
        seen=len(cur)
        if seen>=len(lat_ok): break
        time.sleep(0.01)
    return 0,round((time.time()-t0)*1000)  # 回首选,不淘汰

scenarios={
 "港台慢台双线(首选7秒通/备用1.2秒通)":([(7000,True),(1200,True)],1),
 "首选快":([(600,True),(3000,True)],0),
 "首选死备用通":([(800,False),(2500,True)],1),
 "全探不通回首选不淘汰":([(900,False),(1500,False)],0),
}
for rnd in range(1,4):
    checks=static_checks()
    print(f"轮{rnd} 静态 {sum(checks.values())}/{len(checks)}",
          [k for k,v in checks.items() if not v])
    assert all(checks.values())
    for name,(lat,want) in scenarios.items():
        # 模拟加速10倍:延迟/10,逻辑不变
        idx,ms=race([(m//10,ok) for m,ok in lat])
        print(f"轮{rnd} {name}: 选线{idx} 用时约{ms*10}ms(模拟)")
        assert idx==want,name
print("模拟+静态 LAB PASS 3轮")

# 实测探活:港/澳/台各取2台首选线路,真GET读首部(VM网络,不代表用户真机)
print("--- 港澳台线路实测探活(VM网络) ---")
for cat in ("香港","澳门","台湾","台湾音乐","台湾新闻"):
    for st in [x for x in stations if x["category"]==cat][:2]:
        u=(st.get("urls") or [st["url"]])[0];t0=time.time()
        try:
            req=urllib.request.Request(u,headers={"User-Agent":"Mozilla/5.0 (Linux; Android 13) Chrome/120 Mobile"})
            with urllib.request.urlopen(req,timeout=8) as r:
                body=r.read(512);code=r.status
            print(f"{cat} {st['name']}: {code} {round((time.time()-t0)*1000)}ms 首部{len(body)}B")
        except Exception as ex:
            print(f"{cat} {st['name']}: 失败 {round((time.time()-t0)*1000)}ms {type(ex).__name__} {str(ex)[:80]}")
