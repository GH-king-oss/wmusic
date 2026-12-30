package com.wmusic.app
import android.content.Context
import android.util.Base64
import com.hippo.quickjs.android.JSContext
import com.hippo.quickjs.android.JSRuntime
import com.hippo.quickjs.android.JSString
import com.hippo.quickjs.android.QuickJS
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 音质五档(0.3.308):用户档128k/320k/flac/atmos/master;LX惯例type为128k/320k/flac/flac24bit,
 * 部分源另认hires/atmos/master。请求按别名链逐个真发给LX源,源不支持自动降级,绝不因高档播不了:
 * Master->master/flac24bit/hires/atmos/flac/320k/128k;Atmos->atmos/flac24bit/hires/flac/320k/128k;
 * flac->flac/320k/128k;320k->320k/128k。缓存键含用户档+实际type双记,不串档。 */
object AudioQuality{
 val tiers=listOf("128k","320k","flac","atmos","master")
 fun normalize(q:String?):String{
  val v=q?.lowercase()
  return if(v!=null&&v in tiers)v else "320k"}
 fun label(q:String):String{
  return when(normalize(q)){
   "atmos"->"Atmos"
   "master"->"Master"
   else->normalize(q)}}
 fun candidates(q:String):List<String>{
  return when(normalize(q)){
   "master"->listOf("master","flac24bit","hires","atmos","flac","320k","128k")
   "atmos"->listOf("atmos","flac24bit","hires","flac","320k","128k")
   "flac"->listOf("flac","320k","128k")
   "320k"->listOf("320k","128k")
   else->listOf("128k")}}}
data class LxSource(val name:String,val author:String,val version:String,val file:String,var enabled:Boolean=true,val url:String="",
 val id:String="",val builtin:Boolean=false){
 // 源身份(0.3.308):按地址/内容/内置标记唯一化,不按源内名字——同名可共存,
 // 改文件名没用是因为旧版按@name判同一源并删同名。id为空的旧存档按url/file兜底。
 val identity:String get()=id.ifBlank{url.ifBlank{"file:$file"}}
 fun toJson()=JSONObject().apply{put("name",name);put("author",author);put("version",version);put("file",file);put("enabled",enabled);put("url",url);put("id",id);put("builtin",builtin)}
}

/** 落雪 LX 自定义源兼容：QuickJS 沙箱，只暴露 lx API 与受控网络代理，无文件/系统访问。
 * 第1次源加速改造：单引擎串行 -> 引擎池竞速。每个启用源一个独立 QuickJS 上下文
 * （各自专用单线程保线程亲和），启用几个源几个都参加竞速，不写死数量上限；
 * 并发保护只靠延迟加入与 HTTP 队列排队，不排除任何启用源的参与资格。
 * 竞速档位（用户批准，实验室 5000 万次/策略）：健康前 2 源双发，
 * 其余源 700ms 后每 250ms 依次加入，加入延迟上限 1200ms；任一源明确失败
 * 立即全竞速（剩下全部同时加入）。参数留可调（下面四个 var）。
 * 真取消：切歌/换分类令牌递增时，旧解析的 HTTP 连接直接 disconnect 断开，
 * JS 侧结果序号作废，引擎线程毫秒级释放给新解析，不再是只弃等待的僵尸请求。 */
object LxEngine{
 // 竞速参数（可调）：双发源数 / 其余源首个加入延迟 / 依次加入间隔 / 加入延迟上限
 @Volatile var raceHead=2
 @Volatile var raceFirstDelayMs=600L // 0.3.293:头2源慢/过期不回时其余源更早顶上
 @Volatile var raceStepMs=200L
 @Volatile var raceMaxDelayMs=1000L
 fun raceDelayMs(index:Int):Long=
  if(index<raceHead)0L else minOf(raceMaxDelayMs,raceFirstDelayMs+(index-raceHead)*raceStepMs)

 @Volatile var status:String="未导入音源"
 private val dnsFail=java.util.concurrent.ConcurrentHashMap<String,Long>()
 private val httpSeq=java.util.concurrent.atomic.AtomicInteger(0)
 // 多源竞速时各脚本内部还会扇出请求：线程池放大+队列排队保护，不截断参与源数
 // 优先级任务:0=前台点播/切歌 1=测试/下载 2=预解析/脚本初始化。
 // 0.3.290回归根因之一:httpPool核心8+队列96,FIFO排队且取消只断已建连接,
 // 排队中的败者/预解析/初始化请求从不丢弃(cancelledHttp从未填充),各占线程最长20秒,
 // 前台新歌请求排在僵尸队列后面,9秒预算耗尽跳歌连环加载20-30秒。
 // 现:核心=最大16真并发+优先级队列(前台插队到所有后台之前)+取消竞速排队任务出队即丢弃。
 private class PriTask(val pri:Int,val seq:Long,val body:Runnable):Runnable{
  override fun run()=body.run()}
 private val taskSeq=java.util.concurrent.atomic.AtomicLong(0)
 private fun priQueue()=java.util.concurrent.PriorityBlockingQueue<Runnable>(64,
  compareBy<Runnable>{(it as? PriTask)?.pri?:1}.thenBy{(it as? PriTask)?.seq?:0L})
 private val httpPool=java.util.concurrent.ThreadPoolExecutor(16,16,30,java.util.concurrent.TimeUnit.SECONDS,
  priQueue(),{r->Thread(r,"lx-http").apply{isDaemon=true}})
 // HTTP 真取消注册表：raceId -> 在途连接；令牌 -> raceId 集合
 private val raceConns=java.util.concurrent.ConcurrentHashMap<Int,MutableSet<HttpURLConnection>>()
 private val tokenRaces=java.util.concurrent.ConcurrentHashMap<Int,MutableSet<Int>>()
 private val raceSeq=java.util.concurrent.atomic.AtomicInteger(0)
 private val cancelledRaces=java.util.Collections.newSetFromMap(
  java.util.concurrent.ConcurrentHashMap<Int,Boolean>())
 private val raceCancels=java.util.concurrent.ConcurrentHashMap<Int,java.util.concurrent.atomic.AtomicBoolean>()
 private val backgroundRaces=java.util.Collections.newSetFromMap(
  java.util.concurrent.ConcurrentHashMap<Int,Boolean>())
 private val prefetchRaces=java.util.Collections.newSetFromMap(
  java.util.concurrent.ConcurrentHashMap<Int,Boolean>())
 // 第2次:暂定首歌保护竞速——选歌未完就预解析,切到播放页playCurrent的新令牌
 // 不许把它当后台取消(否则重叠白做);用户改选别的分类/模式时显式取消。
 private val protectedRaces=java.util.Collections.newSetFromMap(
  java.util.concurrent.ConcurrentHashMap<Int,Boolean>())
 fun cancelProtectedRaces(){
  protectedRaces.toList().forEach{rid->raceCancels[rid]?.set(true);cancelRaceConns(rid)}}
 // 种子首曲预解析(0.3.308):开机后台跑,点击切歌不许取消它(取消了预解析白做、
 // 点击还要从零解析);只靠自身预算到点结束,优先级2前台永远插队。
 private val pinnedRaces=java.util.Collections.newSetFromMap(
  java.util.concurrent.ConcurrentHashMap<Int,Boolean>())
 private fun registerConn(raceId:Int,conn:HttpURLConnection){
  if(raceId!=0)raceConns.getOrPut(raceId){
   java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())}.add(conn)}
 private fun cancelRaceConns(raceId:Int){
  if(raceId!=0){cancelledRaces.add(raceId)
   if(cancelledRaces.size>1024)cancelledRaces.clear().also{cancelledRaces.add(raceId)}}
  raceConns.remove(raceId)?.forEach{runCatching{it.disconnect()}}}
 private fun cancelTokenConns(token:Int){
  tokenRaces.remove(token)?.forEach{rid->raceCancels[rid]?.set(true);cancelRaceConns(rid)}}
 /** 前台点播/切歌时取消全部后台竞速(预解析/下载/测试):引擎与HTTP队列立刻让给前台,
  * 不再靠全局令牌递增误杀(预解析曾自己递增令牌,反过来能杀正在解析的前台)。 */
 fun cancelBackgroundRaces(){
  // 只取消预解析竞速:新一轮预解析不叠加旧一轮,不误杀用户下载/音源测试
  prefetchRaces.toList().forEach{rid->raceCancels[rid]?.set(true);cancelRaceConns(rid)}}
 private fun cancelAllBackgroundRaces(){
  backgroundRaces.toList().forEach{rid->if(rid !in pinnedRaces){
   raceCancels[rid]?.set(true);cancelRaceConns(rid)}}}

 /** 一个源一个引擎：独立 QuickJS 上下文+专用线程（8MB 栈，混淆大脚本）。
  * 线程亲和：创建/执行/关闭只在本引擎线程。卡死毒化后整引擎替换，
  * 旧线程 daemon 泄漏一个，不堵其它源。 */
 private class Engine(val file:String){
  // 单线程保QuickJS线程亲和,但排队按优先级:前台竞速插队到预热/预解析之前,
  // 0.3.290是FIFO,前台任务排在预热ensure/预解析后面等它们跑完才开始。
  val executor=java.util.concurrent.ThreadPoolExecutor(1,1,0L,java.util.concurrent.TimeUnit.MILLISECONDS,
   priQueue(),{r->Thread(null,r,"lx-js-$file",8L*1024*1024).apply{isDaemon=true}})
  var runtime:JSRuntime?=null;var ctx:JSContext?=null;var loaded=false
  val httpResults=java.util.concurrent.ConcurrentLinkedQueue<Pair<Int,String>>()
  val cancelledHttp=java.util.Collections.newSetFromMap(
   java.util.concurrent.ConcurrentHashMap<Int,Boolean>())
  @Volatile var poisoned=false
  @Volatile var currentRaceId=0
  @Volatile var currentToken=0
  @Volatile var currentPri=2
  @Volatile var currentDeadlineAt=0L
  @Volatile var busySince=0L
 }
 private fun submitEngine(e:Engine,pri:Int,body:()->Unit){
  e.executor.execute(PriTask(pri,taskSeq.incrementAndGet(),Runnable{body()}))}
 private val engines=java.util.concurrent.ConcurrentHashMap<String,Engine>()
 private fun engineFor(file:String):Engine{
  val e=engines.getOrPut(file){Engine(file)}
  if(e.poisoned){engines.remove(file,e);return engines.getOrPut(file){Engine(file)}}
  return e}
 /** 前台竞速取引擎:引擎被低优先级任务卡住>2.5秒(JS死循环/同步重活,取消检查进不去)
  * 直接毒化替换新引擎,不让前台在旧引擎队列里无限等;正常忙碌不替换不重载脚本。 */
 private fun engineForRace(file:String,pri:Int):Engine{
  val e=engineFor(file)
  if(pri==0&&e.currentRaceId!=0&&e.currentPri>0&&e.busySince>0&&
   System.currentTimeMillis()-e.busySince>2500){
   e.poisoned=true;engines.remove(file,e);return engines.getOrPut(file){Engine(file)}}
  return e}
 private val poisonTimer=java.util.concurrent.Executors.newSingleThreadScheduledExecutor{r->
  Thread(r,"lx-poison").apply{isDaemon=true}}
 /** 竞速结束(胜者/超时/取消)后宽限2秒:败者引擎还没退出才毒化替换。
  * 0.3.290在9秒预算到点立刻毒化全部未回引擎,下一首全部重载脚本更慢,连环超时。 */
 private fun schedulePoisonCheck(raceId:Int,files:List<String>){
  runCatching{poisonTimer.schedule({
   files.forEach{f->val e=engines[f]
    if(e!=null&&e.currentRaceId==raceId)e.poisoned=true}
  },2,java.util.concurrent.TimeUnit.SECONDS)}}
 private fun closeEngine(file:String){
  val e=engines.remove(file)?:return
  runCatching{submitEngine(e,2){
   runCatching{e.ctx?.close()};e.ctx=null
   runCatching{e.runtime?.close()};e.runtime=null;e.loaded=false
   e.httpResults.clear()}}}
 // 秒播令牌:新切歌/换分类令牌递增,旧解析 HTTP 真断开+JS 结果作废,毫秒级停旧解析
 @Volatile private var resolveToken=0
 fun newResolveToken():Int{val old=resolveToken;resolveToken++
  cancelTokenConns(old);cancelAllBackgroundRaces();return resolveToken}
 fun currentToken():Int=resolveToken
 fun invalidatePrefetch(){newResolveToken()}
 private fun stale(token:Int)=token!=0&&token!=resolveToken
 @Volatile private var prewarmed=false
 /** 开App后台预加载全部启用源脚本+捕获平台声明:首歌不付脚本执行等待,
  * 排行榜新平台/子目录开页前就已识别。逐个错峰300ms,多源不抢启动。 */
 fun prewarm(c:Context){RadioStations.appCtxRef=c.applicationContext
  // 0.3.309:启动真执行内置源首装/缺失自愈,只补缺失(电台读包内台单、JS按地址补装),
  // 已有源绝不自动更新(更新仍只走手动updateSources),不影响听歌稳定性。
  PlatformRegistry.init(c)
  ensureBuiltinSources(c)
  if(!radioEnsured&&radioEnsuring.compareAndSet(false,true)){
   val app=c.applicationContext
   Thread{try{ensureRadioSource(app)
     radioEnsured=sources(app).any{it.identity=="builtin:radio"}}
    finally{radioEnsuring.set(false)}}.apply{isDaemon=true;name="lx-radio-ensure"}.start()}
  if(sources(c).isEmpty())status="尚未导入音源，请到音源页手动导入/更新"
  if(prewarmed)return;prewarmed=true
  Thread{runCatching{sources(c).filter{it.enabled}.forEach{src->
   val e=engineFor(src.file)
   runCatching{submitEngine(e,2){runCatching{ensure(c,e,src)}}}
   Thread.sleep(500)}}}.apply{isDaemon=true;name="lx-prewarm"}.start()}
 /** 内置电台 JS:首装/缺失自愈真装包内台单(0.3.309);已装最新不自动更新,
  * 停用状态保留。手动电台源不动。 */
 @Volatile private var radioEnsured=false
 private val radioEnsuring=java.util.concurrent.atomic.AtomicBoolean(false)
 private fun ensureRadioSource(c:Context){
  // 只认内置身份/旧内置名:手动添加的电台源(哪怕名字带电台)不被当内置覆盖或删除
  val old0=sources(c).firstOrNull{it.identity=="builtin:radio"||it.name=="万律归宗完整电台"}
  if(Store.getStr(c,"radio_js_v5").isNotEmpty()&&old0!=null)return // 已装最新台单:不自动更新
  runCatching{
   val old=old0
   // 首装(old==null且无标记)与缺失自愈(标记在但源没了/文件被清)都真装包内台单
   run{
    val script=c.assets.open("lx-radio.js").bufferedReader().use{it.readText()}
    val src=importScript(c,script,"内置",front=false,builtinId="builtin:radio")
    if(old!=null&&old.identity!=src.identity)delete(c,old) // 撤旧台单,只留205台一份
    if(old!=null&&!old.enabled) // 停用状态保留,不擅自启用
     saveSources(c,sources(c).map{if(it.file==src.file)it.copy(enabled=false) else it})}
   Store.putStrSync(c,"radio_js_v5","1")
   Store.putStrSync(c,"radio_js_v4","1")
   Store.putStrSync(c,"radio_js_v3","1")
   Store.putStrSync(c,"radio_js_v2","1")
   Store.putStrSync(c,"radio_js_v1","1")}}
 // 内置四源按地址添加(不塞脚本进APK):首次后台按地址下载导入并启用;
 // 成功/已存在即记标记,之后用户删掉/停用都尊重不塞回;下载失败不记标记下次重试。
 val builtinSources=listOf(
  "六源合一" to "https://hebijunge.github.io/musicfree-plugins/plugins/lx.plugin.js",
  "墨澜聚合音源" to "https://anhe-player.loc.cc/sources/7cbc09c499.js",
  "星尘音乐源" to "https://anhe-player.loc.cc/sources/6f254c802c.js",
  "fish_music" to "https://lx-ms.pages.dev/src/fish/latest.js")
 @Volatile private var builtinStarted=false
 private fun ensureBuiltinSources(c:Context,attempt:Int=0){
  if(attempt==0){if(builtinStarted)return;builtinStarted=true}
  Thread{var anyFail=false
   builtinSources.forEach{(name,url)->
   val flag="builtin_js_"+Net.md5(name).take(8)
   val exist0=sources(c).firstOrNull{it.identity=="builtin:$name"||it.url==url}
   if(exist0!=null){Store.putStrSync(c,flag,"1");return@forEach} // 已有只记标记,绝不自动更新
   // 自愈(0.3.308):标记在但源已缺失(旧版标记与源不一致/文件被清)清标记重下,
   // 不再永远跳过导致只有电台源;用户主动删源的标记同样会被清后重装——
   // 内置四源按定版常驻,停用状态仍尊重(源在只跳过,不改enabled)。
   if(Store.getStr(c,flag).isNotEmpty()&&exist0==null){
    Store.putStrSync(c,flag,"");Stage.log(c,"builtin marker stale, reinstall $name")}
   runCatching{
    val exist=sources(c).firstOrNull{it.identity=="builtin:$name"||it.url==url}
    if(exist==null)importOnline(c,url,front=false,builtinId="builtin:$name")
    // 同名手动源与内置共存,不再按名字挡回;核验内置身份真在列表才记标记
    require(sources(c).any{it.identity=="builtin:$name"||it.url==url}){"builtin source not installed $name"}
    Store.putStrSync(c,flag,"1")
   }.onFailure{anyFail=true;Stage.log(c,"builtin source fail $name ${it.message}")}}
   // 失败延迟重试:30秒/2分钟/5分钟,网络恢复后不用重启App也能装齐
   if(anyFail&&attempt<3)Thread{Thread.sleep(listOf(30_000L,120_000L,300_000L)[attempt])
    ensureBuiltinSources(c,attempt+1)}.apply{isDaemon=true;name="lx-builtin-retry"}.start()
   else builtinStarted=false // 装齐后放行下次prewarm复查,运行中被删也能自愈
  }.apply{isDaemon=true;name="lx-builtin"}.start()}
 /** 手动更新音源(一个按钮两类源):电台源从包内台单重装/升级(保留启用状态,
  * 手动电台源不动),JS歌源按地址重下按身份替换(保留启用状态与位置,同名手动源共存)。
  * 分别提示结果。 */
 fun updateSources(c:Context):String{
  val radioResult=runCatching{
   val old=sources(c).firstOrNull{it.identity=="builtin:radio"||it.name=="万律归宗完整电台"}
   val script=c.assets.open("lx-radio.js").bufferedReader().use{it.readText()}
   val src=importScript(c,script,"内置",front=false,builtinId="builtin:radio")
   if(old!=null&&old.identity!=src.identity)delete(c,old)
   if(old!=null&&!old.enabled)
    saveSources(c,sources(c).map{if(it.identity==src.identity)it.copy(enabled=false) else it})
   RadioStations.reload(c)
   "电台源已更新（${RadioStations.stations(c).size}台）"
  }.getOrElse{"电台源更新失败：${it.message}"}
  // 手动更新:补装缺失+按地址更新已有(启动自愈只补缺失,不走这里的更新)
  builtinSources.forEach{(name,url)->
   if(sources(c).none{it.identity=="builtin:$name"||it.url==url})
    runCatching{importOnline(c,url,front=false,builtinId="builtin:$name")}}
  val targets=sources(c).filter{it.url.isNotBlank()&&it.identity!="builtin:radio"}
  var ok=0;val fails=mutableListOf<String>()
  targets.forEach{src->runCatching{
    importOnline(c,src.url,front=false,
     builtinId=if(src.builtin)src.identity else null);ok++}
   .onFailure{fails+=src.name}}
  val jsResult=when{
   targets.isEmpty()->"JS歌源无可按地址更新的源"
   fails.isEmpty()->"JS歌源已更新 $ok 个"
   else->"JS歌源已更新 $ok 个，失败：${fails.joinToString("、")}"}
  return "$radioResult；$jsResult"}
 private fun pump(context:JSContext){var n=0;while(n++<10000&&runCatching{context.executePendingJob()}.getOrDefault(false)){}}
 private fun evalVoid(context:JSContext,script:String,file:String){context.evaluate(script,file);pump(context)}
 private fun evalString(context:JSContext,script:String):String{
  val r=runCatching{context.evaluate(script,"poll.js",String::class.java)}.getOrNull();pump(context);return r?:""}

 private fun parseSources(raw:String):MutableList<LxSource>{
  val out=mutableListOf<LxSource>();runCatching{val a=JSONArray(raw)
   for(i in 0 until a.length()){val o=a.getJSONObject(i)
    out+=LxSource(o.optString("name"),o.optString("author"),o.optString("version"),o.optString("file"),o.optBoolean("enabled",true),o.optString("url"),o.optString("id"),o.optBoolean("builtin",false))}}
  return out}
 fun sources(c:Context):MutableList<LxSource>{
  var out=parseSources(Store.getStr(c,"lx_sources","[]"))
  val dir=File(c.filesDir,"lx");var recovered=false
  if(out.isEmpty()){out=parseSources(runCatching{File(dir,"sources.json").readText()}.getOrDefault("[]"));recovered=out.isNotEmpty()}
  if(out.isEmpty()&&dir.isDirectory){
   dir.listFiles{ f->f.extension=="js"}?.sortedByDescending{it.lastModified()}?.forEach{f->
    val head=runCatching{f.inputStream().use{ins->val b=ByteArray(3000);var n=0
     while(n<3000){val r=ins.read(b,n,3000-n);if(r<0)break;n+=r};String(b,0,n,Charsets.UTF_8)}}.getOrDefault("")
    out+=LxSource(meta(head,"name").ifEmpty{"自定义音源"},meta(head,"author"),meta(head,"version"),f.name,true)}
   recovered=out.isNotEmpty()}
  val before=out.size
  out=out.filter{it.file.isNotEmpty()&&File(dir,it.file).exists()}.toMutableList()
  // 已导入的内置三源补地址(旧版无url字段),「更新音源」才能按地址重下
  var backfilled=false
  out=out.map{src->if(src.url.isBlank()){
   val u=builtinSources.firstOrNull{it.first==src.name}?.second
   if(u!=null){backfilled=true;src.copy(url=u)} else src} else src}.toMutableList()
  if(backfilled)saveSources(c,out)
  if(out.isNotEmpty()&&(recovered||out.size!=before))saveSources(c,out)
  return out}
 fun saveSources(c:Context,l:List<LxSource>){val a=JSONArray();l.forEach{a.put(it.toJson())}
  Store.putStrSync(c,"lx_sources",a.toString())
  runCatching{val dir=File(c.filesDir,"lx");dir.mkdirs();File(dir,"sources.json").writeText(a.toString())}
  // 停用的源关引擎释放内存;重新启用时竞速/预热按需重建,不写死池大小
  val enabledFiles=l.filter{it.enabled}.map{it.file}.toSet()
  engines.keys.filter{it !in enabledFiles}.forEach{closeEngine(it)}}

 private fun meta(script:String,key:String):String{
  val m=Regex("""@\s*$key\s+(.+)""").find(script.take(3000));return m?.groupValues?.get(1)?.trim()?:""}
 fun importScript(c:Context,script:String,origin:String,front:Boolean=true,url:String="",
  builtinId:String?=null,overwriteName:Boolean=false):LxSource{
  require(script.length in 100..2_000_000){"音源脚本大小异常"}
  require(script.contains("lx")||script.contains("EVENT_NAMES")||script.contains("send(")){"不是落雪音源脚本"}
  val name=meta(script,"name").ifEmpty{"自定义音源"}
  val dir=File(c.filesDir,"lx");dir.mkdirs()
  // 身份按内容/地址/内置标记:同名不同内容=不同源共存;同地址或同内容重导入=更新同一源;
  // overwriteName=true(用户在同名对话框选覆盖)才替换同名旧源。
  val identity=builtinId?:url.trim().ifBlank{"content:"+Net.md5(script)}
  val f=File(dir,Net.md5(identity+script)+".js")
  val tmp=File(dir,f.name+".tmp");tmp.writeText(script);if(!tmp.renameTo(f)){f.writeText(script);tmp.delete()}
  val l=sources(c)
  val sameId=l.firstOrNull{it.identity==identity}
  val sameName=l.filter{it.name==name&&it.identity!=identity}
  val replaced=when{
   sameId!=null->listOf(sameId)
   overwriteName->sameName
   else->emptyList()}
  val oldIdx=replaced.firstOrNull()?.let{l.indexOf(it)}?:-1
  val old=replaced.firstOrNull()
  val src=LxSource(name,meta(script,"author"),meta(script,"version"),f.name,
   old?.enabled?:true,url.trim().ifBlank{old?.url?:""},identity,builtinId!=null)
  replaced.filter{it.file!=f.name}.forEach{
   File(dir,it.file).delete();closeEngine(it.file);PlatformRegistry.forget(c,it.file)}
  l.removeAll{it in replaced}
  if(oldIdx>=0)l.add(minOf(oldIdx,l.size),src) else if(front)l.add(0,src) else l.add(src)
  saveSources(c,l)
  closeEngine(f.name) // 更新同一源:旧上下文作废,下次竞速加载新脚本
  // 导入即后台加载捕获平台声明:新平台/子目录不用等播一首才识别
  val e=engineFor(f.name)
  runCatching{submitEngine(e,2){runCatching{ensure(c,e,src)}}}
  status="已导入 $name（$origin）"+if(sameName.isNotEmpty()&&!overwriteName)"，同名源已另存共存" else ""
  return src}
 fun importOnline(c:Context,url:String,front:Boolean=true,builtinId:String?=null,
  overwriteName:Boolean=false):LxSource=
  importScript(c,Net.getLimited(url.trim(),2_000_000),"在线",front,url.trim(),builtinId,overwriteName)
 /** 同名检查:导入前查是否有同名不同身份的源,界面弹覆盖/另存选择。 */
 fun sameNameExists(c:Context,script:String,url:String=""):Boolean{
  val name=meta(script,"name").ifEmpty{"自定义音源"}
  val identity=url.trim().ifBlank{"content:"+Net.md5(script)}
  return sources(c).any{it.name==name&&it.identity!=identity}}
 /** 手动电台源优先:同台时先问手动(非内置)电台源要线路,内置台单作备选。 */
 fun resolveManualRadio(c:Context,song:Song):String?{
  PlatformRegistry.init(c)
  val manuals=sources(c).filter{it.enabled&&!it.builtin&&
   "dt" in PlatformRegistry.declaredBy(it.file)}
  for(src in manuals){
   val u=runCatching{extractUrl(call(c,"musicUrl",song,"128k",3000,
    onlyFile=src.file,background=true))}.getOrNull()
   if(u!=null&&u.startsWith("http"))return u}
  return null}
 fun delete(c:Context,s:LxSource){closeEngine(s.file);PlatformRegistry.forget(c,s.file)
  if(s.identity=="builtin:radio")radioEnsured=false
  if(s.builtin)builtinStarted=false
  File(File(c.filesDir,"lx"),s.file).delete();saveSources(c,sources(c).filter{it.file!=s.file})}

 private fun hostCall(engine:Engine,json:String):String{
  // JS -> native 同步代理：http / md5 / aes / random。http 带 raceId 注册连接,真取消可断开。
  return try{
   val o=JSONObject(json);when(o.optString("op")){
    "httpAsync"->{
     val id=httpSeq.incrementAndGet();val url=o.optString("url");val opt=o.optJSONObject("options")?:JSONObject()
     val raceId=engine.currentRaceId;val tok=engine.currentToken
     val pri=if(raceId==0)2 else engine.currentPri
     val deadlineAt=if(raceId==0)0L else engine.currentDeadlineAt
     val task=Runnable{
      // 出队先查取消/过期:败者/预解析/旧歌的排队请求直接丢弃,不占线程不发网络,
      // 这是0.3.290僵尸队列堵死前台的直接修复(cancelledHttp此前从未填充)。
      if(id in engine.cancelledHttp){engine.cancelledHttp.remove(id)}
      else if(raceId!=0&&(raceId in cancelledRaces||stale(tok)||
        (deadlineAt>0&&System.currentTimeMillis()>=deadlineAt))){}
      else{val r=try{hostCall(engine,JSONObject().put("op","http").put("url",url)
         .put("options",opt).put("raceId",raceId).put("deadlineAt",deadlineAt).toString())}
        catch(e:Throwable){JSONObject().put("error",e.message?:"net").toString()}
       if(id in engine.cancelledHttp)engine.cancelledHttp.remove(id)
       else if(raceId==0||raceId !in cancelledRaces)engine.httpResults.add(id to r)}}
     if(httpPool.queue.size>256)
      engine.httpResults.add(id to JSONObject().put("error","too many requests").toString())
     else try{httpPool.execute(PriTask(pri,taskSeq.incrementAndGet(),task))}
      catch(e:java.util.concurrent.RejectedExecutionException){
       engine.httpResults.add(id to JSONObject().put("error","too many requests").toString())}
     JSONObject().put("ok",true).put("id",id).toString()}
    "http"->{
     val url=o.optString("url");val opt=o.optJSONObject("options")?:JSONObject()
     val raceId=o.optInt("raceId",engine.currentRaceId)
     val method=opt.optString("method","get").lowercase()
     val headers=mutableMapOf<String,String>();val h=opt.optJSONObject("headers")
     if(h!=null){val it=h.keys();while(it.hasNext()){val k=it.next();headers[k]=h.optString(k)}}
     val body=when{opt.has("body")&&opt.opt("body") is JSONObject->opt.optJSONObject("body").toString()
       opt.has("form")&&opt.opt("form") is JSONObject->{val fo=opt.optJSONObject("form");val sb=StringBuilder();val it=fo.keys()
        while(it.hasNext()){val k=it.next();if(sb.isNotEmpty())sb.append('&');sb.append(Net.enc(k)).append('=').append(Net.enc(fo.optString(k)))};sb.toString()}
       else->opt.optString("body","")}
     // 单请求超时不许超过本竞速剩余预算:0.3.290败者请求按脚本20秒跑满,
     // 竞速9秒已结束线程还被死上游占着,下一首继续排队。初始化请求封顶8秒。
     val deadlineAt=o.optLong("deadlineAt",0L)
     val remainMs=if(deadlineAt>0)deadlineAt-System.currentTimeMillis() else Long.MAX_VALUE
     if(raceId!=0&&remainMs<300)throw java.net.SocketTimeoutException("race deadline")
     val timeout=minOf(opt.optInt("timeout",20000).coerceIn(2000,20000).toLong(),
      if(raceId==0)8000L else maxOf(800L,remainMs)).toInt()
     val host=runCatching{java.net.URL(url).host}.getOrDefault("")
     val failAt=dnsFail[host]?:0L
     if(failAt>0&&System.currentTimeMillis()-failAt<600_000)
      throw java.net.UnknownHostException("Unable to resolve host \"$host\": No address associated with hostname")
     val resp=try{Net.requestCancellable(url,method,body,headers,timeout,deadlineAt){conn->registerConn(raceId,conn)}}
      catch(e:java.net.UnknownHostException){if(host.isNotEmpty())dnsFail[host]=System.currentTimeMillis();throw e}
     val parsed=runCatching{JSONObject(resp.text)}.getOrNull()
       ?:runCatching{JSONArray(resp.text)}.getOrNull()
     val hm=JSONObject();resp.headers.forEach{(k,v)->hm.put(k,v)}
     JSONObject().put("statusCode",resp.code).put("headers",hm).put("body",parsed?:resp.text).put("raw",resp.text).put("url",resp.url).toString()}
    "md5"->JSONObject().put("v",Net.md5(o.optString("s"))).toString()
    "aes"->{
     val data=Base64.decode(o.optString("data"),Base64.DEFAULT)
     val key=Base64.decode(o.optString("key"),Base64.DEFAULT)
     val iv=Base64.decode(o.optString("iv"),Base64.DEFAULT)
     val mode=o.optString("mode","aes-128-cbc")
     val alg=if(mode.contains("ecb"))"AES/ECB/PKCS5Padding" else "AES/CBC/PKCS5Padding"
     val cipher=Cipher.getInstance(alg)
     if(mode.contains("ecb"))cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"))
     else cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),IvParameterSpec(iv.copyOf(16)))
     JSONObject().put("v",Base64.encodeToString(cipher.doFinal(data),Base64.NO_WRAP)).toString()}
    "random"->{val b=ByteArray(o.optInt("n",16).coerceIn(0,1024));java.security.SecureRandom().nextBytes(b)
     JSONObject().put("v",Base64.encodeToString(b,Base64.NO_WRAP)).toString()}
    "rsa"->{
     val data=Base64.decode(o.optString("data"),Base64.DEFAULT)
     var keyText=o.optString("key").replace("-----BEGIN PUBLIC KEY-----","").replace("-----END PUBLIC KEY-----","")
       .replace("-----BEGIN RSA PUBLIC KEY-----","").replace("-----END RSA PUBLIC KEY-----","").replace("\n","").trim()
     val keyBytes=runCatching{Base64.decode(keyText,Base64.DEFAULT)}.getOrElse{Base64.decode(o.optString("key"),Base64.DEFAULT)}
     val pub=try{java.security.KeyFactory.getInstance("RSA").generatePublic(java.security.spec.X509EncodedKeySpec(keyBytes))}
       catch(e:Exception){
        fun readLen(b:ByteArray,off:IntArray):Int{var l=b[off[0]++].toInt() and 0xff;if(l and 0x80!=0){val n=l and 0x7f;l=0;repeat(n){l=(l shl 8) or (b[off[0]++].toInt() and 0xff)}};return l}
        fun readInt(b:ByteArray,off:IntArray):java.math.BigInteger{off[0]++;val l=readLen(b,off);val v=java.math.BigInteger(1,b.copyOfRange(off[0],off[0]+l));off[0]+=l;return v}
        val off=intArrayOf(0);off[0]++;readLen(keyBytes,off);val mod=readInt(keyBytes,off);val exp=readInt(keyBytes,off)
        java.security.KeyFactory.getInstance("RSA").generatePublic(java.security.spec.RSAPublicKeySpec(mod,exp))}
     val cipher=Cipher.getInstance("RSA/ECB/PKCS1Padding");cipher.init(Cipher.ENCRYPT_MODE,pub)
     JSONObject().put("v",Base64.encodeToString(cipher.doFinal(data),Base64.NO_WRAP)).toString()}
    "zlib"->{
     val data=Base64.decode(o.optString("data"),Base64.DEFAULT)
     val out=if(o.optString("mode")=="deflate"){
       val d=java.util.zip.Deflater();d.setInput(data);d.finish()
       val bos=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
       while(!d.finished()){val n=d.deflate(buf);if(n==0)break;bos.write(buf,0,n)};d.end();bos.toByteArray()}
      else{val inf=java.util.zip.Inflater();inf.setInput(data);val bos=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
       while(!inf.finished()){val n=inf.inflate(buf);if(n==0)break
        require(bos.size()+n<=5_000_000){"zlib output too large"};bos.write(buf,0,n)};inf.end();bos.toByteArray()}
     JSONObject().put("v",Base64.encodeToString(out,Base64.NO_WRAP)).toString()}
    else->JSONObject().put("error","unknown op").toString()}
  }catch(e:Exception){JSONObject().put("error",e.message?:"error").toString()}
 }

 private val prelude="""
// 部分聚合音源（如豆包定制）直接调用 console.log/info 等；QuickJS 无 console，
// 0.3.6 去掉 ConsolePlugin 后脚本初始化即 ReferenceError。提供空实现，日志直接丢弃。
globalThis.console={log:function(){},info:function(){},warn:function(){},error:function(){},
 debug:function(){},trace:function(){},dir:function(){},table:function(){},count:function(){},
 countReset:function(){},time:function(){},timeEnd:function(){},timeLog:function(){},
 group:function(){},groupCollapsed:function(){},groupEnd:function(){},clear:function(){},
 assert:function(){},profile:function(){},profileEnd:function(){}};
globalThis.__lxHandler=null;globalThis.__lxCallSeq=0;globalThis.__lxResult='';globalThis.__lxError='';globalThis.__lxInfo='';
globalThis.__lxCbs={};globalThis.__lxSeq=0;globalThis.__lxTimers={};globalThis.__lxTimerSeq=0;
globalThis.setTimeout=function(fn,ms){var id=++globalThis.__lxTimerSeq;var args=[].slice.call(arguments,2);
 globalThis.__lxTimers[id]={at:Date.now()+(ms||0),fn:fn,args:args};return id};
globalThis.clearTimeout=function(id){delete globalThis.__lxTimers[id]};
globalThis.setInterval=function(fn,ms){var id=++globalThis.__lxTimerSeq;var args=[].slice.call(arguments,2);
 globalThis.__lxTimers[id]={at:Date.now()+(ms||0),fn:fn,args:args,iv:ms||1000};return id};
globalThis.clearInterval=globalThis.clearTimeout;
globalThis.__lxTick=function(){var now=Date.now();for(var id in globalThis.__lxTimers){var t=globalThis.__lxTimers[id];
 if(t&&t.at<=now){if(t.iv)t.at=now+t.iv;else delete globalThis.__lxTimers[id];
  try{typeof t.fn==='function'?t.fn.apply(null,t.args):eval(t.fn)}catch(e){}}}};
globalThis.__lxDeliver=function(id,json){var cb=globalThis.__lxCbs[id];delete globalThis.__lxCbs[id];if(!cb)return;
 var r;try{r=JSON.parse(json)}catch(e){cb(e,null,null);return}
 if(r.error)cb(new Error(r.error),null,null);else cb(null,{statusCode:r.statusCode,headers:r.headers||{},body:r.body,url:r.url},r.body)};
function __host(o){return JSON.parse(__hostCall(JSON.stringify(o)))}
function __b64ToBytes(s){var bin=atob(s);var a=new Uint8Array(bin.length);for(var i=0;i<bin.length;i++)a[i]=bin.charCodeAt(i);return a}
function __bytesToB64(a){var s='';for(var i=0;i<a.length;i++)s+=String.fromCharCode(a[i]);return btoa(s)}
globalThis.Buffer={
 from:function(v,enc){ if(typeof v==='string'){ if(enc==='base64')return __b64ToBytes(v);
   if(enc==='hex'){var a=new Uint8Array(v.length/2);for(var i=0;i<a.length;i++)a[i]=parseInt(v.substr(i*2,2),16);return a}
   return new TextEncoder().encode(v)} return new Uint8Array(v)},
 concat:function(list){var n=0;list.forEach(function(x){n+=x.length});var a=new Uint8Array(n);var o=0;
   list.forEach(function(x){a.set(x,o);o+=x.length});return a}};
Uint8Array.prototype.toString=function(enc){ if(enc==='base64')return __bytesToB64(this);
 if(enc==='hex'){var s='';for(var i=0;i<this.length;i++)s+=('0'+this[i].toString(16)).slice(-2);return s}
 return new TextDecoder().decode(this)};
if(typeof atob==='undefined'){globalThis.atob=function(s){var chars='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';var out='';s=s.replace(/=+${'$'}/,'');
 for(var i=0;i<s.length;i+=4){var n=0;for(var j=0;j<4;j++){n=(n<<6)|(j<s.length-i?chars.indexOf(s[i+j]):0)}
 out+=String.fromCharCode((n>>16)&255);if(i+2<s.length)out+=String.fromCharCode((n>>8)&255);if(i+3<s.length)out+=String.fromCharCode(n&255)}return out};
 globalThis.btoa=function(s){var chars='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';var out='';
 for(var i=0;i<s.length;i+=3){var n=(s.charCodeAt(i)<<16)|((i+1<s.length?s.charCodeAt(i+1):0)<<8)|(i+2<s.length?s.charCodeAt(i+2):0);
 out+=chars[(n>>18)&63]+chars[(n>>12)&63]+(i+1<s.length?chars[(n>>6)&63]:'=')+(i+2<s.length?chars[n&63]:'=')}return out}}
if(typeof TextEncoder==='undefined'){globalThis.TextEncoder=function(){};TextEncoder.prototype.encode=function(s){var u=unescape(encodeURIComponent(s));var a=new Uint8Array(u.length);for(var i=0;i<u.length;i++)a[i]=u.charCodeAt(i);return a};
 globalThis.TextDecoder=function(){};TextDecoder.prototype.decode=function(a){var s='';for(var i=0;i<a.length;i++)s+=String.fromCharCode(a[i]);return decodeURIComponent(escape(s))}}
globalThis.lx={
 EVENT_NAMES:{request:'request',inited:'inited',updateAlert:'updateAlert'},
 version:'2.0.0',env:'mobile',
 on:function(name,fn){if(name==='request')globalThis.__lxHandler=fn},
 send:function(name,data){if(name==='inited')globalThis.__lxInfo=JSON.stringify(data||{})},
 request:function(url,options,callback){ if(typeof options==='function'){callback=options;options={}}
   var id=0;
   try{var r=__host({op:'httpAsync',url:url,options:options||{}});id=r.id;globalThis.__lxCbs[id]=callback}
   catch(e){setTimeout(function(){callback(e,null,null)},0)}
   return function(){delete globalThis.__lxCbs[id]} },
 utils:{
  crypto:{
   md5:function(s){return __host({op:'md5',s:String(s)}).v},
   aesEncrypt:function(buffer,key,iv){var d=(buffer instanceof Uint8Array)?buffer:Buffer.from(String(buffer));
     var k=(key instanceof Uint8Array)?key:Buffer.from(String(key));
     var v=(iv instanceof Uint8Array)?iv:Buffer.from(String(iv||''));
     var r=__host({op:'aes',data:__bytesToB64(d),key:__bytesToB64(k),iv:__bytesToB64(v),mode:k.length>16?'aes-256-cbc':'aes-128-cbc'});
     return __b64ToBytes(r.v)},
   rsaEncrypt:function(buffer,key){var d=(buffer instanceof Uint8Array)?buffer:Buffer.from(String(buffer));var k=(key instanceof Uint8Array)?__bytesToB64(key):String(key);var r=__host({op:'rsa',data:__bytesToB64(d),key:k});if(r.error)throw new Error(r.error);return __b64ToBytes(r.v)},
   randomBytes:function(n){return __b64ToBytes(__host({op:'random',n:n}).v)}
  },
  buffer:{from:function(v,e){return Buffer.from(v,e)},bufToString:function(b,e){return b.toString(e||'utf8')}},
  zlib:{inflate:function(b,cb){try{var r=__host({op:'zlib',mode:'inflate',data:__bytesToB64(b instanceof Uint8Array?b:Buffer.from(String(b)))});if(r.error)cb(new Error(r.error));else cb(null,__b64ToBytes(r.v))}catch(e){cb(e)}},deflate:function(b,cb){try{var r=__host({op:'zlib',mode:'deflate',data:__bytesToB64(b instanceof Uint8Array?b:Buffer.from(String(b)))});if(r.error)cb(new Error(r.error));else cb(null,__b64ToBytes(r.v))}catch(e){cb(e)}}}
 },
 currentScriptInfo:{name:'',description:'',version:'',author:'',homepage:'',rawScript:''}
};
globalThis.__lxCall=function(action,source,infoJson,quality){
 var seq=++globalThis.__lxCallSeq; // 旧解析Promise迟到回写会把旧歌链接塞给新歌,序号守卫只认最新一次
 globalThis.__lxResult='';globalThis.__lxError='';
 if(!globalThis.__lxHandler){globalThis.__lxError='no handler';return}
 var info=JSON.parse(infoJson);
 var p;
 try{p=globalThis.__lxHandler({action:action,source:source,info:{musicInfo:info,type:quality}})}catch(e){globalThis.__lxError=String(e&&e.message||e);return}
 if(p&&typeof p.then==='function'){p.then(function(r){if(seq!==globalThis.__lxCallSeq)return;
   if(r===undefined||r===null||r==='')globalThis.__lxError='音源无返回（可能不支持该平台或音质）';
   else globalThis.__lxResult=(typeof r==='string')?r:JSON.stringify(r)},
   function(e){if(seq!==globalThis.__lxCallSeq)return;globalThis.__lxError=String(e&&e.message||e)})}
 else if(p===undefined||p===null||p==='')globalThis.__lxError='音源无返回（可能不支持该平台或音质）';
 else globalThis.__lxResult=(typeof p==='string')?p:JSON.stringify(p);
};
"""

 /** 必须在引擎自己的线程调用。加载脚本、等 inited、捕获平台声明。 */
 private fun ensure(c:Context,engine:Engine,src:LxSource,
   shouldAbort:()->Boolean={false}):JSContext{
  engine.ctx?.let{if(engine.loaded)return it}
  Stage.log(c,"lx ensure ${src.name}")
  val rt=QuickJS.Builder().build().createJSRuntime();val context=rt.createJSContext()
  context.globalObject.setProperty("__hostCall",context.createJSFunction{_,args->
   val s=runCatching{args[0].cast(JSString::class.java).string}.getOrDefault("{}")
   context.createJSString(hostCall(engine,s))})
  try{evalVoid(context,prelude,"lx-prelude.js")
  val scriptFile=File(File(c.filesDir,"lx"),src.file)
  require(scriptFile.length() in 1..2_000_000){"音源脚本大小异常"}
  val script=scriptFile.readText()
  evalVoid(context,script,src.file)}
  catch(e:Throwable){runCatching{context.close()};runCatching{rt.close()}
   engine.ctx=null;engine.runtime=null;engine.loaded=false;throw e}
  engine.runtime=rt;engine.ctx=context;engine.loaded=true
  val until=System.currentTimeMillis()+1500
  while(System.currentTimeMillis()<until){
   if(shouldAbort())break // 已切歌/已取消:不等满1.5秒初始化,引擎立刻让给新解析
   deliver(engine,context)
   runCatching{evalVoid(context,"__lxTick()","tick.js")}
   val has=evalString(context,"globalThis.__lxHandler?'1':''")
   if(has.isNotEmpty()&&engine.httpResults.isEmpty())break
   Thread.sleep(50)}
  // 平台自动识别:JS声明什么平台就登记什么(含咪咕/汽水/电台等未知平台与榜单子目录)
  val info=evalString(context,"globalThis.__lxInfo||''")
  if(info.isNotEmpty())runCatching{PlatformRegistry.declare(c,src.file,info)}
  status="音源已加载：${src.name}"
  return context}
 private fun deliver(engine:Engine,context:JSContext){
  while(true){val h=engine.httpResults.poll()?:break
   if(h.first in engine.cancelledHttp){engine.cancelledHttp.remove(h.first);continue}
   val payload=if(h.second.length>2_500_000)JSONObject().put("error","response too large").toString() else h.second
   runCatching{evalVoid(context,"__lxDeliver(${h.first},${JSONObject.quote(payload)})","deliver.js")}}}
 private class Cancelled:Exception("已切歌,旧解析取消")
 private data class Outcome(val src:LxSource,val result:String?,val error:String?,val ms:Long)
 /** 单源解析,跑在该源引擎线程。取消检查25ms一轮;HTTP由协调方disconnect真断开。 */
 private fun callOnEngine(c:Context,engine:Engine,src:LxSource,action:String,song:Song,quality:String,
   deadlineAt:Long,token:Int,raceId:Int,cancelled:java.util.concurrent.atomic.AtomicBoolean,
   probeTimeoutMs:Int,pri:Int):String{
  engine.currentRaceId=raceId;engine.currentToken=token;engine.currentPri=pri
  engine.currentDeadlineAt=deadlineAt;engine.busySince=System.currentTimeMillis()
  try{
   if(cancelled.get()||stale(token))throw Cancelled()
   val context=ensure(c,engine,src){cancelled.get()||stale(token)}
   if(cancelled.get()||stale(token))throw Cancelled()
   engine.httpResults.clear()
   val info=JSONObject().apply{
    put("name",song.name);put("singer",song.singer);put("albumName",song.album);put("interval",song.duration)
    put("img",song.cover);put("source",song.source)
    when(song.source){
     "wy"->put("songmid",song.id.toLongOrNull()?:song.id)
     "tx"->{val r=runCatching{JSONObject(song.raw)}.getOrNull();put("songmid",r?.optString("songmid")?:song.id);put("strMediaMid",r?.optString("strMediaMid")?:"");put("albumMid",r?.optString("albumMid")?:"")}
     "kg"->put("hash",song.id)
     "mg"->{put("songmid",song.id);put("copyrightId",song.id)}
     else->put("songmid",song.id)}
    val types=JSONArray();val _types=JSONObject()
    (song.qualities.split(",").map{it.trim()}+AudioQuality.candidates(quality)).distinct().forEach{t->val e=JSONObject().put("type",t).put("size","")
     if(song.source=="kg")e.put("hash",song.id);types.put(e);_types.put(t,e)}
    put("types",types);put("_types",_types)}
   val call="__lxCall(${JSONObject.quote(action)},${JSONObject.quote(song.source)},${JSONObject.quote(info.toString())},${JSONObject.quote(quality)})"
   evalVoid(context,call,"call.js")
   while(System.currentTimeMillis()<deadlineAt){
    if(cancelled.get()||stale(token)){
     // JS侧结果作废:迟到Promise回写被序号守卫挡住,不串到下一首
     runCatching{evalVoid(context,"globalThis.__lxCallSeq++","cancel.js")}
     throw Cancelled()}
    deliver(engine,context)
    runCatching{evalVoid(context,"__lxTick()","tick.js")};pump(context)
    val r=evalString(context,"globalThis.__lxResult||''")
    if(r.isNotEmpty()){
     if(action=="musicUrl"){val u=extractUrl(r)
      val code=if(u.startsWith("http"))Net.probe(u,probeTimeoutMs) else -1
      if(code>0&&!(code in 200..399||code==403))
       throw IllegalStateException("链接失效($code)")} // 探活超时(-1)不杀链
     return r}
    val e=evalString(context,"globalThis.__lxError||''")
    if(e.isNotEmpty())throw IllegalStateException(e)
    Thread.sleep(25)}
   throw IllegalStateException("超时（接口无响应或已失效）")
  }finally{if(engine.currentRaceId==raceId){engine.currentRaceId=0;engine.currentToken=0
   engine.currentPri=2;engine.currentDeadlineAt=0L;engine.busySince=0L}}}
 /** 竞速协调:全部启用源按健康分排序参加(声明了该平台的在前,其余随后仍参加,
  * 不写死数量);健康前2双发,其余700ms后每250ms依次加入(延迟上限1200ms);
  * 任一源明确失败立即全竞速;先成功者胜,败者HTTP真断开且不记失败账。 */
 private fun call(c:Context,action:String,song:Song,quality:String,deadlineMs:Long=20000,
   onlyFile:String?=null,token:Int=0,background:Boolean=false,prefetchRace:Boolean=false,
   protect:Boolean=false,pinned:Boolean=false):String{
  val pri=if(background)2 else if(onlyFile!=null)1 else 0
  if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
  PlatformRegistry.init(c)
  val all=sources(c).filter{if(onlyFile!=null)it.file==onlyFile else it.enabled}
  if(all.isEmpty())throw IllegalStateException("请先在「我的-音源导入」导入落雪音源")
  val ordered=if(onlyFile!=null)all else all.sortedWith(compareBy(
   {src:LxSource->val d=PlatformRegistry.declaredBy(src.file)
    if(d.isEmpty()||song.source in d)0 else 1},
   {src:LxSource->if(src.builtin)1 else 0}, // 手动歌源竞速优先于内置源
   {src:LxSource->ResolveLedger.score(c,src.file,song.source)}))
  val raceId=raceSeq.incrementAndGet()
  if(token!=0)tokenRaces.getOrPut(token){
   java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())}.add(raceId)
  val cancelled=java.util.concurrent.atomic.AtomicBoolean(false)
  raceCancels[raceId]=cancelled
  if(pinned)pinnedRaces.add(raceId)
  else if(protect)protectedRaces.add(raceId)
  else{if(background)backgroundRaces.add(raceId)
   if(prefetchRace)prefetchRaces.add(raceId)}
  val outcomes=java.util.concurrent.LinkedBlockingQueue<Outcome>()
  val deadlineAt=System.currentTimeMillis()+deadlineMs
  val probeMs=if(deadlineMs<=9000)450 else 900
  var started=0;var finished=0;val errs=mutableListOf<String>()
  val t0=System.currentTimeMillis()
  fun startNext(){
   if(started>=ordered.size)return
   val src=ordered[started++]
   val engine=engineForRace(src.file,pri)
   try{submitEngine(engine,pri){
     // 记账耗时从引擎真正开始算,不含排队等待:0.3.290把队列堵的时间记到源头上,
     // 健康排序被堵出来的慢污染,快源沉底慢源打头。
     val srcT0=System.currentTimeMillis()
     val r=try{Outcome(src,callOnEngine(c,engine,src,action,song,quality,deadlineAt,token,raceId,cancelled,probeMs,pri),null,
        System.currentTimeMillis()-srcT0)}
      catch(e:Cancelled){Outcome(src,null,"__cancelled__",System.currentTimeMillis()-srcT0)}
      catch(e:Throwable){Outcome(src,null,e.message?:"音源异常",System.currentTimeMillis()-srcT0)}
     outcomes.put(r)}}
   catch(e:Throwable){outcomes.put(Outcome(src,null,"引擎不可用",0))}}
  try{
   while(true){
    if(stale(token)||cancelled.get()){cancelled.set(true);cancelRaceConns(raceId)
     throw IllegalStateException("已切歌,旧解析取消")}
    val now=System.currentTimeMillis()
    // 按档位延迟加入:前2双发,其余700ms起每250ms一个,上限1200ms;7-8个以上全参加
    while(started<ordered.size&&now-t0>=raceDelayMs(started))startNext()
    if(finished>=ordered.size)break
    if(now>=deadlineAt){
     // 不立刻毒化:正常等HTTP到预算的引擎取消后25ms就退出,毒化只会让下一首重载脚本。
     // 宽限2秒还没退出的才是真卡死,那时再毒化替换(见schedulePoisonCheck)。
     errs+="总预算超时";break}
    val waitMs=minOf(25L,maxOf(1L,deadlineAt-now))
    val o=outcomes.poll(waitMs,java.util.concurrent.TimeUnit.MILLISECONDS)?:continue
    finished++
    if(o.result!=null){
     cancelled.set(true);cancelRaceConns(raceId)
     ResolveLedger.record(c,o.src.file,song.source,o.ms,true)
     status="解析成功：${o.src.name}";return o.result}
    if(o.error=="__cancelled__")continue
    // 失败记账:声明了该平台(或未声明)的才记,电台源拒普通歌不污染成绩;
    // 过期/失效类重记账进冷却(排序垫底),慢/超时记真实耗时沉底,不再每首先堵死线
    val declared=PlatformRegistry.declaredBy(o.src.file)
    if(declared.isEmpty()||song.source in declared)
     ResolveLedger.record(c,o.src.file,song.source,o.ms,false,failKind(o.error,o.ms))
    errs+="${o.src.name}: ${o.error}"
    // 明确失败立即全竞速:还没加入的源全部同时顶上,不再轮流等
    while(started<ordered.size)startNext()
   }
  }finally{cancelled.set(true);cancelRaceConns(raceId)
   schedulePoisonCheck(raceId,ordered.map{it.file})
   raceCancels.remove(raceId);backgroundRaces.remove(raceId);prefetchRaces.remove(raceId)
   protectedRaces.remove(raceId);pinnedRaces.remove(raceId)
   if(token!=0)tokenRaces[token]?.remove(raceId)}
  throw IllegalStateException(if(errs.isEmpty())"音源解析失败"
   else errs.map{userErr(it)}.distinct().joinToString("；"))}
 private fun extractUrl(r:String):String{
  if(r.startsWith("http"))return r
  val o=runCatching{JSONObject(r)}.getOrNull()
  return o?.optString("url")?:""}
 /** 失败分类(全平台/全源通用,不只酷我):2=过期/账号失效/无权限(立马换线+冷却),
  * 1=慢/超时/链接失效(记真实耗时沉底),0=普通失败。链接失效(403)是CDN拒链,
  * 不算账号过期,只降级不冷却。 */
 private val expiredRe=Regex("过期|账号|未登录|登录失效|token|cookie|unauthorized|forbidden|"+
  "\\b401\\b|\\b403\\b|vip|会员|无权限|权限不足|expired|session|auth|"+
  "invalid[^a-z]*(token|cookie|account)",RegexOption.IGNORE_CASE)
 private fun failKind(msg:String?,ms:Long):Int{
  val m=msg?:""
  return when{
   m.contains("链接失效")->1
   expiredRe.containsMatchIn(m)->2
   m.contains("超时")||ms>=3000->1
   else->0}}
 /** 过期静默换线:账号过期/登录类原始报错只进日志记账,绝不透传到界面弹提示;
  * 用户侧只见通用文案,换线/跳歌自动出歌。 */
 fun userErr(msg:String?):String{
  val m=msg?:"解析失败"
  return if(expiredRe.containsMatchIn(m))"该线路不可用，已自动换线" else m}
 @Volatile private var testSongCache:Song?=null
 fun resolveUrl(c:Context,song:Song,quality:String="320k",prefetch:Boolean=false,fast:Boolean=false,token:Int=0,protect:Boolean=false,pinned:Boolean=false,budgetCapMs:Long=0L):String{
  val tier=AudioQuality.normalize(quality)
  UrlCache.get(song,tier)?.let{return it}
  val cands=AudioQuality.candidates(tier)
  // 低档缓存不冒充高档:不把低档地址写进高档键,也不跳过高档直接用低档;
  // 逐档试,轮到该档时resolveOne命中其真实档位缓存才用。
  if(cands.size==1)return resolveOne(c,song,tier,prefetch,fast,token,protect,pinned,budgetCapMs)
  // 降级链预算:总预算同单档,高档别名只给短帽(源不支持通常秒拒),给flac/320k留足兜底,不拖秒播
  val total=if(budgetCapMs>0)budgetCapMs else if(prefetch)7000L else if(fast)9000L else 20000L
  val t0=System.currentTimeMillis();var lastErr:Exception?=null
  // 固定比例分配(实验室最坏模拟:别名全超时也不能挤没flac/320k兜底);前档秒拒的剩余滚给后档
  val frac=when(tier){"master"->listOf(.16,.16,.12,.12,.20,.16,.08)
   "atmos"->listOf(.18,.16,.12,.24,.20,.10);"flac"->listOf(.50,.35,.15);else->listOf(.70,.30)}
  var triedHigher=false
  for((i,t) in cands.withIndex()){
   if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
   // 高档真试过失败后,才用低档真实缓存;预算耗尽也不丢已缓存的低档
   UrlCache.get(song,t)?.let{if(i==0||triedHigher)return it}
   val left=total-(System.currentTimeMillis()-t0);if(left<700)break
   val reserve=(frac.drop(i+1).sum()*total).toLong()
   val cap=if(i==cands.lastIndex)left else maxOf((frac[i]*total).toLong(),left-reserve)
   if(cap<700)continue
   triedHigher=true
   try{val u=resolveOne(c,song,t,prefetch,fast,token,protect,pinned,cap)
    UrlCache.put(song,t,u,song.source) // 只记实际档位t,降级结果不写高档键
    if(t!=tier)Stage.log(c,"quality degrade $tier->$t ${song.name}")
    return u}
   catch(e:Exception){if(stale(token)||(e.message?:"").contains("已切歌"))throw e;lastErr=e
    Stage.log(c,"quality try $t fail ${(e.message?:"").take(80)}")}}
  throw lastErr?:IllegalStateException("播放解析失败")}
 private fun resolveOne(c:Context,song:Song,quality:String,prefetch:Boolean,fast:Boolean,token:Int,protect:Boolean,pinned:Boolean,budgetCapMs:Long):String{
  // 统一地址缓存400条:播放/预解析/下载谁解析谁存,命中直接出声不竞速
  UrlCache.get(song,quality)?.let{return it}
  val t0=System.currentTimeMillis();val errs=mutableListOf<String>()
  val budget0=if(prefetch)7000L else if(fast)9000L else 20000L
  val budget=if(budgetCapMs>0)minOf(budget0,budgetCapMs) else budget0
  val bg=prefetch||token==0 // 预解析/下载/无令牌调用都是后台,前台点播可随时取消让路
  fun remain()=budget-(System.currentTimeMillis()-t0)
  // 单次平台尝试:记平台级真实解析延迟+成功率(不是累计等待,不是ping);
  // 成功返回链接,失败记账后返回null,过期/慢都立刻往下换线不干等。
  fun attempt(s:Song,capMs:Long):String?{
   if(capMs<600)return null
   UrlCache.get(s,quality)?.let{return it}
   val a0=System.currentTimeMillis()
   return try{val u=extractUrl(call(c,"musicUrl",s,quality,capMs,token=token,
     background=bg,prefetchRace=prefetch,protect=protect,pinned=pinned))
    val ms=System.currentTimeMillis()-a0
    if(u.startsWith("http")){ResolveLedger.record(c,"*plat",s.source,ms,true)
     UrlCache.put(s,quality,u,s.source);u}
    else{errs+="${s.source}/$quality 未返回链接"
     ResolveLedger.record(c,"*plat",s.source,ms,false,failKind("未返回链接",ms));null}
   }catch(e:Exception){if(stale(token))throw e
    val ms=System.currentTimeMillis()-a0;errs+=e.message?:"解析失败"
    ResolveLedger.record(c,"*plat",s.source,ms,false,failKind(e.message,ms));null}}
  // 0.3.293换线策略(旧版:首选平台独占整个9秒预算,烧完才跨平台且剩<2.5秒直接放弃,
  // 过期/高延迟线路一首堵满9秒还不出歌):
  // 首选平台只给一档短帽(按其真实解析延迟EWMA定帽,已知过期冷却中直接跳过先换平台),
  // 过期报错/超时到帽立即跨平台竞速(同名同歌手同音质不降档,按真实解析延迟排序,
  // 过期冷却中的平台垫底),跨平台无果且还有预算再回首选平台用剩余预算兜底
  // (只在该平台有的歌不被误杀)。总预算不变,只是不再让死线/慢线独占。
  val platLat=ResolveLedger.platformLat(c,song.source)
  val firstCap0=when{
   ResolveLedger.platformDead(c,song.source)->0L // 已知过期:不先堵它,立马换平台
   fast||prefetch->if(platLat>0)minOf(3200L,maxOf(2200L,(platLat*1.8).toLong())) else 3200L
   else->if(platLat>0)minOf(6000L,maxOf(3000L,(platLat*1.8).toLong())) else 6000L}
  val firstCap=if(firstCap0==0L)0L else minOf(firstCap0,budget)
  fun findAlts(capMs:Long):List<Song>{return runCatching{MusicApi.search(song.name+" "+song.singer,
     timeoutMs=capMs)}.getOrDefault(emptyList())
    .filter{it.source!=song.source&&it.name==song.name&&
     (it.singer==song.singer||it.singer.isEmpty()||song.singer.isEmpty())&&
     (song.duration<=0||it.duration<=0||kotlin.math.abs(it.duration-song.duration)<=15)}
    .distinctBy{it.source}
    .sortedBy{ResolveLedger.platformScore(c,it.source)}.take(3)}
  // 0.3.294:首选平台预计慢(真实延迟EWMA>1.5秒)时,跨平台搜索与首试并行跑,
  // 首试烧帽失败后候选已备好,不再串行多等1.8秒搜索;快平台不预搜,不抢带宽。
  val altExec=if((fast||prefetch)&&firstCap>0&&platLat>1500)
   java.util.concurrent.Executors.newSingleThreadExecutor{r->
    Thread(r,"alt-search").apply{isDaemon=true}} else null
  val altFuture=altExec?.submit(java.util.concurrent.Callable<List<Song>>{findAlts(1800L)})
  try{
  if(firstCap>0)attempt(song,minOf(firstCap,remain()))?.let{
   UrlCache.put(song,quality,it,song.source);return it}
  if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
  // 跨平台:搜索帽1.8秒(旧版3秒且排在9秒烧完之后),候选按真实解析延迟排序取前3
  if(remain()>=1800){
   val alts=if(altFuture!=null)runCatching{altFuture.get(
     maxOf(0L,minOf(1800L,remain()-1500)),
     java.util.concurrent.TimeUnit.MILLISECONDS)}.getOrDefault(emptyList())
    else findAlts(minOf(1800L,maxOf(800L,remain()-1500)))
   for(alt in alts){
    val left=remain();if(left<1000)break
    // 每家帽2.8秒:一家慢/过期不拖死后面两家,过期报错本身会更快返回立即下一家
    attempt(alt,minOf(2800L,left))?.let{
     UrlCache.put(song,quality,it,alt.source)
     status="跨平台解析成功：${alt.source}";return it}
    if(stale(token))throw IllegalStateException("已切歌,旧解析取消")}}
  // 最后兜底:跨平台无果(或首选平台刚才是已知过期被跳过)且预算还有,
  // 回首选平台用剩余预算再竞速一次——死源已冷却垫底,活源排头先跑。
  if(remain()>=1500)attempt(song,remain())?.let{
   UrlCache.put(song,quality,it,song.source);return it}
  Stage.log(c,"resolve fail detail "+errs.distinct().joinToString("；").take(400))
  throw IllegalStateException("播放解析失败："+errs.map{userErr(it)}.distinct().joinToString("；"))
  }finally{altFuture?.cancel(true);altExec?.shutdownNow()}}
 /** 备用地址预备(第2次):起播后后台用健康序靠前的单源再解析一份不同地址存备用槽,
  * 播放中失效先切备用续播不等重解析。只试前2个声明该平台的源,失败不影响播放。 */
 fun resolveBackup(c:Context,song:Song,quality:String):String?{
  val cur=UrlCache.get(song,quality)
  val ordered=sources(c).filter{it.enabled}.sortedWith(compareBy(
   {src:LxSource->val d=PlatformRegistry.declaredBy(src.file)
    if(d.isEmpty()||song.source in d)0 else 1},
   {src:LxSource->if(src.builtin)1 else 0}, // 手动歌源优先
   {src:LxSource->ResolveLedger.score(c,src.file,song.source)}))
  val tier=AudioQuality.normalize(quality)
  for(src in ordered.take(2))for(t in AudioQuality.candidates(tier).take(4)){
   val u=runCatching{extractUrl(call(c,"musicUrl",song,t,3500,
    onlyFile=src.file,background=true,prefetchRace=true))}.getOrNull()
   if(u!=null&&u.startsWith("http")&&u!=cur){
    UrlCache.putBackup(song,t,u,src.file);return u}} // 备用槽也只记实际档位
  return null}
 /** 音源测试:指定单源解析,测速/可用/超时(20秒对齐LX)。电台源用台名测直播流。 */
 fun testSource(c:Context,src:LxSource):String{
  val t0=System.currentTimeMillis()
  val declared=PlatformRegistry.declaredBy(src.file)
  val song=if(declared==setOf("dt")){
    val st=RadioStations.stations(c).firstOrNull()
     ?:return "测试失败:电台台单为空"
    Song(st.second,st.second,"直播电台",st.first,"dt",0,"","128k",st.first)}
   else testSongCache?:runCatching{MusicApi.search("周杰伦 晴天",timeoutMs=4000,minResults=1).firstOrNull()}.getOrNull()
    ?.also{testSongCache=it}
    ?:return "测试失败:测试歌曲搜索无结果(网络?)"
  return try{
   val u=extractUrl(call(c,"musicUrl",song,"128k",20000,src.file,background=true))
   val ms=System.currentTimeMillis()-t0
   if(!u.startsWith("http"))"不可用:未返回链接(${ms}ms)"
   else{val code=Net.probe(u,900)
    if(code in 200..399||code==403)"可用 ✓ 解析${ms}ms 链接探活$code"
    else "链接失效($code) 解析${ms}ms"}}
  catch(e:Exception){val ms=System.currentTimeMillis()-t0
   val m=e.message?:"失败"
   if(ms>=19000||m.contains("超时"))"超时 ✕ ${ms}ms(20秒预算) $m" else "不可用 ✕ ${ms}ms $m"}}
 fun lyric(c:Context,song:Song):String{
  val r=runCatching{call(c,"lyric",song,"128k",background=true)}.getOrDefault("")
  if(r.contains("["))return r
  val o=runCatching{JSONObject(r)}.getOrNull();return o?.optString("lyric")?:""}
}
