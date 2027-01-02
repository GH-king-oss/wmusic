package com.wmusic.app
import android.net.Uri
import android.provider.DocumentsContract
import android.app.*
import android.content.*
import android.media.*
import android.media.audiofx.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.File

enum class Effect(val label:String){NONE("原声"),PANORAMA_51("全景环绕 5.1"),VOCAL("纯净人声"),BASS("超重低音"),HIFI("一键 HiFi"),LIVE("虚拟现场"),BLACK_DIAMOND("黑钻蝰蛇母带")}
enum class Headphone(val label:String){NONE("不勾选（外放）"),AKG("AKG K240 MKII"),SONY("Sony XM5"),AIRPODS("AirPods Pro")}
enum class PlayMode(val label:String,val icon:String){
 LOOP("列表循环","↻"),SINGLE("单曲循环","↻¹"),SHUFFLE("随机播放","⇄")} // 模式只有3种:循环/单曲/随机,无顺序(0.3.126)

/** 播放内核：ExoPlayer + 自研环绕 DSP（Dsp.kt）优先，失败自动 MediaPlayer+系统音效兜底；不加载 mpv .so。 */
object Player{
 var queue by mutableStateOf<List<Song>>(emptyList())
 var index by mutableIntStateOf(-1)
 var playing by mutableStateOf(false)
 var loading by mutableStateOf(false)
 var position by mutableLongStateOf(0L)
 var resumePosMs=0L // 杀进程重开中央播放续播进度
 var duration by mutableLongStateOf(0L)
 var error by mutableStateOf("")
 var effect by mutableStateOf(Effect.NONE)
 var masterOn by mutableStateOf(false) // 至臻母带开关:可单独(原声+至臻)也可与其它音效组合,切原声不清除
 var bassLimit by mutableStateOf(false) // 0.3.236临时A/B:false=A酒吧档 true=B最早五音效版,只影响超重低音
 var headphone by mutableStateOf(Headphone.NONE)
 var mode by mutableStateOf(PlayMode.LOOP)
 private val shuffleHistory=mutableListOf<Int>()
 var lyricText by mutableStateOf("")
 var pendingLabel by mutableStateOf("") // 点分类/模式秒转播放页时的加载标题，后台选歌中
 // 无限随机续播(模式/分类电台):队列快播完自动拉新一批追加,不再只有20首循环;null=普通列表
 private var refillProvider:(()->Reco.Result)?=null
 private var radio=false // 主页电台(模式/分类/随机):随机一直播+无限续拉;排行榜/列表无refill=源多少首多少按序
 var radioMode by mutableStateOf(false) // 队列页显示"无限续播"用
 var queueType by mutableStateOf("fixed") // radio/chart/fixed：决定换一批与理由标签
 var queueReasons by mutableStateOf<Map<String,String>>(emptyMap())
 var queueCats by mutableStateOf<Map<String,String>>(emptyMap())
 var queueSlots by mutableStateOf<Map<String,String>>(emptyMap())
 var radioModeName by mutableStateOf("默认");var radioCategory by mutableStateOf("")
 @Volatile var changingBatch=false
 // changeBatch独立代次令牌(0.3.316四次回炉):网络换批飞行中用户明确操作
 // (队列点歌playAt/手动next·prev/移除/撤销恢复,以及换分类/模式/播完切批
 // 等已radioGen++的路径)即bump令牌作废迟到批,不让它整批盖掉用户刚点的
 // 歌;只bump本令牌不bump radioGen,后台collectNextBatch备批不受误杀。
 // changingBatch令牌持有式:只有占位飞行(owner=其令牌)能在finally清占位,
 // 中断即清占位——旧飞行未回来也可立刻再点换一批(本地备批就绪直接切),
 // 旧飞行回来只丢弃不弹失败、不清新飞行的占位。
 @Volatile private var changeBatchGen=0
 @Volatile private var changeBatchOwner=0 // 当前占位飞行令牌,0=无飞行占位
 private val changeBatchLock=Any()
 private fun invalidateChangeBatch(){synchronized(changeBatchLock){
  changeBatchGen++;changeBatchOwner=0;changingBatch=false}}
 private var currentStartedAt=0L;private var currentListenedMs=0L;private var lastTickAt=0L
 private val recentManualSkips=mutableListOf<Long>()
 private var pendingSkipSong:Song?=null;private var pendingSkipJob:Job?=null
 private var lastSkippedSong:Song?=null;private var lastSkippedAt=0L
 private var listenFlushMs=0L
 @Volatile private var refilling=false;private var consecutiveFails=0;private var predeterminedShuffle=-1;private var refillFailAt=0L
 // 每批定版(0.3.316):分类一批20首/纯模式一批30首,播完整批换新批零重合,
 // 不等补满100首;下一批首曲播稳后后台备好,播完直接换不空窗。
 private fun batchTarget()=if(radioCategory.isNotEmpty())20 else 30
 @Volatile private var nextBatch:List<Song> = emptyList()
 @Volatile private var radioGen=0 // 换批/换电台代次:旧预拉迟到结果直接作废,不把刚上屏的批又塞回下一批
 // 本次电台全部已入队历史(key+歌名歌手):新批与历史去重,播过的/显示过的绝不重复进下一批=无限不循环
 private val radioHistoryKeys=java.util.Collections.synchronizedSet(mutableSetOf<String>())
 private val radioHistoryNames=java.util.Collections.synchronizedSet(mutableSetOf<String>())
 private fun radioRemember(list:List<Song>){list.forEach{radioHistoryKeys.add(it.key);radioHistoryNames.add(Reco.workKey(it))}}
 // 已播下标集合(普通列表随机用)
 private val playedIdx=java.util.Collections.synchronizedSet(mutableSetOf<Int>())
 private val playedOrder=mutableListOf<Int>()
 private var refillRetryJob:Job?=null
 val current:Song? get()=queue.getOrNull(index)
 private var mp:MediaPlayer?=null
 private var exo:ExoPlayer?=null
 private val dsp=SurroundProcessor()
 private var lastUrl="";private var exoFellBackGen=-1
 // 电台专属通道(dt直播台,与歌曲点播完全分开):多线路竞速选线+卡住切备用+
 // 30秒起播超时不淘汰+大缓冲+停后台预解析;歌曲参数一个不动。
 @Volatile private var liveLines:List<String> = emptyList()
 @Volatile private var liveLineIdx=0
 private var liveRetry=0;private var liveRetryJob:Job?=null // 单线台同线退避重试计数(港澳台全单线/revma间歇断连)
 private var exoIsLive=false;private var exoTier="";private var exoReadyGen=-1
 private var stallJob:Job?=null
 private fun isLive(s:Song?)=s?.source=="dt"
 var engineName by mutableStateOf("ExoPlayer+DSP")
 private val playGen=java.util.concurrent.atomic.AtomicInteger(0)
 private var playJob:Job?=null;private var prefetchJob:Job?=null;private var memJob:Job?=null;private var watchdogJob:Job?=null
 private var eq:Equalizer?=null;private var bass:BassBoost?=null;private var virt:Virtualizer?=null
 private var reverb:PresetReverb?=null;private var loud:LoudnessEnhancer?=null
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var appCtx:Context?=null
 // 统一地址缓存400条(Speed.kt UrlCache):播放/预解析/搜索预解析/下载共用,
 // 键含音质档不串档,15分钟过期。旧Player私有32条已撤。
 private var reResolveLevelGen=-1;private var reResolveLevel=0
 private fun quality()=Store.getStr(ctx(),"quality","320k")
 private fun cachedUrl(song:Song):String?=UrlCache.get(song,quality())
 private fun putUrl(song:Song,u:String){UrlCache.put(song,quality(),u,song.source)}
 private fun invalidateUrl(song:Song){UrlCache.invalidate(song,quality())}
 // 失效三级切换(第2次):1备用地址秒切续播 -> 2同音质竞速重解析 -> 3跨平台同名同歌手
 // (resolveUrl内含跨平台兜底);三级都失败才skipFailed跳下一首,不降音质。
 private fun reResolve(song:Song,gen:Int):Boolean{
  if(isLive(song))return false // 电台只切本台备用线路,不进歌曲重解析/跨平台
  if(!lastUrl.startsWith("http"))return false
  if(reResolveLevelGen!=gen){reResolveLevelGen=gen;reResolveLevel=0}
  val pos=position
  if(reResolveLevel==0){
   val bak=UrlCache.getBackup(song,quality())
   if(bak!=null&&bak!=lastUrl){reResolveLevel=1
    Stage.log(ctx(),"link expired, switch backup pos=$pos")
    putUrl(song,bak);startMedia(bak,song,gen);if(pos>0)seekTo(pos);return true}
   reResolveLevel=1}
  if(reResolveLevel>=2)return false
  reResolveLevel=2;invalidateUrl(song)
  Stage.log(ctx(),"link expired, re-resolve race+cross pos=$pos")
  scope.launch{try{val u=LxEngine.resolveUrl(ctx(),song,quality(),fast=true);putUrl(song,u)
   withContext(Dispatchers.Main){if(gen==playGen.get()){startMedia(u,song,gen);if(pos>0)seekTo(pos)}}}
   catch(e:Throwable){withContext(Dispatchers.Main){
    if(gen==playGen.get()&&!skipFailed(gen,"失效三级全失败")){
     loading=false;playing=false;error="已自动换线，请切下一首"}}}}
  return true}
 @Volatile var prefetchedHeadBytes=0
 // 音频内存仓16MiB/2首(第2次分仓72MiB):整首改走磁盘缓存300MB,内存只留当前+上一首;
 // 回切命中磁盘同样秒播,不再内存囤5首64MiB挤封面/引擎。
 private val memCache=LinkedHashMap<String,ByteArray>(4,0.75f,true)
 private fun memPut(k:String,b:ByteArray){if(b.size>MemoryBudget.AUDIO)return
  synchronized(memCache){memCache[k]=b
  while(memCache.size>2||memCache.values.sumOf{it.size}>MemoryBudget.AUDIO){
   val first=memCache.keys.firstOrNull()?:break;if(first==k&&memCache.size<=2)break;memCache.remove(first)}}}
 fun memCacheBytes()=synchronized(memCache){memCache.values.sumOf{it.size}}
 fun clearMemCache(){synchronized(memCache){memCache.clear()}}
 fun memCached(key:String)=synchronized(memCache){memCache.containsKey(key)}

 fun init(c:Context){appCtx=c.applicationContext;DiskCache.appCtx=c.applicationContext;Net.preheat()
  effect=runCatching{Effect.valueOf(Store.getStr(c,"effect","NONE"))}.getOrDefault(Effect.NONE)
  // 旧存档SAMSUNG槽位迁移到SONY(Sony XM5),已选预设不丢
  headphone=runCatching{Headphone.valueOf(Store.getStr(c,"headphone","NONE").replace("SAMSUNG","SONY"))}.getOrDefault(Headphone.NONE)
  mode=runCatching{PlayMode.valueOf(Store.getStr(c,"playmode","LOOP"))}.getOrDefault(PlayMode.LOOP) // 旧版存的SEQUENCE已删,回退列表循环
  if(Store.getStr(c,"playmode","LOOP")=="SEQUENCE")Store.putStr(c,"playmode","LOOP")
  // 旧版黑钻占用effect槽位:迁移为原声+至臻开(至臻可单独使用,不丢状态);
  // 重启恢复含原声基底:masterOn按存档恢复,不因基底是原声而清除
  if(effect==Effect.BLACK_DIAMOND){effect=Effect.NONE;masterOn=true;Store.putStr(c,"effect","NONE");Store.putStr(c,"masterOn","1")}
  else masterOn=Store.getStr(c,"masterOn","0")=="1"
  bassLimit=Store.getStr(c,"bass_limit","0")=="1";Brain.sessionNoRecord=false
  if(queue.isEmpty()){val (saved,idx,type)=savedQueue(c)
   if(saved.isNotEmpty()){queue=saved;index=idx.coerceIn(0,saved.size-1);queueType=type
    radioModeName=Store.getStr(c,"saved_mode","默认");radioCategory=Store.getStr(c,"saved_cat","")
    queueReasons=savedReasons(c);queueCats=savedCats(c)
    radioRemember(queue) // 恢复队列也记历史,续批不重复旧队列
    if(type=="radio")VariantStore.extendBatch(c,queue) // 恢复的电台批整批记入硬排除,重开点新批不与恢复批重合
    if(type=="radio"){radio=true;radioMode=true;refillProvider=genericProvider()}
    position=Store.getStr(c,"saved_pos","0").toLongOrNull()?:0}} // 杀进程重开恢复队列/当前歌/进度/模式分类,不自动播
  DspState.effect=effect;DspState.headphone=headphone;DspState.masterOn=masterOn;DspState.bassLimit=bassLimit;LxEngine.prewarm(c)}
 private fun ctx()=appCtx!!

 /** 点模式/分类立即停旧歌进加载态:旧版选歌期间旧歌继续播十几秒,像没切过去 */
 // 暂定首歌预解析(第2次重叠):选歌首路回来即挑暂定首3首后台解析(保护竞速不被
 // playCurrent新令牌取消),定版置首后playCurrent直接等它结果,不串行等选满再解析。
 private val provisionalJobs=java.util.concurrent.ConcurrentHashMap<String,Deferred<String?>>()
 // 首曲/备选软失败记时(内存,10分钟):成品索引选队首与预解析都跳过刚失败的,
 // 不写持久冷却(网络抖动不误杀整类),成功即清除。
 private val headFailAt=java.util.concurrent.ConcurrentHashMap<String,Long>()
 fun headRecentlyFailed(key:String):Boolean{
  val at=headFailAt[key]?:return false
  if(System.currentTimeMillis()-at<10*60*1000L)return true
  headFailAt.remove(key);return false}
 fun markHeadResult(key:String,ok:Boolean){
  if(ok)headFailAt.remove(key) else headFailAt[key]=System.currentTimeMillis()}
 fun preResolveProvisional(c:Context,songs:List<Song>){
  init(c)
  songs.filter{it.source!="dt"}.take(3).forEachIndexed{idx,song-> // 直播台不预解析,不污染线路轮换
   if(cachedUrl(song)!=null||memCached(song.key))return@forEachIndexed
   if(provisionalJobs.containsKey(song.key))return@forEachIndexed
   // 0.3.314:队首即成品索引锁定的首曲,备选即队列第2/3首,提前解析与实际
   // 队首严格对齐;首曲立即解析,备选延后700ms(防引擎排队互堵,313结论)。
   // 短帽4秒+不跨平台搜同歌:失败快速暴露,Player毫秒切备选,不烧9秒。
   val job=scope.async{
    if(idx>0)delay(700)
    val u=runCatching{LxEngine.resolveUrl(c,song,quality(),fast=true,protect=true,
     noCross=true,budgetMs=4000).also{putUrl(song,it)}}.getOrNull()
    markHeadResult(song.key,u!=null);u}
   provisionalJobs[song.key]=job
   job.invokeOnCompletion{provisionalJobs.remove(song.key,job)}}}
 // 种子首曲+备选提前解析(0.3.312第一批):开App后台串行解析53分类首曲与备选进
 // UrlCache(15分钟TTL),点击命中缓存直接出声。顺序:已选分类/主页4类首曲+备选在前,
 // 其余分类先首曲后备选;串行+间隔,不与前台抢引擎/带宽(308并发2全量刷新的教训),
 // 正在加载起播时让路;每5分钟只补临过期(>10分钟)的,不重复打新鲜地址。
 private val seedPrewarmStarted=java.util.concurrent.atomic.AtomicBoolean(false)
 fun preResolveSeedIndex(c:Context){
  if(!seedPrewarmStarted.compareAndSet(false,true))return
  init(c);val app=c.applicationContext
  scope.launch{
   while(true){
    // 0.3.316冷启动不等预热:先解析162键x2套变体队首并钉住地址区,
    // 成品索引重建排在队首解析之后,不挡冷启动首点秒播。
    val variantHeads=runCatching{VariantStore.headsOrdered(app)}
     .getOrDefault(emptyList())
    UrlCache.pinHeads(variantHeads,quality()) // 队首地址钉住区,不被普通缓存挤掉
    val targets=(variantHeads+RadioEngine.finishedHeads(app)).distinctBy{it.key}
     .filter{UrlCache.ageMs(it,quality())>10*60*1000L&&!memCached(it.key)&&
      !headRecentlyFailed(it.key)&&DiskCache.audioFile(it)==null}
    var done=0
    // 0.3.313:双路并行预解析(旧串行106首,每首1-3秒要3-5分钟才覆盖完,
    // 用户开App一分钟内点歌大多没命中缓存)。前台点播pri0插队+loading让路不变。
    for(chunk in targets.chunked(4)){ // 162键队首全覆盖:4路并行,尾部类不排队饿死
     var waited=0L
     while(loading&&waited<20000){delay(300);waited+=300} // 前台起播优先
     val jobs=chunk.filter{UrlCache.ageMs(it,quality())>10*60*1000L}.map{song->
      scope.async{val ok=runCatching{LxEngine.resolveUrl(app,song,quality(),
       prefetch=true,fast=true,noCross=true,budgetMs=4000)}.isSuccess
       markHeadResult(song.key,ok);ok}}
     jobs.forEach{if(it.await())done++}
     delay(120)}
    if(targets.isNotEmpty())
     Stage.log(app,"seed pre-resolve targets=${targets.size} ok=$done cache=${UrlCache.size()} pinned=${UrlCache.pinnedCount()}")
    runCatching{RadioEngine.rebuildFinished(app)} // 成品重建在队首解析后,不挡首点
    delay(5*60*1000L)}}}
 fun beginPending(label:String){
  playGen.incrementAndGet();LxEngine.newResolveToken()
  LxEngine.cancelProtectedRaces();provisionalJobs.clear()
  playJob?.cancel();prefetchJob?.cancel();liveRetry=0;liveRetryJob?.cancel() // 新点播重置单线重试;watchdogJob?.cancel();refillRetryJob?.cancel()
  refillProvider=null;radio=false;radioMode=false;queueType="fixed";nextBatch=emptyList();radioGen++;invalidateChangeBatch();radioHistoryKeys.clear();radioHistoryNames.clear() // 旧电台续拉/重试/换批飞行作废,不往新选歌里塞旧批
  runCatching{exo?.pause()};runCatching{if(mp?.isPlaying==true)mp?.pause()}
  playing=false;loading=true;pendingLabel=label;error=""}
 /** 通用续批(0.3.315队列无限续播):无专属refill的队列(搜索/榜单/收藏/歌单/
  * 恢复队列)播完也续新一批——按当前模式/分类走RadioEngine组队。 */
 private fun genericProvider():()->Reco.Result={
  val app=ctx();val m=radioModeName;val cat=radioCategory
  if(cat.isNotEmpty())RadioEngine.fetchCategory(app,cat,RadioEngine.clickBatch("cat_$cat"),m)
  else RadioEngine.fetchMode(app,m,RadioEngine.clickBatch("mode_$m"))}
 private var freshPage=0
 /** 紧急新歌源:provider返回全是历史歌续不上时,轮换搜索页/榜单拉真新歌,
  * 过历史去重+组队时长门。IO线程调。 */
 private fun freshCandidates():List<Song>{
  val page=++freshPage
  val kws=listOf("热歌","新歌","流行热歌","网络热歌")
  val charts=listOf("3778678","19723756","3779629","2884035","2250011882")
  val raw=mutableListOf<Song>()
  raw+=runCatching{MusicApi.search(kws[page%kws.size],page,timeoutMs=6000,minResults=18)}
   .getOrDefault(emptyList())
  if(raw.size<18)raw+=runCatching{MusicApi.chart(charts[page%charts.size],5000)}
   .getOrDefault(emptyList())
  val cur=current
  if(cur!=null&&cur.singer.isNotBlank())
   raw+=runCatching{MusicApi.search(cur.singer,page,timeoutMs=5000,minResults=12)}
    .getOrDefault(emptyList())
  val last=VariantStore.lastBatch(ctx())
  return raw.filter{it.source!="dt"&&it.key !in radioHistoryKeys&&
   Reco.workKey(it) !in radioHistoryNames&&Reco.workKey(it) !in last&&
   !QueueGate.tooShort(it,radioCategory)}
   .distinctBy{Reco.workKey(it)}}
 // restore=显式恢复标记(0.3.316三次回炉):恢复上次队列由调用方明说,
 // 不靠start>0猜——恢复时idx恰为0(刚开播就杀进程)也整批保留不覆盖记账;
 // 新批start恒0走覆盖记账。默认false,旧调用点语义不变。
 fun playListV2(c:Context,list:List<Song>,start:Int,refill:(()->Reco.Result)?,type:String,reasons:Map<String,String>,catMap:Map<String,String>,slots:Map<String,String>,modeName:String,category:String,restore:Boolean=false){
  if(list.isEmpty()){error="列表为空";loading=false;pendingLabel="";return}
  init(c);refillProvider=refill;radio=refill!=null;radioMode=radio&&type=="radio";queueType=type
  queueReasons=reasons;queueCats=catMap;queueSlots=slots
  if(modeName.isNotEmpty())radioModeName=modeName;radioCategory=category;consecutiveFails=0;predeterminedShuffle=-1;shuffleHistory.clear();playedIdx.clear();playedOrder.clear();refillRetryJob?.cancel();nextBatch=emptyList();radioGen++;invalidateChangeBatch();radioHistoryKeys.clear();radioHistoryNames.clear()
  if(radio){ // 一批20/30首:不足先起播后台补到批满,超过只取当前起一批
   val uniq=list.distinctBy{Reco.workKey(it)}
   val st=start.coerceIn(0,uniq.size-1)
   if(restore){ // 恢复上次队列(显式标记,idx=0也算恢复):整批保留不截断
    // (含补满/兜底插入后超批目标的尾巴),idx前已上屏歌不消失;记账只追加
    // 合并(extendBatch)不覆盖——靠idx猜时idx=0恢复被误判新批,take截断+
    // noteBatch覆盖,尾巴与此前extendBatch记账全丢,下批立刻可能重复。
    queue=uniq;index=st;radioRemember(queue);VariantStore.extendBatch(c,uniq)
   }else{queue=uniq.take(batchTarget());index=0;radioRemember(queue)
    VariantStore.noteBatch(c,queue)} // 新批开播记为上一批,下一批零重合硬排除
  }else{queue=list;index=start.coerceIn(0,list.size-1);radioRemember(queue)}
  persistQueue();playCurrent();ensureRefill()}
 fun playListSimple(c:Context,list:List<Song>,start:Int){playListV2(c,list,start,null,"fixed",emptyMap(),emptyMap(),emptyMap(),"","")}
 fun playListSimple(c:Context,list:List<Song>,start:Int,type:String){playListV2(c,list,start,null,type,emptyMap(),emptyMap(),emptyMap(),"","")}
 fun persistQueue(){val c=appCtx?:return;runCatching{
  val a=org.json.JSONArray();queue.take(100).forEach{a.put(it.toJson())}
  Store.putStrSync(c,"saved_queue",a.toString());Store.putStr(c,"saved_index",index.toString());Store.putStr(c,"saved_pos",position.toString())
  Store.putStr(c,"saved_type",queueType);Store.putStr(c,"saved_mode",radioModeName)
  Store.putStr(c,"saved_cat",radioCategory)
  Store.putStr(c,"saved_reasons",org.json.JSONObject(queueReasons).toString())
  Store.putStr(c,"saved_cats",org.json.JSONObject(queueCats).toString())}}
 fun savedQueue(c:Context):Triple<List<Song>,Int,String>{
  val a=runCatching{org.json.JSONArray(Store.getStr(c,"saved_queue","[]"))}.getOrDefault(org.json.JSONArray())
  val list=List(minOf(a.length(),100)){Song.from(a.optJSONObject(it)?:org.json.JSONObject())}.filter{it.name.isNotBlank()}
  return Triple(list,Store.getStr(c,"saved_index","0").toIntOrNull()?:0,Store.getStr(c,"saved_type","fixed"))}
 fun savedReasons(c:Context):Map<String,String>{val o=runCatching{org.json.JSONObject(Store.getStr(c,"saved_reasons","{}"))}.getOrDefault(org.json.JSONObject())
  return o.keys().asSequence().associateWith{o.optString(it)}}
 fun savedCats(c:Context):Map<String,String>{val o=runCatching{org.json.JSONObject(Store.getStr(c,"saved_cats","{}"))}.getOrDefault(org.json.JSONObject())
  return o.keys().asSequence().associateWith{o.optString(it)}}
 fun updateRadioContext(modeName:String,category:String,provider:(()->Reco.Result)?){
  radioModeName=modeName;radioCategory=category;if(provider!=null){refillProvider=provider;radio=true;radioMode=true;queueType="radio";nextBatch=emptyList();radioGen++;invalidateChangeBatch()}
  persistQueue()}
 /** 换一批(第2次):预备批已备好就整批秒换(首歌已预解析);没备好只拉先出20/30首
  * 立即换,后台补满100+再预备下一批。旧版等满100首才换=真机13秒。失败保留旧队列。 */
 /** 下一批本地常驻预备(换一批毫秒切换):内存变体/成品队列同步组批,
  * 不等网络provider;后台ensureRefill再补满/刷新。主线程可调(纯内存)。 */
 private fun prepareLocalNextBatch(){
  if(nextBatch.isNotEmpty())return
  val c=appCtx?:return
  // 预备不记账(record=false),排除本批全部历史,两套零重合保证备批不含本批歌
  val local=(VariantStore.select(c,radioCategory,radioModeName,
    exclude=synchronized(radioHistoryNames){radioHistoryNames.toSet()},record=false)?.songs
   ?:RadioEngine.fetchFinished(c,radioCategory,radioModeName)?.songs).orEmpty()
  val add=local.filter{it.key !in radioHistoryKeys&&
   Reco.workKey(it) !in radioHistoryNames&&!QueueGate.tooShort(it,radioCategory)}
   .distinctBy{Reco.workKey(it)}.take(batchTarget())
  if(add.size>=5){nextBatch=add;radioRemember(add)
   Stage.log(c,"next batch local prepared n=${add.size}")
   // 备批队首+备选提前解析,播完/换一批点下即命中缓存不空窗
   val ptoken=LxEngine.currentToken()
   add.take(2).forEach{song->if(cachedUrl(song)==null)scope.launch{
    runCatching{putUrl(song,LxEngine.resolveUrl(c,song,quality(),
     prefetch=true,fast=true,token=ptoken))}}}}}
 fun changeBatch(onDone:(Boolean)->Unit){
  val t0=System.currentTimeMillis()
  if(nextBatch.isEmpty())prepareLocalNextBatch() // 本地毫秒出单,不等网络
  val provider=refillProvider?:genericProvider().also{refillProvider=it;radio=true;radioMode=true}
  if(changeBatchOwner!=0){onDone(false);return} // 真飞行占位中才拦;中断已清占位,旧飞行未回也可再点
  if(nextBatch.isNotEmpty()){
   val acc=nextBatch.take(batchTarget()) // 防御截批:备批异常超量也不整批上屏超20/30
   invalidateChangeBatch() // 本地切批作废任何旧网络飞行,迟到批不许盖回来
   nextBatch=emptyList();radioGen++;radioRemember(acc)
   VariantStore.noteBatch(ctx(),acc)
   queue=acc;index=0;playedIdx.clear();playedOrder.clear();shuffleHistory.clear()
   predeterminedShuffle=-1;error="";persistQueue();playCurrent();ensureRefill()
   Stage.log(ctx(),"changeBatch local switch ms=${System.currentTimeMillis()-t0} n=${acc.size}")
   onDone(true);return}
  // 网络路径双守卫(0.3.316三/四次回炉):provider要跑数秒,期间点新分类/
  // 模式、播完自动切批、取消分类都会radioGen++;队列弹窗明确操作
  // (playAt/手动next·prev/移除/撤销恢复)只bump独立令牌不碰radioGen
  // (不误杀collectNextBatch备批)。任一不一致=这批已过期,整批丢弃不碰
  // queue/index/lastBatch/reasons,也不弹失败toast(用户已明确改主意)。
  // 本地路径同步无此竞态。
  changingBatch=true;val gen=radioGen
  val token=synchronized(changeBatchLock){changeBatchGen++;changeBatchOwner=changeBatchGen;changingBatch=true;changeBatchGen}
  scope.launch{try{
   val res=runCatching{provider()}.getOrNull()
   if(gen!=radioGen||token!=changeBatchGen){Stage.log(ctx(),"changeBatch stale gen=$gen cur=$radioGen token=$token curToken=$changeBatchGen discard")
    return@launch}
   val acc=res?.songs.orEmpty()
    .filter{it.key !in radioHistoryKeys&&Reco.workKey(it) !in radioHistoryNames}
    .distinctBy{Reco.workKey(it)}.take(batchTarget()) // 防御截批:provider多给也不超20/30上屏
   withContext(Dispatchers.Main){
    if(gen!=radioGen||token!=changeBatchGen){ // IO检查后到主线程前又被切走:同样丢弃,不盖新批/用户刚点的歌
     Stage.log(ctx(),"changeBatch stale(main) gen=$gen cur=$radioGen token=$token curToken=$changeBatchGen discard")}
    else if(acc.isEmpty()){error="换一批失败，已保留当前队列";onDone(false)} // 只提示不恢复快照:本函数从未清空queue,恢复快照反而抹掉等待期间的移除/playAt位置/appendNew·skipFailed插入歌
    else{if(res!=null){queueReasons=queueReasons+res.reasons;queueCats=queueCats+res.categories;queueSlots=queueSlots+res.slots}
     queue=acc;index=0;nextBatch=emptyList();radioGen++;radioRemember(acc)
     VariantStore.noteBatch(ctx(),acc)
     playedIdx.clear();playedOrder.clear();shuffleHistory.clear();predeterminedShuffle=-1;error=""
     persistQueue();playCurrent();ensureRefill();onDone(true)}}}
   finally{synchronized(changeBatchLock){ // 令牌持有式清占位:只有占位飞行清自己,旧飞行不清新飞行的占位
    if(changeBatchOwner==token){changeBatchOwner=0;changingBatch=false}}}}}
 fun removeFromQueue(i:Int):Song?{if(i !in queue.indices||i==index)return null
  invalidateChangeBatch() // 明确移除:作废换批迟到批,空批回来也不许恢复快照把移除的歌塞回
  val removed=queue[i];queue=queue.filterIndexed{idx,_->idx!=i}
  if(i<index)index--;persistQueue();return removed}
 fun restoreToQueue(song:Song,at:Int){if(queue.any{it.key==song.key})return
  invalidateChangeBatch() // 撤销恢复同为明确操作:迟到批不许整批盖掉刚恢复的队列
  val pos=at.coerceIn(0,queue.size);queue=queue.toMutableList().apply{add(pos,song)}
  if(pos<=index)index++;persistQueue()}
 /** 搜索结果预解析:首批结果上屏即后台预解析前6首链接进缓存,用户点歌命中缓存直接起播,
  * 不再点完才从零解析一直加载中。令牌机制:用户点任意歌立即作废预取,不堵JS队列;
  * 正在加载歌曲时不启动,免得令牌误杀正在解析的那首。 */
 fun prefetchSearchResults(c:Context,list:List<Song>){
  init(c);if(loading||isLive(current))return // 播电台不后台预解析抢带宽
  val gen=playGen.get()
  val targets=list.filter{it.source!="dt"}.take(6).filter{cachedUrl(it)==null&&!memCached(it.key)}
  if(targets.isEmpty())return
  scope.launch{delay(800)
   if(gen!=playGen.get()||loading)return@launch
   LxEngine.cancelBackgroundRaces()
   val token=LxEngine.currentToken() // 捕获不递增,点歌时前台令牌递增+取消后台统一让路
   for(s in targets){
    if(gen!=playGen.get()||loading)return@launch
    if(cachedUrl(s)!=null)continue
    runCatching{val u=LxEngine.resolveUrl(c,s,Store.getStr(c,"quality","320k"),prefetch=true,fast=true,token=token)
     putUrl(s,u)}}}}
 /** 队列页点歌:保留电台续拉(旧版走playList无refill,点一次队列无限续播就丢了,播到尾绕回第一首) */
 fun playAt(i:Int){if(i !in queue.indices||i==index)return
  invalidateChangeBatch() // 队列点歌开播:作废换批迟到批,不把刚点的歌整批顶掉(index打回0)
  val target=queue[i]
  if(lastSkippedSong?.key==target.key&&System.currentTimeMillis()-lastSkippedAt<60000){
   pendingSkipJob?.cancel();pendingSkipSong=null
   appCtx?.let{c->scope.launch{Brain.undoEarlySkip(c,target)}}}
  recordManualSkip()
  shuffleHistory.add(index);index=i;predeterminedShuffle=-1;persistQueue();playCurrent();ensureRefill()}
 private fun unplayedIndices():List<Int>{synchronized(playedIdx){return queue.indices.filter{it !in playedIdx}}}
 private fun unplayedCount()=unplayedIndices().size
 /** 补满当前批:只补到20/30首为止,绝不追加成长列表;与本次电台历史去重。须在主线程调 */
 private fun appendNew(more:List<Song>):Int{
  if(queue.size>=batchTarget())return 0
  val add=more.filter{it.key !in radioHistoryKeys&&Reco.workKey(it) !in radioHistoryNames}
   .distinctBy{Reco.workKey(it)}
   .take(batchTarget()-queue.size)
  if(add.isNotEmpty()){queue=queue+add;radioRemember(add)
   VariantStore.extendBatch(ctx(),add)};return add.size} // 补入歌记入本批硬排除,下一批零重合含补入歌
 /** 后台补满当前批到20/30首:provider每调一次换一批/翻一页,连拉到够批或连续3批无新歌为止。IO协程里调 */
 private suspend fun fillCurrentBatch(provider:()->Reco.Result):Int{
  var total=0;var zero=0;var tries=0
  while(refillProvider===provider&&tries<10&&zero<3){
   val size=withContext(Dispatchers.Main){queue.size};if(size>=batchTarget())break
   tries++;val res=runCatching{provider()}.getOrNull();val more=res?.songs.orEmpty();if(res!=null){queueReasons=queueReasons+res.reasons;queueCats=queueCats+res.categories;queueSlots=queueSlots+res.slots}
   if(more.isEmpty())break
   var added=0;withContext(Dispatchers.Main){if(refillProvider===provider)added=appendNew(more)}
   total+=added;if(added==0)zero++ else zero=0}
  return total}
 /** 预拉下一批(隐藏不上屏,分类20/模式30):与本次电台全部历史去重,新批绝不含已显示/已播旧歌。IO协程里调 */
 private suspend fun collectNextBatch(provider:()->Reco.Result):Int{
  if(nextBatch.size>=batchTarget())return nextBatch.size
  val gen=radioGen;val acc=nextBatch.toMutableList();var zero=0;var tries=0
  while(refillProvider===provider&&radioGen==gen&&acc.size<batchTarget()&&tries<4&&zero<3){
   tries++;val res=runCatching{provider()}.getOrNull();val more=res?.songs.orEmpty();if(res!=null){queueReasons=queueReasons+res.reasons;queueCats=queueCats+res.categories;queueSlots=queueSlots+res.slots}
   if(more.isEmpty())break
   val accKeys=acc.map{it.key}.toHashSet();val accNames=acc.map{Reco.workKey(it)}.toHashSet()
   val add=more.filter{it.key !in radioHistoryKeys&&it.key !in accKeys&&Reco.workKey(it) !in radioHistoryNames&&Reco.workKey(it) !in accNames}
    .distinctBy{Reco.workKey(it)}
    .take(batchTarget()-acc.size)
   if(add.isEmpty())zero++ else{zero=0;acc+=add}}
  if(acc.isEmpty()&&refillProvider===provider&&radioGen==gen){
   // provider连拉全是已播历史歌(成品池重复)续不上:紧急新歌源补一批真新歌
   val fresh=freshCandidates().take(batchTarget())
   if(fresh.isNotEmpty()){acc+=fresh;Stage.log(ctx(),"next batch emergency fresh n=${fresh.size}")}}
  if(refillProvider===provider&&radioGen==gen&&acc.isNotEmpty()){nextBatch=acc;radioRemember(nextBatch)
   // 预备批首2首预解析:换一批点下即命中地址缓存秒出声
   val ptoken=LxEngine.currentToken()
   nextBatch.take(2).forEach{song->if(cachedUrl(song)==null)scope.launch{
    runCatching{putUrl(song,LxEngine.resolveUrl(ctx(),song,quality(),
     prefetch=true,fast=true,token=ptoken))}}}}
  return if(radioGen==gen)nextBatch.size else 0}
 private fun downRemaining()=maxOf(0,queue.size-1-index)
 /** 当前批不足20/30先补满;首曲播稳后后台备下一批整批,播完直接换不空窗 */
 private var refillDeferJob:Job?=null
 private fun ensureRefill(){
  val provider=refillProvider?:return
  if(refilling||System.currentTimeMillis()-refillFailAt<5000)return
  val needFill=queue.size<batchTarget()
  val needNext=nextBatch.size<batchTarget()
  if(!needFill&&!needNext)return
  // 首曲播稳才备下一批:加载中不抢首歌解析/缓冲,READY后ensureRefill再备;
  // 队列快见底(剩<=2)不延后,防播完空窗。换一批手动点走changeBatch直备。
  if(loading&&downRemaining()>2){
   if(refillDeferJob?.isActive!=true)refillDeferJob=scope.launch{delay(3000)
    withContext(Dispatchers.Main){ensureRefill()}}
   return}
  if(nextBatch.isEmpty()&&radio)prepareLocalNextBatch() // 本地备批毫秒级,不等网络
  refilling=true;scope.launch{try{
   if(needFill)fillCurrentBatch(provider)
   if(nextBatch.size<batchTarget())collectNextBatch(provider)
   val done=withContext(Dispatchers.Main){
    nextBatch.size>=batchTarget()||queue.size>=batchTarget()}
   if(!done)refillFailAt=System.currentTimeMillis() // 没补满/没拉满先冷却,下一首起播再续拉,不连环打源
  }finally{refilling=false}}}
 /** 当前批播完整批换新批:旧批整批下屏,新批从第1首往下播,绝不绕回旧批第一首。须在主线程调 */
 private fun switchToNextBatch():Boolean{
  if(nextBatch.isEmpty())return false
  queue=nextBatch.take(batchTarget());nextBatch=emptyList();radioGen++;invalidateChangeBatch();index=0
  VariantStore.noteBatch(ctx(),queue)
  playedIdx.clear();playedOrder.clear();shuffleHistory.clear();predeterminedShuffle=-1;error=""
  playCurrent();ensureRefill();return true}
 private class SlowCut:Exception("首歌解析慢,2.5秒慢切备选")
 private fun advanceAfterSlowCut(gen:Int):Boolean{
  if(gen!=playGen.get()||isLive(current))return false
  Stage.log(ctx(),"slow-cut ${current?.name} no-fail-no-cooldown")
  error="";ensureRefill()
  if(radio){if(index+1<queue.size){index++;predeterminedShuffle=-1;playCurrent()}else next();return true}
  if(index+1<queue.size){index++;playCurrent();return true}
  return false}
 // 解析/播放失败自动跳下一首(电台/列表都适用):一首坏源不再卡死切不出来,连跳上限10防死循环
 private fun skipFailed(gen:Int,msg:String):Boolean{
  if(isLive(current))return false // 直播台慢/失败不淘汰跳台,停在本台等用户或切备用线路
  if(gen!=playGen.get()||consecutiveFails>=10||(queue.size<=1&&!radio))return false
  consecutiveFails++;current?.let{s->scope.launch{Brain.recordError(ctx(),s);GoldPool.markFailed(ctx(),s)}}
  Stage.log(ctx(),"skip failed #$consecutiveFails $msg")
  // 最大跳3首后直接fallback:插入相似分类金池热歌,不再连跳烧时间
  if(radio&&consecutiveFails>=3){
   // 兜底插入同样零重合(0.3.316二次回炉):除当前队列外,电台全部历史
   // (含已备下一批)+上一批(fallbackSongs内硬排除)都不许进,按workKey判
   // (同歌不同音源也算重复),不再只按key滤当前队列。
   val fb=GoldPool.fallbackSongs(ctx(),radioCategory,10,
    exclude=synchronized(radioHistoryNames){radioHistoryNames.toSet()}+
     queue.map{Reco.workKey(it)}.toSet())
    .filter{f->queue.none{Reco.workKey(it)==Reco.workKey(f)}}
   if(fb.isNotEmpty()){queue=queue.toMutableList().apply{addAll(index+1,fb)}
    radioRemember(fb);VariantStore.extendBatch(ctx(),fb) // 兜底插入歌已上屏,同样记历史+本批硬排除
    consecutiveFails=0;Stage.log(ctx(),"skip3 fallback insert ${fb.size}")}}
  error="";ensureRefill() // 静默换线/跳歌自动出歌,不弹提示
  if(radio){ // 电台失败也只往下:下一首在队内就播下一首,到队尾走next()拉新歌,绝不回头选列表旧歌
   if(index+1<queue.size){index++;predeterminedShuffle=-1;playCurrent()}else next()
   return true}
  val cand=unplayedIndices().filter{it!=index}
  if(mode==PlayMode.SHUFFLE&&cand.isEmpty()){next();return true}
  index=if(mode==PlayMode.SHUFFLE)cand.random() else if(index+1<queue.size)index+1 else 0
  predeterminedShuffle=-1;playCurrent();return true}
 /** 电台多线路竞速:全部线路并行探活,先通先播(慢台等满8秒不淘汰);
  * 全探不通也回首选线路交给Exo长超时再试,绝不因探活失败判台死。
  * 单线路台不探活直连Exo,不白等一轮。IO线程调。 */
 private fun raceLiveLines(song:Song):String{
  val allLines=RadioStations.lines(song.name,ctx())
   .ifEmpty{listOfNotNull(cachedUrl(song))}.distinct()
  // 清死线只清备线:备线探活失败两次记死并排除,主线与台名永不删
  val lines=allLines.filterIndexed{i,u->i==0||
   Store.getStr(ctx(),"deadline_"+Net.md5(u).take(12),"0").toIntOrNull()?.let{it<2}!=false}
   .ifEmpty{allLines}
  if(lines.isEmpty())throw IllegalStateException("电台台单里没找到该台线路")
  liveLines=lines;liveLineIdx=0
  if(lines.size==1)return lines[0]
  val pool=java.util.concurrent.Executors.newFixedThreadPool(lines.size){r->
    Thread(r,"live-race").apply{isDaemon=true}}
  val cs=java.util.concurrent.ExecutorCompletionService<Pair<Int,Boolean>>(pool)
  lines.forEachIndexed{i,u->cs.submit(java.util.concurrent.Callable{i to Net.probeLive(u,8000)})}
  val deadline=System.currentTimeMillis()+8000;var done=0
  while(done<lines.size){
   val wait=deadline-System.currentTimeMillis();if(wait<=0)break
   val f=cs.poll(wait,java.util.concurrent.TimeUnit.MILLISECONDS)?:break
   done++;val (i,ok)=runCatching{f.get()}.getOrNull()?:continue
   if(!ok&&i>0){val k="deadline_"+Net.md5(lines[i]).take(12)
    Store.putStr(ctx(),k,((Store.getStr(ctx(),k,"0").toIntOrNull()?:0)+1).toString())}
   if(ok){liveLineIdx=i;pool.shutdown()
    Stage.log(ctx(),"live race win line=$i/${lines.size} ${song.name}")
    return lines[i]}}
  pool.shutdown()
  Stage.log(ctx(),"live race none ok, fallback first line ${song.name}")
  return lines[0]}
 /** 卡住/出错切本台下一条备用线路;没有备用返回false(停在本台报错,不跳台)。主线程调。 */
 private fun tryNextLiveLine(song:Song,gen:Int,reason:String):Boolean{
  if(!isLive(song)||gen!=playGen.get())return false
  if(liveLineIdx+1>=liveLines.size){
   // 无备用线路(单线台):同线退避重试2/4/8秒共3次再报错,间歇断连不直接判死
   if(liveRetry>=3||liveLines.isEmpty())return false
   liveRetry++;val u=liveLines[liveLineIdx];val waitMs=2000L shl (liveRetry-1)
   Stage.log(ctx(),"live same-line retry #$liveRetry wait=${waitMs}ms $reason ${song.name}")
   loading=true;error="";exoFellBackGen=-1;exoReadyGen=-1
   liveRetryJob?.cancel();liveRetryJob=scope.launch{delay(waitMs)
    withContext(Dispatchers.Main){if(gen==playGen.get()&&current?.key==song.key){
     watchdogJob?.cancel();watchdogJob=scope.launch{delay(30000)
      withContext(Dispatchers.Main){if(gen==playGen.get()&&loading&&
       !tryNextLiveLine(song,gen,"同线重试30秒未出声")){loading=false;error="电台连接超时,请重试或换台"}}}
     startMedia(u,song,gen)}}}
   return true}
  liveLineIdx++;val u=liveLines[liveLineIdx]
  Stage.log(ctx(),"live switch line=$liveLineIdx/${liveLines.size} $reason ${song.name}")
  loading=true;error="";exoFellBackGen=-1;exoReadyGen=-1
  watchdogJob?.cancel();watchdogJob=scope.launch{delay(30000)
   withContext(Dispatchers.Main){if(gen==playGen.get()&&loading&&
    !tryNextLiveLine(song,gen,"备用线路30秒未出声")){
    loading=false;error="电台连接超时,请重试或换台"}}}
  startMedia(u,song,gen);return true}
 fun playCurrent(){
  val song=current?:return;val c=ctx();val gen=playGen.incrementAndGet()
  playedIdx.add(index);if(playedOrder.lastOrNull()!=index)playedOrder.add(index);if(predeterminedShuffle==index)predeterminedShuffle=-1;ensureRefill() // 每首起播都查缓冲,主页电台不管列表/随机模式都无限续拉
  val token=LxEngine.newResolveToken() // 旧解析/预取立即自弃,不堵JS队列
  playJob?.cancel();prefetchJob?.cancel()
  watchdogJob?.cancel();watchdogJob=scope.launch{delay(if(isLive(song))30000 else 12000)
   if(gen==playGen.get()&&loading){
    if(isLive(song)){Stage.log(c,"live watchdog loading>30s switch line")
     withContext(Dispatchers.Main){if(gen==playGen.get()&&loading&&
      !tryNextLiveLine(song,gen,"起播30秒未出声")){loading=false;error="电台连接超时,请重试或换台"}}}
    else{Stage.log(c,"watchdog loading>12s skip")
     withContext(Dispatchers.Main){if(gen==playGen.get()&&loading&&!skipFailed(gen,"加载超时")){loading=false;error="加载超时,请切下一首"}}}}}
  runCatching{exo?.pause()};runCatching{if(mp?.isPlaying==true)mp?.pause()} // 切歌立即停旧歌:新歌解析再慢也不让旧歌继续播冒充没切
  loading=true;error="";lyricText=MusicApi.lyricCached(song)?:"";position=0;duration=0; // 歌词内存命中立马呈现,不清屏等网络
  playing=false;pendingLabel="";currentStartedAt=System.currentTimeMillis();currentListenedMs=0;lastTickAt=0;listenFlushMs=0
  scope.launch{Brain.recordStart(c,song,radioModeName,queueCats[song.key]?:radioCategory,queueSlots[song.key]?:"")}
  Stage.log(c,"tap ${song.source} ${song.name}")
  // 歌词内存未命中才并行取（平台多源，不占 QuickJS 队列），不等起播才显示
  if(isLive(song)){LxEngine.cancelBackgroundRaces();lyricText=""} // 播电台停后台预解析,不抢直播带宽;直播无歌词不取
  if(lyricText.isEmpty()&&!isLive(song))scope.launch{delay(3000);if(gen!=playGen.get())return@launch // 先让音频起播,歌词跨源搜索不抢首缓冲带宽(0.3.290竞速+补批+歌词三路齐发)
   val ly=runCatching{MusicApi.lyric(song)}.getOrDefault("")
   withContext(Dispatchers.Main){if(gen==playGen.get()&&current?.key==song.key)lyricText=ly}}
  playJob=scope.launch{
   try{
    val mem=synchronized(memCache){memCache[song.key]}
    if(mem!=null){Stage.log(c,"mem hit ${mem.size}")
     if(gen==playGen.get())withContext(Dispatchers.Main){if(gen==playGen.get())startMedia("mem://${song.key}",song,gen)}
     Store.addHeard(c,song);Brain.onPlay(c,song);prefetchNext(gen);return@launch}
    val local=Store.downloadFile(c,song);val rawLocalUri=Store.downloadUri(c,song)
    val localUri=if(rawLocalUri.isNotEmpty()&&Store.canReadDownload(c,rawLocalUri))rawLocalUri
     else{if(rawLocalUri.isNotEmpty())Store.clearDownloadUri(c,song);""}
    val disk=DiskCache.audioFile(song) // 音频磁盘缓存命中:回切/重播秒播不解析不走网
    // 暂定首歌预解析已在选歌期间并行跑:直接等它的结果(重叠),不等到才从零解析
    val provisional=provisionalJobs.remove(song.key)
    val url=if(isLive(song))raceLiveLines(song) // 电台专属:直读台单多线路竞速,不进歌曲9秒竞速/跨平台/探活淘汰
     else if(localUri.isNotEmpty())localUri else if(local.exists()&&local.length()>10000)local.absolutePath
     else if(disk!=null)disk.absolutePath
     else cachedUrl(song)?:if(provisional!=null&&radio){
       // 0.3.312:首曲2.5秒未出声切备选(备选已并行预解析/预置缓存),慢线最多
       // 占首曲2.5秒,不再烧4.5/9秒;还在解析=慢不是失败,慢切不记失败不冷却,
       // 后台解析成功入缓存下次命中;已完成无结果=真失败才记账跳下一首。
       // 0.3.314:首曲总等待封顶4秒(与短帽解析对齐)。1.5秒未出且备选已缓存
       // 立即慢切;备选未就绪最多再等2.5秒到4秒封顶切备选(备选并行解析已跑
       // 约3.3秒),不再2.5+3.5叠加约6秒+备选从零解析。解析真失败(已完成无
       // 结果)不等满,下面立即抛错毫秒切下一首。慢切不记失败不冷却。
       var awaited=runCatching{withTimeoutOrNull(1500){provisional.await()}}.getOrNull()
       if(awaited==null&&provisional.isActive){
        val backupReady=queue.drop(index+1).take(3).any{s->cachedUrl(s)!=null}
        if(!backupReady)awaited=runCatching{withTimeoutOrNull(2500){provisional.await()}}.getOrNull()}
       awaited?:if(provisional.isActive)throw SlowCut()
        else throw IllegalStateException("首歌解析失败,跳下一首")}
      else provisional?.let{runCatching{
       withTimeoutOrNull(9000){it.await()}}.getOrNull()}
      ?:LxEngine.resolveUrl(c,song,quality(),fast=true,token=token).also{putUrl(song,it)} // 切歌一律9秒预算快速失败,不再20秒一直加载
    Stage.log(c,"resolved gen=$gen")
    if(gen!=playGen.get())return@launch
    withContext(Dispatchers.Main){if(gen==playGen.get())startMedia(url,song,gen)}
    Store.addHeard(c,song);Brain.onPlay(c,song)
    if(url.startsWith("http")&&song.source!="dt"){memJob?.cancel();memJob=scope.launch{
     // 起播稳了再落磁盘缓存+预备备用地址:不抢首缓冲;切歌立即放弃
     delay(12000);if(gen!=playGen.get()||!playing)return@launch
     launch{runCatching{LxEngine.resolveBackup(c,song,quality())}}
     if(DiskCache.audioFile(song)==null)runCatching{
      val b=Net.bytesMulti(url,max=24*1024*1024){gen==playGen.get()}
      if(b.size>100000){DiskCache.putAudio(song,b);memPut(song.key,b)}}}}
    prefetchNext(gen)
   }catch(e:SlowCut){if(gen==playGen.get())withContext(Dispatchers.Main){
     if(gen==playGen.get()&&!advanceAfterSlowCut(gen)){loading=false;error="加载慢，请切下一首"}}}
   catch(e:Throwable){if((e.message?:"").contains("旧解析取消"))return@launch
    Stage.log(c,"play fail ${(e.message?:"").take(500)}")
    if(gen==playGen.get()&&skipFailed(gen,e.message?:""))return@launch
    if(gen==playGen.get())withContext(Dispatchers.Main){loading=false;playing=false
     // 界面只显短句，完整报错进 stage.log（关于页可看），不再大段红字盖播放页
     val m=LxEngine.userErr(e.message);error=if(m.length>90)m.take(90)+"…" else m}}
  }}
 private fun nextIndexPreview():Int{
  if(queue.isEmpty())return -1
  if(radio)return if(index+1<queue.size)index+1 else -1 // 电台只往下:下一首=紧挨着的下一首(新批已洗牌追加队尾);到队尾返回-1拉新歌,不随机选列表里的歌
  if(mode!=PlayMode.SHUFFLE)return if(index+1<queue.size)index+1 else 0
  if(predeterminedShuffle in queue.indices&&predeterminedShuffle !in playedIdx)return predeterminedShuffle
  var cand=unplayedIndices().filter{it!=index}
  if(cand.isEmpty()){playedIdx.clear();playedIdx.add(index) // 普通列表随机:全播完才重新洗牌一轮
   cand=queue.indices.filter{it!=index}}
  predeterminedShuffle=cand.randomOrNull()?:-1
  return predeterminedShuffle}
 private var lastPlayStartAt=0L;private var fastCut=false
 private fun prefetchNext(gen:Int){
  if(isLive(current))return // 播电台停后台预解析/封面/歌词,带宽全给直播流
  // 滚动预解析窗口后5前2(第2次):并发3,顺序+1..+5/-1/-2,地址进统一缓存;
  // 临过期(>=10分钟)刷新;快切(<10秒一首)收缩只保+1,停稳恢复窗口。
  val now=System.currentTimeMillis()
  fastCut=lastPlayStartAt>0&&now-lastPlayStartAt<10000;lastPlayStartAt=now
  val first=nextIndexPreview()
  scope.launch{delay(1500)
   val ts=if(first<0)emptyList() else listOfNotNull(queue.getOrNull(first),queue.getOrNull(first+1))
    .filter{it.source!="dt"}.distinctBy{it.key}
   ts.forEach{s->launch{runCatching{prefetchCoverMemory(s)}}
    launch{if(MusicApi.lyricCached(s)==null)runCatching{MusicApi.lyric(s)}}}}
  prefetchJob?.cancel();prefetchJob=scope.launch{
   var waited=0L
   while(gen==playGen.get()&&(loading||!playing)&&waited<8000){delay(250);waited+=250}
   if(gen!=playGen.get()||loading||!playing)return@launch
   delay(800);if(gen!=playGen.get()||loading||!playing)return@launch
   LxEngine.cancelBackgroundRaces()
   val ptoken=LxEngine.currentToken()
   val offsets=if(fastCut)listOf(1) else listOf(1,2,3,4,5,-1,-2)
   val targets=offsets.mapNotNull{off->
     if(off==1&&first>=0)queue.getOrNull(first) else queue.getOrNull(index+off)}
    .distinctBy{it.key}.filter{it.key!=current?.key&&it.source!="dt"}
   val sem=java.util.concurrent.Semaphore(3) // 并发2-3定版取3
   val jobs=targets.map{next->launch(Dispatchers.IO){
    sem.acquire();try{
     if(gen!=playGen.get())return@launch
     val age=UrlCache.ageMs(next,quality())
     if(age<10*60*1000L)return@launch // 窗口内新鲜地址不重复解析
     if(age!=Long.MAX_VALUE)invalidateUrl(next) // 临过期刷新,播到时不失效
     if(memCached(next.key)||DiskCache.audioFile(next)!=null)return@launch
     runCatching{putUrl(next,LxEngine.resolveUrl(ctx(),next,quality(),
      prefetch=true,fast=true,token=ptoken))}
    }finally{sem.release()}}}
   jobs.forEach{it.join()}}}
 private fun startMedia(url:String,song:Song,gen:Int){
  lastUrl=url;Stage.log(ctx(),"startExo dsp=${effect.name}")
  try{startExo(url,song,gen)}catch(e:Throwable){Stage.log(ctx(),"exo fail ${e.message}")
   try{startMediaPlayer(url,song,gen)}catch(e2:Throwable){loading=false;playing=false;error="播放失败：${LxEngine.userErr(e2.message)}"}}}
 private fun releaseExo(){val old=exo;exo=null;runCatching{old?.stop()};runCatching{old?.release()}}
 private var exoGen=-1;private var exoSong:Song?=null
 private fun startExo(url:String,song:Song,gen:Int){
  // 复用同一个ExoPlayer:旧版每首release+新建渲染器/DSP链,切歌白付数百毫秒且易抖;
  // 只有歌曲<->电台切换时重建(缓冲档不同),同类连播不重建。
  releaseFx();releasePlayer();engineName="ExoPlayer+DSP"
  // 缓冲分档(总表15):跨境revma/streamtheworld实时配速起播1500/重缓冲5000抗卡;
  // 国内HLS蜻蜓/CNR起播500/重缓冲3000速度优先;其它直播800/4000;歌曲250/600不变
  val tier=when{
   !isLive(song)->"song"
   url.contains("revma.com")||url.contains("streamtheworld.com")->"live-cross"
   url.contains(".m3u8",true)->"live-hls"
   else->"live-other"}
  if(exo!=null&&(exoIsLive!=isLive(song)||exoTier!=tier))releaseExo()
  exoIsLive=isLive(song);exoTier=tier
  val c=ctx();exoGen=gen;exoSong=song
  val player=exo?:run{
   val renderers=object:DefaultRenderersFactory(c){
    override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink=
     DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(dsp)).build()}
   val loadControl=DefaultLoadControl.Builder()
     .setBufferDurationsMs(if(exoIsLive)30000 else 15000,if(exoIsLive)60000 else 30000,
      when(tier){"live-cross"->1500;"live-hls"->500;"live-other"->800;else->250},
      when(tier){"live-cross"->5000;"live-hls"->3000;"live-other"->4000;else->600}).build()
     // 歌曲:小缓冲先出声后台补满(不变);电台:大缓冲抗抖,断续重缓冲等3秒不频繁卡
   ExoPlayer.Builder(c,renderers).setLoadControl(loadControl).build().also{pl->
    pl.addListener(object:androidx.media3.common.Player.Listener{
     override fun onPlaybackStateChanged(state:Int){
      val g=exoGen;if(g!=playGen.get())return
      if(state==androidx.media3.common.Player.STATE_READY){loading=false;consecutiveFails=0;liveRetry=0;ensureRefill()
       exoReadyGen=g;stallJob?.cancel()
       duration=maxOf(0,pl.duration);Stage.log(c,"exo ready dur=$duration")
       runCatching{PlaybackService.start(c)}}
      if(state==androidx.media3.common.Player.STATE_BUFFERING&&isLive(exoSong)&&exoReadyGen==g){
       // 电台播中卡住:持续缓冲15秒自动切本台备用线路,不跳台不淘汰
       stallJob?.cancel();stallJob=scope.launch{delay(15000)
        withContext(Dispatchers.Main){
         if(g==playGen.get()&&pl.playWhenReady&&
          pl.playbackState==androidx.media3.common.Player.STATE_BUFFERING)
          exoSong?.let{s0->if(!tryNextLiveLine(s0,g,"播中卡住15秒")){
           loading=false;error="电台信号中断,请重试或换台"}}}}}
      if(state==androidx.media3.common.Player.STATE_ENDED){
       val s0=exoSong
       if(isLive(s0)){if(s0==null||!tryNextLiveLine(s0,g,"直播流结束")){
        loading=false;playing=false;error="电台信号中断,请重试或换台"}}
       else next(auto=true)}}
     override fun onIsPlayingChanged(isPlaying:Boolean){if(exoGen==playGen.get())playing=isPlaying}
     override fun onPlayerError(e:PlaybackException){
      val g=exoGen;val s0=exoSong?:return;if(g!=playGen.get())return
      Stage.log(c,"exo error ${e.errorCodeName} ${e.message}")
      if(tryNextLiveLine(s0,g,"exo ${e.errorCodeName}"))return // 电台先切备用线路
      if(reResolve(s0,g))return
      if(exoFellBackGen!=g){exoFellBackGen=g;engineName="MediaPlayer"
       runCatching{startMediaPlayer(lastUrl,s0,g)}}
      else if(!skipFailed(g,"exo ${e.errorCodeName}")){loading=false;playing=false;error="播放器错误 ${e.errorCodeName}"}}})}}
  exo=player;runCatching{player.stop()};runCatching{player.clearMediaItems()}
  if(url.startsWith("mem://")){
   val bytes=synchronized(memCache){memCache[song.key]}
   if(bytes!=null)player.setMediaSource(ProgressiveMediaSource.Factory(
    DataSource.Factory{ByteArrayDataSource(bytes)}).createMediaSource(MediaItem.fromUri(url)))
   else player.setMediaItem(MediaItem.fromUri(url))}
  else if(url.startsWith("http")){
   val ds=DefaultHttpDataSource.Factory()
    .setConnectTimeoutMs(if(isLive(song))15000 else 4000) // 电台慢台等15秒连接,歌曲4秒不变
    .setReadTimeoutMs(if(isLive(song))20000 else 8000) // 电台读超时20秒,歌曲8秒不变
    .setUserAgent(if(isLive(song)||url.contains("revma.com")||url.contains("streamtheworld.com"))"Lavf/60.16.100" else "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36") // 电台隔离:StreamTheWorld对浏览器UA 32KB断流,歌曲UA不变
    .setAllowCrossProtocolRedirects(true)
   // 电台直播多为m3u8(HLS),渐进式源播不了;按地址识别走HLS源,普通歌曲不变
   // 全串含.m3u8即HLS(Hit FM代理地址.m3u8在?后,只看?前误判渐进源必失败)+显式M3U8 mime
   if(url.contains(".m3u8",true))
    player.setMediaSource(androidx.media3.exoplayer.hls.HlsMediaSource.Factory(ds)
     .createMediaSource(MediaItem.Builder().setUri(url)
      .setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8).build()))
   else player.setMediaSource(ProgressiveMediaSource.Factory(ds).createMediaSource(MediaItem.fromUri(url)))}
  else player.setMediaItem(MediaItem.fromUri(
   if(url.startsWith("content://")||url.startsWith("file://"))android.net.Uri.parse(url)
   else android.net.Uri.fromFile(File(url))))
  runCatching{player.trackSelectionParameters=player.trackSelectionParameters.buildUpon()
    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,isLive(song)).build()} // 电台禁视频轨(澳门TDM带1080p视频/FM99.5小视频),歌曲恢复
  player.prepare();if(resumePosMs>3000&&!isLive(song)){player.seekTo(resumePosMs);position=resumePosMs};resumePosMs=0;player.playWhenReady=true;startTicker()}
 private fun releasePlayer(){
  val old=mp;mp=null
  if(old!=null)runCatching{old.setOnPreparedListener(null);old.setOnCompletionListener(null);old.setOnErrorListener(null)}
  runCatching{old?.stop()};runCatching{old?.reset()};runCatching{old?.release()}}
 private fun startMediaPlayer(url:String,song:Song,gen:Int){
  releaseFx();releasePlayer();releaseExo();engineName="MediaPlayer"
  val player=MediaPlayer()
  player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
  if(url.startsWith("http"))player.setDataSource(ctx(),android.net.Uri.parse(url),
   mapOf("User-Agent" to if(isLive(song)||url.contains("revma.com")||url.contains("streamtheworld.com"))"Lavf/60.16.100" else "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"))
  else if(url.startsWith("content://")||url.startsWith("file://"))player.setDataSource(ctx(),android.net.Uri.parse(url))
  else if(url.startsWith("mem://"))throw IllegalStateException("内存缓存播放失败")
  else player.setDataSource(url)
  player.setOnPreparedListener{
   if(gen!=playGen.get())return@setOnPreparedListener
   try{loading=false;consecutiveFails=0;ensureRefill();duration=maxOf(0,it.duration).toLong();if(resumePosMs>3000&&!isLive(song)){it.seekTo(resumePosMs.toInt());position=resumePosMs};resumePosMs=0;it.start();playing=true
    Stage.log(ctx(),"prepared playing dur=$duration");applyFx()}catch(e:Throwable){error="起播失败：${LxEngine.userErr(e.message)}"}
   // 前台服务只在真正起播后启动一次，避免未起播先 startForegroundService 被系统杀（无日志闪退）
   runCatching{PlaybackService.start(ctx())}}
  player.setOnCompletionListener{if(gen==playGen.get()){
   // 直播流断流时MediaPlayer常回调完成而非错误:电台绝不next跳台,先切备用线路,无备用停本台报错
   if(isLive(song)){if(!tryNextLiveLine(song,gen,"mp直播流结束")){
     loading=false;playing=false;error="电台信号中断,请重试或换台"
     Stage.log(ctx(),"mp live ended, stay ${song.name}")}}
   else next(auto=true)}}
  player.setOnErrorListener{_,what,extra->if(gen==playGen.get()&&!tryNextLiveLine(song,gen,"mp $what/$extra")&&!reResolve(song,gen)&&!skipFailed(gen,"mp $what/$extra")){loading=false;playing=false;error=if(isLive(song))"电台信号中断,请重试或换台" else "播放器错误 $what/$extra";Stage.log(ctx(),"mp error $what/$extra")};true}
  mp=player;Stage.log(ctx(),"prepareAsync");player.prepareAsync()
  startTicker()}
 private var ticker:Job?=null
 private fun startTicker(){ticker?.cancel();ticker=scope.launch{while(true){delay(if(playing||loading)500 else 2000)
  val nowT=System.currentTimeMillis()
  if(playing&&lastTickAt>0){val delta=(nowT-lastTickAt).coerceIn(0,1500);currentListenedMs+=delta;listenFlushMs+=delta
   if(listenFlushMs>=5000){val s0=current;val ms=listenFlushMs;listenFlushMs=0
    if(s0!=null)appCtx?.let{c->Store.putStr(c,"saved_pos",position.toString());launch{Brain.addListen(c,s0,ms)}}}}
  lastTickAt=nowT
  withContext(Dispatchers.Main){runCatching{
   val e=exo
   if(e!=null){position=maxOf(0,e.currentPosition);duration=maxOf(0,e.duration);playing=e.isPlaying}
   else{position=maxOf(0,mp?.currentPosition?:0).toLong();duration=maxOf(0,mp?.duration?:0).toLong()
    playing=mp?.isPlaying==true}}}}}}
 fun toggle(){try{toggleInner()}catch(e:Throwable){error="操作失败：${e.message}"}}
 private fun toggleInner(){if(exo==null&&mp==null&&current!=null){resumePosMs=position;playCurrent();return};val e=exo
  if(e!=null){if(e.isPlaying){e.pause();playing=false}else{e.play();playing=true}}
  else{val p=mp?:return;if(p.isPlaying){p.pause();playing=false}else{p.start();playing=true}}
  appCtx?.let{PlaybackService.refresh(it)}}
 fun seekTo(ms:Long){runCatching{exo?.seekTo(ms)};runCatching{mp?.seekTo(ms.toInt())};position=ms}
 fun cycleMode():PlayMode{
  mode=PlayMode.values()[(mode.ordinal+1)%PlayMode.values().size]
  shuffleHistory.clear();predeterminedShuffle=-1
  appCtx?.let{Store.putStr(it,"playmode",mode.name)}
  if(current!=null)prefetchNext(playGen.get()) // 换模式后预解析目标与实际下一首重新对齐,秒切不落空
  return mode}
 private fun flushListen(){val s0=current?:return;val ms=listenFlushMs;listenFlushMs=0
  if(ms>0)appCtx?.let{c->scope.launch{Brain.addListen(c,s0,ms)}}}
 private fun recordManualSkip(){
  val s0=current?:return;val c=appCtx?:return;flushListen()
  val listened=maxOf(currentListenedMs,position)
  val kind=Reco.classifySkip(listened,duration,recentManualSkips)
  lastSkippedSong=s0;lastSkippedAt=System.currentTimeMillis()
  when(kind){
   "ignore"->{}
   "trial"->{pendingSkipJob?.cancel();pendingSkipSong=null;recentManualSkips.clear()
    scope.launch{Brain.recordExposure(c,s0,radioModeName,queueCats[s0.key]?:radioCategory)}}
   "complete"->{recentManualSkips.clear();scope.launch{Brain.onComplete(c,s0);Brain.recordComplete(c,s0,radioModeName,queueCats[s0.key]?:radioCategory)}}
   "early"->{recentManualSkips+=listened;if(recentManualSkips.size>5)recentManualSkips.removeAt(0)
    // 延迟45秒落账：期间形成试听找歌或切回可撤销，防误跳污染
    pendingSkipJob?.cancel();pendingSkipSong=s0
    pendingSkipJob=scope.launch{delay(45000)
     if(pendingSkipSong?.key==s0.key){Brain.recordEarlySkip(c,s0,radioModeName,queueCats[s0.key]?:radioCategory);pendingSkipSong=null}}}
   else->{recentManualSkips.clear()
    val ratio=if(duration>0)listened.toDouble()/duration else 0.0
    if(listened>60000)scope.launch{Brain.clearEarly(c,s0)}
    scope.launch{Brain.recordLateSkip(c,s0,radioModeName,queueCats[s0.key]?:radioCategory,ratio)}}}}
 fun next(auto:Boolean=false){
  if(queue.isEmpty())return
  if(isLive(current)&&auto)return // 电台断流走切备用线路,不进歌曲续批
  // 手动下一首(含队尾系统推进调next())作废换批迟到批;自然播完auto=true
  // 不作废——用户没改主意,等着的换一批回来照常整批换,不静默吞掉请求。
  if(!auto)invalidateChangeBatch()
  val ctx0=appCtx
  if(auto){flushListen();current?.let{s->if(ctx0!=null)scope.launch{
   if(mode!=PlayMode.SINGLE){Brain.onComplete(ctx0,s);Brain.recordComplete(ctx0,s,radioModeName,queueCats[s.key]?:radioCategory)}}}}
  else recordManualSkip()
  // 单曲循环自动重播本首(唯一例外);手动下一首照常往下/续批
  if(mode==PlayMode.SINGLE&&auto){nextSingleReplay();return}
  // 是否播到队尾:电台/有refill只往下;随机=全部播过;列表循环=到最后一首
  val atEnd=when{
   radio||refillProvider!=null->index+1>=queue.size
   mode==PlayMode.SHUFFLE->unplayedIndices().none{it!=index}
   else->index+1>=queue.size}
  if(!atEnd){
   if(radio||refillProvider!=null){
    val n=nextIndexPreview()
    if(n>=0){shuffleHistory.add(index);index=n;predeterminedShuffle=-1;playCurrent();ensureRefill();return}}
   else if(mode==PlayMode.SHUFFLE){
    shuffleHistory.add(index);if(shuffleHistory.size>100)shuffleHistory.removeAt(0)
    index=nextIndexPreview();predeterminedShuffle=-1;playCurrent();return}
   else{index++;playCurrent();return}}
  // 队尾无限续播(0.3.315用户定版,汽水式无限不循环):所有队列播完自动续
  // 新一批新歌,绝不回旧队列第一首。预备批已备好整批秒换;没备好现场拉
  // (专属refill优先,无refill走通用组队,全历史歌走紧急新歌源),拉不到
  // 5秒重试,期间停在加载态不回旧批。
  if(switchToNextBatch())return
  runCatching{exo?.pause()};runCatching{if(mp?.isPlaying==true)mp?.pause()}
  loading=true;playing=false;error="正在拉新歌…"
  if(refillProvider==null){refillProvider=genericProvider();radio=true;radioMode=true}
  val provider=refillProvider
  Stage.log(ctx(),"queue end, refill new batch type=$queueType mode=${mode.name}")
  refillRetryJob?.cancel();refillRetryJob=scope.launch{
   while(refillProvider===provider&&provider!=null){
    val advanced=withContext(Dispatchers.Main){
     if(refillProvider===provider&&index+1<queue.size){
      index++;predeterminedShuffle=-1;error="";playCurrent();ensureRefill();true}else false}
    if(advanced)break
    if(refilling){delay(500)
     val switched=withContext(Dispatchers.Main){refillProvider===provider&&switchToNextBatch()}
     if(switched)break else continue}
    refilling=true
    try{collectNextBatch(provider)}finally{refilling=false}
    if(refillProvider!==provider)break
    val switched=withContext(Dispatchers.Main){refillProvider===provider&&switchToNextBatch()}
    if(switched)break
    delay(5000)}}}
 private fun nextSingleReplay(){
  val e=exo;val p=mp
  if(e!=null){e.seekTo(0);e.play();playing=true}
  else if(p!=null){runCatching{p.seekTo(0);p.start()};playing=true}
  else playCurrent();position=0}
 fun prev(){
  if(queue.isEmpty())return
  // 上一首真移动才作废换批迟到批;批首停本首/单首绕回自身是无操作,
  // 不静默吞掉用户等着的换一批。
  if(radio){if(index>0){invalidateChangeBatch();recordManualSkip();index--;predeterminedShuffle=-1;persistQueue();playCurrent()};return}
  recordManualSkip() // 电台不绕回本批尾/旧批,批首上一首停在本首
  if(mode==PlayMode.SHUFFLE&&shuffleHistory.isNotEmpty()){
   invalidateChangeBatch()
   index=shuffleHistory.removeAt(shuffleHistory.size-1);playCurrent();return}
  if(queue.size>1)invalidateChangeBatch()
  index=if(index-1>=0)index-1 else queue.size-1;playCurrent()}
 fun applyEffect(e:Effect){ // 选黑钻=开至臻层;切原声不清除至臻,切回音效自动恢复组合
  if(e==Effect.BLACK_DIAMOND){applyMaster(true);return}
  effect=e;DspState.effect=e
  appCtx?.let{Store.putStr(it,"effect",e.name)};applyFx()}
 /** 至臻可单独使用:原声下直接生效,与原声/音效四种组合相互切换 */
 fun applyMaster(on:Boolean):Boolean{
  masterOn=on;DspState.masterOn=on;appCtx?.let{Store.putStr(it,"masterOn",if(on)"1" else "0")};applyFx();return true}
 fun applyHeadphone(h:Headphone){headphone=h;DspState.headphone=h;appCtx?.let{Store.putStr(it,"headphone",h.name)};applyFx()}
 /** 0.3.236临时A/B:播放中即时切酒吧/极限档(DSP参数逐采样平滑,不重启不重播),持久化 */
 fun applyBassLimit(on:Boolean){bassLimit=on;DspState.bassLimit=on;appCtx?.let{Store.putStr(it,"bass_limit",if(on)"1" else "0")};applyFx()}

 // 酷我听感近似（非私有算法复刻）+ 耳机官方曲线校正（频段增益 dB，60/230/910/3.6k/14k）
 private fun gains():FloatArray{
  val base=when(effect){
   Effect.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Effect.PANORAMA_51->floatArrayOf(6f,3f,-1f,4f,7f)
   Effect.VOCAL->floatArrayOf(-4f,-1f,7f,6f,2f)
   Effect.BASS->floatArrayOf(11f,7f,0f,-1f,0f)
   Effect.HIFI->floatArrayOf(1f,0f,0f,2f,3f) // 真HiFi非染色:兜底链只微提临场空气,声场靠Virtualizer
   Effect.LIVE->floatArrayOf(4f,3f,0f,3f,4f)
   Effect.BLACK_DIAMOND->floatArrayOf(5f,2f,0f,4f,5f)}
  val hp=when(headphone){
   Headphone.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   // 兜底系统EQ只有5段:取官方10段曲线(不含Preamp)在60/230/910/3.6k/14k的响应值近似,脚本实测
   // 精确10段在Dsp.kt HeadphoneEq(ExoPlayer主链);AKG/XM5=oratory1990,
   // AirPods Pro=Rtings HMS II.3 in-ear(见Dsp.kt注释)
   Headphone.AKG->floatArrayOf(5.7f,-3.4f,-0.1f,4.5f,1.1f)
   Headphone.SONY->floatArrayOf(-3.3f,-4.1f,1.7f,-0.9f,4.4f)
   Headphone.AIRPODS->floatArrayOf(2.6f,-0.6f,1.6f,1.0f,-6.1f)}
  // 兜底链至臻全量增量(与主链同方向:低频显著/临场次之/空气收),
  // 原声下同样生效;人声基底临场收一档
  val masterInc=if(masterOn)floatArrayOf(6.9f,1.1f,0.3f,3.7f,1.65f)
   else FloatArray(5)
  val presScale=if(effect==Effect.VOCAL)0.6f else 1f
  return FloatArray(5){(base[it]+hp[it]+masterInc[it]*
   (if(it==2||it==3)presScale else 1f)).coerceIn(-12f,12f)}}
 private fun releaseFx(){listOf(eq,bass,virt,reverb,loud).forEach{runCatching{it?.release()}};eq=null;bass=null;virt=null;reverb=null;loud=null}
 fun applyFx(){
  val p=mp?:return;val session=p.audioSessionId;if(session==0)return
  val master=masterOn // 兜底链至臻全量:原声下同样生效,不绕过
  if(effect==Effect.NONE&&headphone==Headphone.NONE&&!master){releaseFx();return} // 全关不创建任何 audiofx（部分机型 native 崩溃）
  runCatching{
   if(eq==null)eq=runCatching{Equalizer(0,session)}.getOrNull()
   if(bass==null)bass=runCatching{BassBoost(0,session)}.getOrNull()
   if(virt==null)virt=runCatching{Virtualizer(0,session)}.getOrNull()
   if(reverb==null)reverb=runCatching{PresetReverb(0,session)}.getOrNull()
   if(loud==null)loud=runCatching{LoudnessEnhancer(session)}.getOrNull()
   // eq 创建失败不 return：virtualizer/bass/reverb 仍要生效（旧版整链被挡也是没感觉的原因之一）
   if(eq!=null){val g=gains();val bands=eq!!.numberOfBands.toInt()
    for(b in 0 until bands){val freq=eq!!.getCenterFreq(b.toShort())/1000
     val idx=when{freq<120->0;freq<450->1;freq<1800->2;freq<7000->3;else->4}
     eq!!.setBandLevel(b.toShort(),(g[idx]*100).toInt().coerceIn(-1500,1500).toShort())}
    eq!!.enabled=effect!=Effect.NONE||headphone!=Headphone.NONE||master}
   bass?.setStrength(maxOf(when(effect){Effect.BASS->700;Effect.PANORAMA_51->800;Effect.LIVE->500;else->0},if(master)700 else 0).toShort());bass?.enabled=effect==Effect.BASS||effect==Effect.PANORAMA_51||effect==Effect.LIVE||master
   val vs=maxOf(when(effect){Effect.PANORAMA_51->1000;Effect.LIVE->900;Effect.HIFI->600;Effect.VOCAL->300;else->0},if(master)800 else 0);virt?.setStrength(vs.toShort());virt?.enabled=vs>0
   reverb?.preset=when{effect==Effect.LIVE||effect==Effect.PANORAMA_51->PresetReverb.PRESET_LARGEHALL
    master->PresetReverb.PRESET_MEDIUMHALL;else->PresetReverb.PRESET_NONE}
   reverb?.enabled=effect==Effect.LIVE||effect==Effect.PANORAMA_51||master
   // 响度净增与主链同档:至臻开时在基底上再加,超重低音收一档
   val loudGain=when(effect){Effect.HIFI->200;Effect.PANORAMA_51->300;else->0}+
    (if(master)(if(effect==Effect.BASS)100 else 200) else 0)
   loud?.setTargetGain(loudGain);loud?.enabled=loudGain>0||effect==Effect.BASS
  }.onFailure{error="音效不可用：${it.message}"}}
 fun downloadCurrent(c:Context,onDone:(String)->Unit){
  val song=current?:return
  if(isLive(song)){onDone("直播电台不能下载");return}
  // 下载只落SAF授权目录里的Wmusic(用户定版):未授权不直写主目录/不走MediaStore,由界面先弹选择器
  if(!Store.hasDownloadDir(c)){onDone("请先选择下载文件夹：授权 Music 文件夹，App 会自动建 Wmusic，不用手动新建");return}
  scope.launch{
   try{val dir=Store.ensureDownloadDir(c) // 先确保Wmusic存在,建不了立刻中文报错,不白下载
    var url=cachedUrl(song)?:LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k")).also{putUrl(song,it)}
    val bytes=try{Net.bytesMulti(url,max=100*1024*1024)}catch(e:Throwable){invalidateUrl(song)
     url=LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k"));putUrl(song,url);Net.bytesMulti(url,max=100*1024*1024)}
    val tree=Uri.parse(Store.downloadDirUri(c))
    // 真实格式命名:文件头魔数优先,其次URL/Content-Type;识别不了不落.audio假扩展名
    val ext=Store.detectAudioExt(bytes.copyOf(minOf(16,bytes.size)),url,Net.lastContentType)
     ?:error("无法识别这首歌的音频格式，下载已取消")
    val name=Store.downloadFileName(song,ext)
    // 同歌已存在(旧.audio或其它扩展名)就改名到真实格式后截断重写,不生成"(1)"副本
    val exist=Store.childDocs(c,tree,DocumentsContract.getDocumentId(dir))
     .firstOrNull{it.third!=DocumentsContract.Document.MIME_TYPE_DIR&&
      it.second.substringBeforeLast('.')==Store.downloadBaseName(song)}
    val doc=when{
     exist==null->DocumentsContract.createDocument(c.contentResolver,dir,Store.audioMime(ext),name)
      ?:error("无法在 Wmusic 文件夹里创建文件，请重新授权下载文件夹")
     exist.second==name->DocumentsContract.buildDocumentUriUsingTree(tree,exist.first)
     else->{val oldUri=DocumentsContract.buildDocumentUriUsingTree(tree,exist.first)
      runCatching{DocumentsContract.renameDocument(c.contentResolver,oldUri,name)}.getOrNull()
       ?:run{runCatching{DocumentsContract.deleteDocument(c.contentResolver,oldUri)}
        DocumentsContract.createDocument(c.contentResolver,dir,Store.audioMime(ext),name)
         ?:error("无法在 Wmusic 文件夹里创建文件，请重新授权下载文件夹")}}}
    c.contentResolver.openOutputStream(doc,"wt")?.use{it.write(bytes)}
     ?:error("无法写入 Wmusic 文件夹，请重新授权下载文件夹")
    Store.setDownloadUri(c,song,doc.toString());Brain.recordDownload(c,song,queueCats[song.key]?:radioCategory)
    val l=Store.downloads(c);l.removeAll{it.key==song.key};l.add(0,song);Store.setDownloads(c,l)
    withContext(Dispatchers.Main){onDone("已下载到 Wmusic：${song.name}")}}
   catch(e:Throwable){Stage.log(c,"download fail ${(e.message?:"").take(300)}")
    withContext(Dispatchers.Main){onDone(when{
     (e.message?:"").contains("旧解析取消")->"下载被切歌打断，请重试下载"
     e is SecurityException->"下载文件夹授权已失效，请重新授权 Music 文件夹（首目录本身不能授权）"
     (e.message?:"").any{it in '\u4e00'..'\u9fff'}->"下载失败：${e.message}"
     else->"下载失败，请检查网络后重试"})}}}}
}

class PlaybackService:Service(){
 private var session:MediaSession?=null
 override fun onBind(i:Intent?):IBinder?=null
 override fun onCreate(){super.onCreate()
  val nm=getSystemService(NotificationManager::class.java)
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(NotificationChannel(CH,"播放",NotificationManager.IMPORTANCE_LOW))
  session=MediaSession(this,"wmusic").apply{
   setCallback(object:MediaSession.Callback(){
    override fun onPlay(){Player.toggle()};override fun onPause(){Player.toggle()}
    override fun onSkipToNext(){Player.next()};override fun onSkipToPrevious(){Player.prev()}
    override fun onSeekTo(pos:Long){Player.seekTo(pos)}})
   isActive=true}
  Stage.log(this,"service onCreate")
  val ok=runCatching{if(Build.VERSION.SDK_INT>=29)startForeground(1,buildNotification(),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(1,buildNotification())}.isSuccess
  Stage.log(this,"startForeground ok=$ok");if(!ok)stopSelf()}
 override fun onStartCommand(i:Intent?,f:Int,id:Int):Int{
  when(i?.action){"toggle"->Player.toggle();"next"->Player.next();"prev"->Player.prev()}
  runCatching{runCatching{if(Build.VERSION.SDK_INT>=29)startForeground(1,buildNotification(),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(1,buildNotification())}};updateState();return START_STICKY}
 private fun updateState(){runCatching{session?.setPlaybackState(PlaybackState.Builder()
  .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
  .setState(if(Player.playing)PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,Player.position,1f).build())
  val s=Player.current;session?.setMetadata(MediaMetadata.Builder()
   .putString(MediaMetadata.METADATA_KEY_TITLE,s?.name?:"万律归宗")
   .putString(MediaMetadata.METADATA_KEY_ARTIST,s?.singer?:"").build())}}
 private fun buildNotification():Notification{
  val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
  fun act(a:String,code:Int)=PendingIntent.getService(this,code,Intent(this,PlaybackService::class.java).setAction(a),PendingIntent.FLAG_IMMUTABLE)
  val s=Player.current
  return (if(Build.VERSION.SDK_INT>=26)Notification.Builder(this,CH) else Notification.Builder(this)).setSmallIcon(android.R.drawable.ic_media_play)
   .setContentTitle(s?.name?:"万律归宗").setContentText(s?.singer?:"")
   .setContentIntent(open).setOngoing(Player.playing)
   .addAction(android.R.drawable.ic_media_previous,"上一首",act("prev",1))
   .addAction(if(Player.playing)android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,"播放",act("toggle",2))
   .addAction(android.R.drawable.ic_media_next,"下一首",act("next",3))
   .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0,1,2))
   .build()}
 companion object{const val CH="playback"
  fun start(c:Context){runCatching{val i=Intent(c,PlaybackService::class.java)
   if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i) else c.startService(i)}}
  fun refresh(c:Context){runCatching{start(c)}}}
}
