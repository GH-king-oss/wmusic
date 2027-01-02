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

data class LxSource(val name:String,val author:String,val version:String,val file:String,var enabled:Boolean=true,val url:String=""){
 fun toJson()=JSONObject().apply{put("name",name);put("author",author);put("version",version);put("file",file);put("enabled",enabled);put("url",url)}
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
  backgroundRaces.toList().forEach{rid->raceCancels[rid]?.set(true);cancelRaceConns(rid)}}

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
  PlatformRegistry.init(c);ensureRadioSource(c);ensureBuiltinSources(c)
  if(prewarmed)return;prewarmed=true
  Thread{runCatching{sources(c).filter{it.enabled}.forEach{src->
   val e=engineFor(src.file)
   runCatching{submitEngine(e,2){runCatching{ensure(c,e,src)}}}
   Thread.sleep(500)}}}.apply{isDaemon=true;name="lx-prewarm"}.start()}
 /** 内置电台 JS（完整207台，音乐 JS 格式）：首次自动导入为一个启用源，
  * 之后用户删掉/停用都尊重，不重复塞回。升级只撤记录在案的旧内置文件
  * (radio_builtin_file),绝不删用户导入的电台JS(0.3.316 Skill阻断:
  * 旧版按名字含「电台」全删,用户台单/排序被升级清掉)。删除保护计数
  * 数全部台单(不分启用/停用):用户台单启用+内置停用时启用只剩1份,
  * 按启用数会误删用户那份并复活内置。无记录时只要有用户台单迹象
  * (全部台单>=2份,或启用中的导入台单与包内不同)就共存不动、不塞回
  * 内置——含内置已被删、只剩用户那份同名台单的情形,宁可不升级旧
  * 内置也不删用户台单;仅剩一份停用的旧内置时照常升级并保留停用。 */
 private fun ensureRadioSource(c:Context){
  if(Store.getStr(c,"radio_js_v6").isNotEmpty())return
  runCatching{
   val recorded=Store.getStr(c,"radio_builtin_file")
   val userRadio=RadioStations.radioScriptCount(c)>=2||
    RadioStations.hasImported(c)
   val recordedSrc=sources(c).firstOrNull{it.file==recorded}
   val oldBuiltin=recordedSrc
    ?:sources(c).firstOrNull{it.name=="万律归宗完整电台"}
   val wasInstalled=Store.getStr(c,"radio_js_v1").isNotEmpty()||
    Store.getStr(c,"radio_js_v2").isNotEmpty()||
    Store.getStr(c,"radio_js_v3").isNotEmpty()
   if(recordedSrc!=null||(!userRadio&&(oldBuiltin!=null||!wasInstalled))){
    val script=c.assets.open("lx-radio.js").bufferedReader().use{it.readText()}
    val src=importScript(c,script,"内置",front=false)
    Store.putStrSync(c,"radio_builtin_file",src.file)
    // 只撤旧内置:有记录删记录那份;无记录且无用户台单才清同名旧拷贝
    sources(c).filter{it.file!=src.file&&
     (it.file==recorded||(!userRadio&&recorded.isEmpty()&&
      it.name=="万律归宗完整电台"))}.forEach{delete(c,it)}
    if(oldBuiltin!=null&&!oldBuiltin.enabled) // 停用状态保留,不擅自启用
     saveSources(c,sources(c).map{if(it.file==src.file)it.copy(enabled=false) else it})}
   listOf("v6","v5","v4","v3","v2","v1").forEach{
    Store.putStrSync(c,"radio_js_$it","1")}}}
 // 内置源按地址添加(不塞脚本进APK):首次后台按地址下载JS到本地并启用,
 // 解析读本地JS,不每次访问服务器拿脚本;成功/该地址已存在即记标记,之后
 // 用户删掉/停用都尊重不塞回;下载失败不记标记下次重试。
 // 共存原则:同名同内容不同地址(CDN备用)各占一条互不覆盖,手动导入排前优先;
 // 新源音聚合/聚合源/落雪+多合一CDN备用(用户2026-12-31给的地址);
 // 六合一地址与聚合源完全相同,不重复加同一地址;墨澜/星尘原地址不变。
 val builtinSources=listOf(
  "六源合一" to "https://hebijunge.github.io/musicfree-plugins/plugins/lx.plugin.js",
  "墨澜聚合音源" to "https://anhe-player.loc.cc/sources/7cbc09c499.js",
  "星尘音乐源" to "https://anhe-player.loc.cc/sources/6f254c802c.js",
  "fish_music" to "https://lx-ms.pages.dev/src/fish/latest.js",
  "音聚合·cdn" to "https://cdn.jsdelivr.net/gh/pdone/lx-music-source@main/allinone/latest.js",
  "音聚合·fastly" to "https://fastly.jsdelivr.net/gh/pdone/lx-music-source@main/allinone/latest.js",
  "多合一·cdn" to "https://cdn.jsdelivr.net/gh/hebijunge/musicfree-plugins/plugins/lx.plugin.js",
  "多合一·fastly" to "https://fastly.jsdelivr.net/gh/hebijunge/musicfree-plugins/plugins/lx.plugin.js",
  "聚合源·cdn" to "https://cdn.jsdelivr.net/gh/liuyunss/LX-source@master/juhe.js",
  "聚合源·fastly" to "https://fastly.jsdelivr.net/gh/liuyunss/LX-source@master/juhe.js",
  "落雪·cdn" to "https://cdn.jsdelivr.net/gh/moxi5445/lx-music-cloud@main/lx-cloud.js",
  "落雪·fastly" to "https://fastly.jsdelivr.net/gh/moxi5445/lx-music-cloud@main/lx-cloud.js")
 @Volatile private var builtinStarted=false
 private fun ensureBuiltinSources(c:Context){
  if(builtinStarted)return;builtinStarted=true
  Thread{builtinSources.forEach{(name,url)->
   val flag="builtin_js_"+Net.md5(name).take(8)
   if(Store.getStr(c,flag+"_deleted").isNotEmpty())return@forEach
   // 按地址判重(不按名字):脚本内部名与标签可不同,同名手动源不挡新地址共存
   if(sources(c).any{it.url==url}){Store.putStrSync(c,flag,"1");return@forEach}
   if(Store.getStr(c,flag).isNotEmpty()&&
    sources(c).any{it.name==name&&it.url.isBlank()})return@forEach // 旧版已装无地址
   runCatching{
    importOnline(c,url,front=false) // 追加在后,不抢手动源优先位
    // 导入后核验该地址真在列表才记标记;没装上不记,下次启动重试
    require(sources(c).any{it.url==url}){"builtin source not installed $name"}
    Store.putStrSync(c,flag,"1")
   }.onFailure{Stage.log(c,"builtin source fail $name ${it.message}")}}
  }.apply{isDaemon=true;name="lx-builtin"}.start()}
 /** 手动更新音源:有地址的源按地址重新下载替换(保留启用状态与位置),无地址(本地/电台)跳过。 */
 fun updateSources(c:Context):String{
  // 手动更新(标题右图标触发,不自动):电台按包内台单更新,JS按各自地址更新;
  // 同名手动源不同地址不覆盖(手动优先,见importScript身份规则)
  var ok=0;val fails=mutableListOf<String>()
  // 用户导入的电台JS优先:手动更新不拿包内台单覆盖用户台单/排序;
  // 计数数全部台单(不分启用/停用),用户启用+内置停用/已删都保护
  if(RadioStations.radioScriptCount(c)>=2||
   RadioStations.hasImported(c))ok++ // 用户台单优先,手动更新不覆盖不删
  else runCatching{val script=c.assets.open("lx-radio.js").bufferedReader().use{it.readText()}
   val recorded=Store.getStr(c,"radio_builtin_file")
   val src=importScript(c,script,"内置",front=false)
   Store.putStrSync(c,"radio_builtin_file",src.file)
   sources(c).filter{it.file!=src.file&&
    (it.file==recorded||(recorded.isEmpty()&&it.name=="万律归宗完整电台"))}
    .forEach{delete(c,it)};ok++}
   .onFailure{fails+="电台"}
  val targets=sources(c).filter{it.url.isNotBlank()}
  targets.forEach{src->runCatching{importOnline(c,src.url,front=false);ok++}
   .onFailure{fails+=src.name}}
  if(ok==0&&fails.isEmpty())return "没有可按地址更新的音源"
  return if(fails.isEmpty())"音源已更新 $ok 个"
   else "已更新 $ok 个，失败：${fails.joinToString("、")}"}
 /** 音源页进入时自愈:扫描lx目录补回清单外脚本+内置缺失补装(用户删过的尊重)。IO线程调。 */
 fun heal(c:Context):MutableList<LxSource>{
  PlatformRegistry.init(c);ensureRadioSource(c)
  builtinStarted=false;ensureBuiltinSources(c)
  return sources(c)}
 private fun pump(context:JSContext){var n=0;while(n++<10000&&runCatching{context.executePendingJob()}.getOrDefault(false)){}}
 private fun evalVoid(context:JSContext,script:String,file:String){context.evaluate(script,file);pump(context)}
 private fun evalString(context:JSContext,script:String):String{
  val r=runCatching{context.evaluate(script,"poll.js",String::class.java)}.getOrNull();pump(context);return r?:""}

 private fun parseSources(raw:String):MutableList<LxSource>{
  val out=mutableListOf<LxSource>();runCatching{val a=JSONArray(raw)
   for(i in 0 until a.length()){val o=a.getJSONObject(i)
    out+=LxSource(o.optString("name"),o.optString("author"),o.optString("version"),o.optString("file"),o.optBoolean("enabled",true),o.optString("url"))}}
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
  // 自愈:目录里有脚本但清单丢了(旧版覆盖/清单损坏)逐个补回,不让音源页变空
  if(dir.isDirectory){
   val known=out.map{it.file}.toSet()
   dir.listFiles{f->f.extension=="js"&&f.name !in known}?.sortedByDescending{it.lastModified()}?.forEach{f->
    val head=runCatching{f.inputStream().use{ins->val b=ByteArray(3000);var n=0
     while(n<3000){val r=ins.read(b,n,3000-n);if(r<0)break;n+=r};String(b,0,n,Charsets.UTF_8)}}.getOrDefault("")
    if(head.isNotBlank())out+=LxSource(meta(head,"name").ifEmpty{"自定义音源"},
     meta(head,"author"),meta(head,"version"),f.name,true)}}
  // 已导入的内置源补地址(旧版无url字段),「更新音源」才能按地址重下;
  // 同名多条共存时不乱补同一地址(防两条串成同一身份互相覆盖)
  var backfilled=false
  out=out.map{src->if(src.url.isBlank()&&out.count{it.name==src.name}==1){
   val u=builtinSources.firstOrNull{it.first==src.name}?.second
   if(u!=null){backfilled=true;src.copy(url=u)} else src} else src}.toMutableList()
  if(backfilled)saveSources(c,out)
  if(out.isNotEmpty()&&(recovered||out.size!=before))saveSources(c,out)
  // 同步启用集给平台声明:搜索只认启用源声明的平台(停用源不算)
  PlatformRegistry.setEnabledFiles(out.filter{it.enabled}.map{it.file}.toSet())
  return out}
 fun saveSources(c:Context,l:List<LxSource>){val a=JSONArray();l.forEach{a.put(it.toJson())}
  Store.putStrSync(c,"lx_sources",a.toString())
  runCatching{val dir=File(c.filesDir,"lx");dir.mkdirs();File(dir,"sources.json").writeText(a.toString())}
  // 停用的源关引擎释放内存;重新启用时竞速/预热按需重建,不写死池大小
  val enabledFiles=l.filter{it.enabled}.map{it.file}.toSet()
  PlatformRegistry.setEnabledFiles(enabledFiles)
  RadioStations.invalidate() // 开关停用/启用电台JS立即生效,不读旧台单缓存
  engines.keys.filter{it !in enabledFiles}.forEach{closeEngine(it)}}

 private fun meta(script:String,key:String):String{
  val m=Regex("""@\s*$key\s+(.+)""").find(script.take(3000));return m?.groupValues?.get(1)?.trim()?:""}
 /** 导入前预检:脚本名+已有同名源(界面据此弹覆盖/共存/取消,不再静默共存)。 */
 fun peekImport(c:Context,script:String):Pair<String,List<LxSource>>{
  val name=meta(script,"name")
  // 无名源不误报同名:旧版统一叫「自定义音源」,任意两份无名脚本都弹覆盖弹窗
  if(name.isBlank())return "" to emptyList()
  return name to sources(c).filter{it.name==name}}
 fun fetchScript(url:String):String=Net.getLimited(url.trim(),2_000_000)
 fun importScript(c:Context,script:String,origin:String,front:Boolean=true,url:String="",
  overwrite:Boolean=false):LxSource{
  require(script.length in 100..2_000_000){"音源脚本大小异常"}
  require(script.contains("lx")||script.contains("EVENT_NAMES")||script.contains("send(")){"不是落雪音源脚本"}
  val name=meta(script,"name").ifEmpty{"自定义音源"}
  val dir=File(c.filesDir,"lx");dir.mkdirs()
  // 身份含地址:同名同内容不同CDN地址各存一份JS共存备用,互不覆盖;
  // 同一地址更新仍原位替换自己那条;本地导入无地址按内容身份(兼容旧文件)
  val f=File(dir,Net.md5(name+url+script.take(500))+".js")
  val tmp=File(dir,f.name+".tmp");tmp.writeText(script);if(!tmp.renameTo(f)){f.writeText(script);tmp.delete()}
  var l=sources(c)
  if(overwrite){ // 用户弹窗选覆盖:同名旧源全部删除,只留新导入这条
   l.filter{it.name==name&&it.file!=f.name}.forEach{old->
    File(dir,old.file).delete();closeEngine(old.file);PlatformRegistry.forget(c,old.file)}
   l=l.filter{it.name!=name||it.file==f.name}.toMutableList()}
  // 身份规则(总表19):同名不同内容/版本/地址共存不覆盖;只有同一文件(内容相同)
  // 或同一地址(手动更新该源)才原位替换。手动导入(front)排同名前,竞速手动优先。
  val oldIdx=l.indexOfFirst{it.file==f.name||(url.isNotBlank()&&it.url==url)}
  val old=l.getOrNull(oldIdx)
  val src=LxSource(name,meta(script,"author"),meta(script,"version"),f.name,
   old?.enabled?:true,url.ifBlank{old?.url?:""})
  if(old!=null&&old.file!=f.name){
   File(dir,old.file).delete();closeEngine(old.file);PlatformRegistry.forget(c,old.file)}
  if(oldIdx>=0){l.removeAt(oldIdx)
   // 手动重新添加同一地址:提到最前(手动优先);内置/更新保持原位不抢位
   if(front)l.add(0,src) else l.add(minOf(oldIdx,l.size),src)}
  else if(front)l.add(0,src) else l.add(src)
  saveSources(c,l)
  closeEngine(f.name) // 同名更新:旧上下文作废,下次竞速加载新脚本
  // 导入即后台加载捕获平台声明:新平台/子目录不用等播一首才识别
  val e=engineFor(f.name)
  runCatching{submitEngine(e,2){runCatching{ensure(c,e,src)}}}
  status="已导入 $name（$origin）"
  if(RadioStations.isRadioScript(script))RadioStations.invalidate() // 导入真电台JS后排序读新台单,子串不算
  return src}
 fun importOnline(c:Context,url:String,front:Boolean=true):LxSource=
  importScript(c,Net.getLimited(url.trim(),2_000_000),"在线",front,url.trim())
 fun delete(c:Context,s:LxSource){closeEngine(s.file);PlatformRegistry.forget(c,s.file)
  RadioStations.invalidate()
  // 按地址记删除:删一条CDN备用不连坐同名其它地址,删掉的地址不自动塞回
  (builtinSources.firstOrNull{it.second==s.url}
   ?:builtinSources.firstOrNull{it.first==s.name&&s.url.isBlank()})?.let{
   Store.putStrSync(c,"builtin_js_"+Net.md5(it.first).take(8)+"_deleted","1")}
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
    song.qualities.split(",").forEach{q->val t=q.trim();val e=JSONObject().put("type",t).put("size","")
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
      if(u.startsWith("http")&&song.source!="dt"){
       val p=Net.probeAudio(u,probeTimeoutMs)
       if(p.code>0&&!(p.code in 200..399||p.code==403))
        throw IllegalStateException("链接失效(${p.code})") // 探活超时(-1)不杀链
       // 提示音频屏蔽(0.3.315):合法音频但不是这首歌,判本源失败不出声、
       // 不进缓存,竞速继续换线路;failKind记过期冷却,同源同平台垫底
       if(NoticeGuard.isNotice(u,p.finalUrl,p.totalBytes,p.bitrateKbps,song.duration))
        throw IllegalStateException("提示音频已屏蔽(账号过期/失败提示,非本歌) bytes=${p.totalBytes} br=${p.bitrateKbps} meta=${song.duration}s")}}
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
   protect:Boolean=false):String{
  val pri=if(protect)0 else if(background)2 else if(onlyFile!=null)1 else 0 // 暂定首歌保护竞速按前台优先级,引擎队列不排在预解析后
  if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
  PlatformRegistry.init(c)
  val all=sources(c).filter{if(onlyFile!=null)it.file==onlyFile else it.enabled}
  if(all.isEmpty())throw IllegalStateException("请先在「我的-音源导入」导入落雪音源")
  val ordered=if(onlyFile!=null)all else all.sortedWith(compareBy(
   {src:LxSource->val d=PlatformRegistry.declaredBy(src.file)
    if(d.isEmpty()||song.source in d)0 else 1},
   {src:LxSource->ResolveLedger.score(c,src.file,song.source)}))
  val raceId=raceSeq.incrementAndGet()
  if(token!=0)tokenRaces.getOrPut(token){
   java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())}.add(raceId)
  val cancelled=java.util.concurrent.atomic.AtomicBoolean(false)
  raceCancels[raceId]=cancelled
  if(protect)protectedRaces.add(raceId)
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
   protectedRaces.remove(raceId)
   if(token!=0)tokenRaces[token]?.remove(raceId)}
  // 0.3.316:汇总前保留提示音频内部标记。旧版userErr清洗后标记消失,
  // resolveUrl的noticeSeen恒false,换平台同首是死代码;界面显示仍走userErr清洗。
  throw IllegalStateException(when{
   errs.isEmpty()->"音源解析失败"
   errs.any{it.contains("提示音频")}->"提示音频已屏蔽，已自动换线"
   else->errs.map{userErr(it)}.distinct().joinToString("；")})}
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
   m.contains("提示音频")->2 // 提示音频=账号过期实锤,重记账进冷却
   m.contains("链接失效")->1
   expiredRe.containsMatchIn(m)->2
   m.contains("超时")||ms>=3000->1
   else->0}}
 /** 过期静默换线:账号过期/登录类原始报错只进日志记账,绝不透传到界面弹提示;
  * 用户侧只见通用文案,换线/跳歌自动出歌。 */
 fun userErr(msg:String?):String{
  val m=msg?:"解析失败"
  return if(expiredRe.containsMatchIn(m)||m.contains("提示音频"))"该线路不可用，已自动换线" else m}
 @Volatile private var testSongCache:Song?=null
 fun resolveUrl(c:Context,song:Song,quality:String="320k",prefetch:Boolean=false,fast:Boolean=false,token:Int=0,protect:Boolean=false,noCross:Boolean=false,budgetMs:Long=0):String{
  // 统一地址缓存400条:播放/预解析/下载谁解析谁存,命中直接出声不竞速
  UrlCache.get(song,quality)?.let{return it}
  val t0=System.currentTimeMillis();val errs=mutableListOf<String>()
  // 0.3.314首曲/备选短帽:noCross时只解析本平台(失败由备选歌曲接替,不做同歌跨平台搜索烧时间),budgetMs封顶总预算
  val budget=if(budgetMs>0)budgetMs else if(prefetch)7000L else if(fast)9000L else 20000L
  val bg=prefetch||token==0 // 预解析/下载/无令牌调用都是后台,前台点播可随时取消让路
  fun remain()=budget-(System.currentTimeMillis()-t0)
  // 单次平台尝试:记平台级真实解析延迟+成功率(不是累计等待,不是ping);
  // 成功返回链接,失败记账后返回null,过期/慢都立刻往下换线不干等。
  // 音质档位别名降级:Atmos/Master真请求,不支持按链降级不串档(缓存记请求档)
  fun qualityChain(q:String):List<String>{return when(q){
   "Master"->listOf("master","flac24bit","hires","atmos","flac","320k","128k")
   "Atmos"->listOf("atmos","flac24bit","hires","flac","320k","128k")
   "flac"->listOf("flac","320k","128k")
   "320k"->listOf("320k","128k")
   else->listOf(q)}}
  var noticeSeen=false // 本次解析见过提示音频:换线路全败后须换平台同首,不直接切下一首
  fun attempt(s:Song,capMs:Long):String?{
   if(capMs<600)return null
   UrlCache.get(s,quality)?.let{return it}
   val chain=qualityChain(quality)
   val attemptStart=System.currentTimeMillis()
   fun leftMs()=capMs-(System.currentTimeMillis()-attemptStart)
   if(chain.size>1){
    // 高档别名共享前45%预算,兜底档留足:别名全超时不能挤没flac/320k/128k
    val aliases=chain.dropLast(2)
    for((i,q) in aliases.withIndex()){
     val aliasBudget=(capMs*45/100-(System.currentTimeMillis()-attemptStart))
      .coerceAtLeast(0L)/(aliases.size-i)
     if(aliasBudget<400)break
     val u=runCatching{extractUrl(call(c,"musicUrl",s,q,
      aliasBudget,token=token,background=bg,prefetchRace=prefetch,protect=protect))}
      .onFailure{if((it.message?:"").contains("提示音频"))noticeSeen=true}.getOrNull()
     if(u!=null&&u.startsWith("http")){UrlCache.put(s,quality,u,s.source);return u}
     if(stale(token))throw IllegalStateException("已切歌,旧解析取消")}
    val tail=chain[chain.size-2]
    // 0.3.313:两档链(320k->128k)首档给75%预算。旧40%帽(首试3200ms时仅1280ms)
    // 把正常1.5-3秒的JS解析掐超时,再全源重竞速128k,一首烧两轮=点歌十多秒主因之一。
    val tailCap=if(chain.size==2)(capMs*75/100).coerceAtLeast(0L)
     else minOf(leftMs()*2/3,capMs*40/100).coerceAtLeast(0L)
    if(tailCap>=500){
     val u=runCatching{extractUrl(call(c,"musicUrl",s,tail,tailCap,token=token,
      background=bg,prefetchRace=prefetch,protect=protect))}
      .onFailure{if((it.message?:"").contains("提示音频"))noticeSeen=true}.getOrNull()
     if(u!=null&&u.startsWith("http")){UrlCache.put(s,quality,u,s.source);return u}
     if(stale(token))throw IllegalStateException("已切歌,旧解析取消")}}
   val a0=System.currentTimeMillis()
   return try{val u=extractUrl(call(c,"musicUrl",s,chain.last(),leftMs().coerceAtLeast(400L),token=token,
     background=bg,prefetchRace=prefetch,protect=protect))
    val ms=System.currentTimeMillis()-a0
    if(u.startsWith("http")){ResolveLedger.record(c,"*plat",s.source,ms,true)
     UrlCache.put(s,quality,u,s.source);u}
    else{errs+="${s.source}/$quality 未返回链接"
     ResolveLedger.record(c,"*plat",s.source,ms,false,failKind("未返回链接",ms));null}
   }catch(e:Exception){if(stale(token))throw e
    if((e.message?:"").contains("提示音频"))noticeSeen=true
    val ms=System.currentTimeMillis()-a0;errs+=e.message?:"解析失败"
    ResolveLedger.record(c,"*plat",s.source,ms,false,failKind(e.message,ms));null}}
  // 0.3.293换线策略(旧版:首选平台独占整个9秒预算,烧完才跨平台且剩<2.5秒直接放弃,
  // 过期/高延迟线路一首堵满9秒还不出歌):
  // 首选平台只给一档短帽(按其真实解析延迟EWMA定帽,已知过期冷却中直接跳过先换平台),
  // 过期报错/超时到帽立即跨平台竞速(同名同歌手同音质不降档,按真实解析延迟排序,
  // 过期冷却中的平台垫底),跨平台无果且还有预算再回首选平台用剩余预算兜底
  // (只在该平台有的歌不被误杀)。总预算不变,只是不再让死线/慢线独占。
  val platLat=ResolveLedger.platformLat(c,song.source)
  val firstCap=when{
   ResolveLedger.platformDead(c,song.source)->0L // 已知过期:不先堵它,立马换平台
   fast||prefetch->if(platLat>0)minOf(3200L,maxOf(2200L,(platLat*1.8).toLong())) else 3200L
   else->if(platLat>0)minOf(6000L,maxOf(3000L,(platLat*1.8).toLong())) else 6000L}
  fun findAlts(capMs:Long):List<Song>{return runCatching{MusicApi.search(song.name+" "+song.singer,
     timeoutMs=capMs)}.getOrDefault(emptyList())
    .filter{it.source!=song.source&&it.name==song.name&&
     (it.singer==song.singer||it.singer.isEmpty()||song.singer.isEmpty())&&
     (song.duration<=0||it.duration<=0||kotlin.math.abs(it.duration-song.duration)<=15)}
    .distinctBy{it.source}
    .sortedBy{ResolveLedger.platformScore(c,it.source)}.take(3)}
  // 0.3.294:首选平台预计慢(真实延迟EWMA>1.5秒)时,跨平台搜索与首试并行跑,
  // 首试烧帽失败后候选已备好,不再串行多等1.8秒搜索;快平台不预搜,不抢带宽。
  val altExec=if(!noCross&&(fast||prefetch)&&firstCap>0&&platLat>1500)
   java.util.concurrent.Executors.newSingleThreadExecutor{r->
    Thread(r,"alt-search").apply{isDaemon=true}} else null
  val altFuture=altExec?.submit(java.util.concurrent.Callable<List<Song>>{findAlts(1800L)})
  try{
  if(firstCap>0)attempt(song,minOf(firstCap,remain()))?.let{
   UrlCache.put(song,quality,it,song.source);return it}
  if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
  if(noCross){ // 首曲短帽:本平台失败立即抛,Player毫秒切已预解析备选,不跨平台搜同歌
   // 已知过期平台(firstCap=0)不重烧同平台,直接切备选;首试快失败才同平台换源再试
   if(firstCap>0&&remain()>=1200)attempt(song,remain())?.let{
    UrlCache.put(song,quality,it,song.source);return it}
   // 0.3.315用户定版:提示音频屏蔽后先换线路(竞速已换)再换平台播同一首,
   // 都没有才切下一首。只在实锤提示音频时破例跨平台(预算内),普通慢/失败
   // 仍走秒播短帽切备选,不动已秒播路径。
   if(noticeSeen&&remain()>=1800){
    Stage.log(c,"notice audio: cross-platform same song ${song.name} remain=${remain()}")
    for(alt in findAlts(minOf(1500L,remain()-1000))){
     val left=remain();if(left<900)break
     attempt(alt,minOf(2500L,left))?.let{
      UrlCache.put(song,quality,it,alt.source)
      status="提示音频屏蔽,已换平台解析：${alt.source}";return it}
     if(stale(token))throw IllegalStateException("已切歌,旧解析取消")}}
   Stage.log(c,"resolve head fail fast "+errs.distinct().joinToString("；").take(300))
   throw IllegalStateException("首曲解析失败,切备选")}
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
   {src:LxSource->ResolveLedger.score(c,src.file,song.source)}))
  for(src in ordered.take(2)){
   val u=runCatching{extractUrl(call(c,"musicUrl",song,quality,7000,
    onlyFile=src.file,background=true,prefetchRace=true))}.getOrNull()
   if(u!=null&&u.startsWith("http")&&u!=cur){
    UrlCache.putBackup(song,quality,u,src.file);return u}}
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
