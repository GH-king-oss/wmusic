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
 SEQUENCE("顺序播放","≡→"),LOOP("列表循环","↻"),SINGLE("单曲循环","↻¹"),SHUFFLE("随机播放","⇄")}

/** 播放内核：ExoPlayer + 自研环绕 DSP（Dsp.kt）优先，失败自动 MediaPlayer+系统音效兜底；不加载 mpv .so。 */
object Player{
 var queue by mutableStateOf<List<Song>>(emptyList())
 var index by mutableIntStateOf(-1)
 var playing by mutableStateOf(false)
 var loading by mutableStateOf(false)
 var position by mutableLongStateOf(0L)
 var duration by mutableLongStateOf(0L)
 var error by mutableStateOf("")
 var effect by mutableStateOf(Effect.NONE)
 var headphone by mutableStateOf(Headphone.NONE)
 var mode by mutableStateOf(PlayMode.LOOP)
 private val shuffleHistory=mutableListOf<Int>()
 var lyricText by mutableStateOf("")
 var pendingLabel by mutableStateOf("") // 点分类/模式秒转播放页时的加载标题，后台选歌中
 val current:Song? get()=queue.getOrNull(index)
 private var mp:MediaPlayer?=null
 private var exo:ExoPlayer?=null
 private val dsp=SurroundProcessor()
 private var lastUrl="";private var exoFellBackGen=-1
 var engineName by mutableStateOf("ExoPlayer+DSP")
 private val playGen=java.util.concurrent.atomic.AtomicInteger(0)
 private var playJob:Job?=null;private var prefetchJob:Job?=null;private var memJob:Job?=null
 private var eq:Equalizer?=null;private var bass:BassBoost?=null;private var virt:Virtualizer?=null
 private var reverb:PresetReverb?=null;private var loud:LoudnessEnhancer?=null
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var appCtx:Context?=null
 // 内存缓存：已解析链接 + 下一首头部字节（秒播预取）
 private val urlCache=object:LinkedHashMap<String,String>(16,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,String>)=size>32}
 private val urlCacheAt=mutableMapOf<String,Long>()
 private var reResolvedGen=-1
 // 过期链接自动重解析：缓存链接15分钟过期，过期不用旧链直接同音质重解析
 // LinkedHashMap 非线程安全，IO 协程并发读写会 ConcurrentModification 闪退，统一加锁
 private fun cachedUrl(key:String):String?=synchronized(urlCache){val u=urlCache[key]?:return null
  if(System.currentTimeMillis()-(urlCacheAt[key]?:0)>15*60*1000){urlCache.remove(key);urlCacheAt.remove(key);null}else u}
 private fun putUrl(key:String,u:String){synchronized(urlCache){urlCache[key]=u;urlCacheAt[key]=System.currentTimeMillis()}}
 private fun invalidateUrl(key:String){synchronized(urlCache){urlCache.remove(key);urlCacheAt.remove(key)}}
 // 播放中链接过期（403/410等报错）：清缓存同音质重解析一次，续播原进度，不降音质
 private fun reResolve(song:Song,gen:Int):Boolean{
  if(reResolvedGen==gen||!lastUrl.startsWith("http"))return false
  reResolvedGen=gen;invalidateUrl(song.key);val pos=position
  Stage.log(ctx(),"link expired, re-resolve same quality pos=$pos")
  scope.launch{try{val u=LxEngine.resolveUrl(ctx(),song,Store.getStr(ctx(),"quality","320k"));putUrl(song.key,u)
   withContext(Dispatchers.Main){if(gen==playGen.get()){startMedia(u,song,gen);if(pos>0)seekTo(pos)}}}
   catch(e:Throwable){withContext(Dispatchers.Main){if(gen==playGen.get()){loading=false;playing=false;error="链接过期重解析失败"}}}}
  return true}
 private val headCache=object:LinkedHashMap<String,ByteArray>(8,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,ByteArray>)=size>4}
 @Volatile var prefetchedHeadBytes=0
 // 最近5首整首内存缓存（总量封顶50MB，LRU淘汰）：回切/上一首秒播，不走网络不重新解析
 private val memCache=LinkedHashMap<String,ByteArray>(8,0.75f,true)
 private fun memPut(k:String,b:ByteArray){synchronized(memCache){memCache[k]=b
  while(memCache.size>5||memCache.values.sumOf{it.size}>50*1024*1024){
   val first=memCache.keys.firstOrNull()?:break;if(first==k&&memCache.size<=5)break;memCache.remove(first)}}}
 fun memCached(key:String)=synchronized(memCache){memCache.containsKey(key)}

 fun init(c:Context){appCtx=c.applicationContext;Net.preheat()
  effect=runCatching{Effect.valueOf(Store.getStr(c,"effect","NONE"))}.getOrDefault(Effect.NONE)
  headphone=runCatching{Headphone.valueOf(Store.getStr(c,"headphone","NONE"))}.getOrDefault(Headphone.NONE)
  mode=runCatching{PlayMode.valueOf(Store.getStr(c,"playmode","LOOP"))}.getOrDefault(PlayMode.LOOP)
  DspState.effect=effect;DspState.headphone=headphone}
 private fun ctx()=appCtx!!

 fun playList(c:Context,list:List<Song>,start:Int){
  if(list.isEmpty()){error="列表为空";loading=false;return}
  init(c);queue=list;index=start.coerceIn(0,list.size-1);playCurrent()}
 fun playCurrent(){
  val song=current?:return;val c=ctx();val gen=playGen.incrementAndGet()
  playJob?.cancel()
  loading=true;error="";lyricText=MusicApi.lyricCached(song)?:"";position=0;duration=0; // 歌词内存命中立马呈现,不清屏等网络
  playing=false;pendingLabel=""
  Stage.log(c,"tap ${song.source} ${song.name}")
  // 歌词内存未命中才并行取（平台多源，不占 QuickJS 队列），不等起播才显示
  if(lyricText.isEmpty())scope.launch{val ly=runCatching{MusicApi.lyric(song)}.getOrDefault("")
   withContext(Dispatchers.Main){if(gen==playGen.get()&&current?.key==song.key)lyricText=ly}}
  playJob=scope.launch{
   try{
    val mem=synchronized(memCache){memCache[song.key]}
    if(mem!=null){Stage.log(c,"mem hit ${mem.size}")
     if(gen==playGen.get())withContext(Dispatchers.Main){if(gen==playGen.get())startMedia("mem://${song.key}",song,gen)}
     Store.addHeard(c,song);Brain.onPlay(c,song);prefetchNext(gen);return@launch}
    val local=Store.downloadFile(c,song);val localUri=Store.downloadUri(c,song)
    val url=if(localUri.isNotEmpty())localUri else if(local.exists()&&local.length()>10000)local.absolutePath
     else cachedUrl(song.key)?:LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k")).also{putUrl(song.key,it)}
    Stage.log(c,"resolved gen=$gen")
    if(gen!=playGen.get())return@launch
    withContext(Dispatchers.Main){if(gen==playGen.get())startMedia(url,song,gen)}
    Store.addHeard(c,song);Brain.onPlay(c,song)
    if(url.startsWith("http")){memJob?.cancel();memJob=scope.launch{delay(3000);runCatching{
     val b=Net.bytes(url,max=15*1024*1024);if(b.size>100000)memPut(song.key,b)}}}
    prefetchNext(gen)
   }catch(e:Throwable){Stage.log(c,"play fail ${(e.message?:"").take(500)}")
    if(gen==playGen.get())withContext(Dispatchers.Main){loading=false;playing=false
     // 界面只显短句，完整报错进 stage.log（关于页可看），不再大段红字盖播放页
     val m=e.message?:"播放失败";error=if(m.length>90)m.take(90)+"…" else m}}
  }}
 private fun prefetchNext(gen:Int){
  // 下一首预解析+头部预取+歌词封面预取：当前播稳20秒后后台做，预解析限时8秒，
  // 用户手动点歌最多等预解析收尾（JS单线程亲和，不能真并行脚本）；链接进缓存切歌直接拉
  val next=queue.getOrNull(index+1)?:return
  // 歌词/封面预取不等20秒:平台接口不占JS队列,立即把下3首歌词进内存LRU,切歌立马呈现
  scope.launch{for(i in 1..3){if(gen!=playGen.get())break
   queue.getOrNull(index+i)?.let{s->runCatching{MusicApi.lyric(s)};runCatching{MusicApi.cover(s)}}}}
  prefetchJob?.cancel();prefetchJob=scope.launch{delay(20000);if(gen!=playGen.get())return@launch
   if(gen!=playGen.get())return@launch
   val u=cachedUrl(next.key)?:runCatching{
    LxEngine.resolveUrl(ctx(),next,Store.getStr(ctx(),"quality","320k"),prefetch=true)
     .also{putUrl(next.key,it)}}.getOrNull()?:return@launch
   if(gen!=playGen.get())return@launch
   runCatching{val head=Net.bytes(u,max=512*1024,range="bytes=0-524287")
    synchronized(headCache){headCache[next.key]=head};prefetchedHeadBytes=head.size}}}
 private fun startMedia(url:String,song:Song,gen:Int){
  lastUrl=url;Stage.log(ctx(),"startExo dsp=${effect.name}")
  try{startExo(url,song,gen)}catch(e:Throwable){Stage.log(ctx(),"exo fail ${e.message}")
   try{startMediaPlayer(url,song,gen)}catch(e2:Throwable){loading=false;playing=false;error="播放失败：${e2.message}"}}}
 private fun releaseExo(){val old=exo;exo=null;runCatching{old?.stop()};runCatching{old?.release()}}
 private fun startExo(url:String,song:Song,gen:Int){
  releaseFx();releasePlayer();releaseExo();engineName="ExoPlayer+DSP"
  val c=ctx()
  val renderers=object:DefaultRenderersFactory(c){
   override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink=
    DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(dsp)).build()}
  val loadControl=DefaultLoadControl.Builder()
    .setBufferDurationsMs(15000,30000,500,1000).build() // 首歌小缓冲先出声，后台补满
   val player=ExoPlayer.Builder(c,renderers).setLoadControl(loadControl).build()
  player.addListener(object:androidx.media3.common.Player.Listener{
   override fun onPlaybackStateChanged(state:Int){
    if(gen!=playGen.get())return
    if(state==androidx.media3.common.Player.STATE_READY){loading=false
     duration=maxOf(0,player.duration);Stage.log(c,"exo ready dur=$duration")
     runCatching{PlaybackService.start(c)}}
    if(state==androidx.media3.common.Player.STATE_ENDED)next(auto=true)}
   override fun onIsPlayingChanged(isPlaying:Boolean){if(gen==playGen.get())playing=isPlaying}
   override fun onPlayerError(e:PlaybackException){
    if(gen!=playGen.get())return
    Stage.log(c,"exo error ${e.errorCodeName} ${e.message}")
    if(reResolve(song,gen))return
    if(exoFellBackGen!=gen){exoFellBackGen=gen;engineName="MediaPlayer"
     runCatching{startMediaPlayer(lastUrl,song,gen)}}
    else{loading=false;playing=false;error="播放器错误 ${e.errorCodeName}"}}})
  if(url.startsWith("mem://")){
   val bytes=synchronized(memCache){memCache[song.key]}
   if(bytes!=null)player.setMediaSource(ProgressiveMediaSource.Factory(
    DataSource.Factory{ByteArrayDataSource(bytes)}).createMediaSource(MediaItem.fromUri(url)))
   else player.setMediaItem(MediaItem.fromUri(url))}
  else if(url.startsWith("http")){
   val ds=DefaultHttpDataSource.Factory().setConnectTimeoutMs(8000).setReadTimeoutMs(15000)
    .setUserAgent("Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
    .setAllowCrossProtocolRedirects(true)
   player.setMediaSource(ProgressiveMediaSource.Factory(ds).createMediaSource(MediaItem.fromUri(url)))}
  else player.setMediaItem(MediaItem.fromUri(
   if(url.startsWith("content://")||url.startsWith("file://"))android.net.Uri.parse(url)
   else android.net.Uri.fromFile(File(url))))
  exo=player;player.prepare();player.playWhenReady=true;startTicker()}
 private fun releasePlayer(){
  val old=mp;mp=null
  if(old!=null)runCatching{old.setOnPreparedListener(null);old.setOnCompletionListener(null);old.setOnErrorListener(null)}
  runCatching{old?.stop()};runCatching{old?.reset()};runCatching{old?.release()}}
 private fun startMediaPlayer(url:String,song:Song,gen:Int){
  releaseFx();releasePlayer();releaseExo();engineName="MediaPlayer"
  val player=MediaPlayer()
  player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
  if(url.startsWith("http"))player.setDataSource(ctx(),android.net.Uri.parse(url),
   mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"))
  else if(url.startsWith("content://")||url.startsWith("file://"))player.setDataSource(ctx(),android.net.Uri.parse(url))
  else if(url.startsWith("mem://"))throw IllegalStateException("内存缓存播放失败")
  else player.setDataSource(url)
  player.setOnPreparedListener{
   if(gen!=playGen.get())return@setOnPreparedListener
   try{loading=false;duration=maxOf(0,it.duration).toLong();it.start();playing=true
    Stage.log(ctx(),"prepared playing dur=$duration");applyFx()}catch(e:Throwable){error="起播失败：${e.message}"}
   // 前台服务只在真正起播后启动一次，避免未起播先 startForegroundService 被系统杀（无日志闪退）
   runCatching{PlaybackService.start(ctx())}}
  player.setOnCompletionListener{if(gen==playGen.get())next(auto=true)}
  player.setOnErrorListener{_,what,extra->if(gen==playGen.get()&&!reResolve(song,gen)){loading=false;playing=false;error="播放器错误 $what/$extra";Stage.log(ctx(),"mp error $what/$extra")};true}
  mp=player;Stage.log(ctx(),"prepareAsync");player.prepareAsync()
  startTicker()}
 private var ticker:Job?=null
 private fun startTicker(){ticker?.cancel();ticker=scope.launch{while(true){delay(if(playing||loading)500 else 2000)
  withContext(Dispatchers.Main){runCatching{
   val e=exo
   if(e!=null){position=maxOf(0,e.currentPosition);duration=maxOf(0,e.duration);playing=e.isPlaying}
   else{position=maxOf(0,mp?.currentPosition?:0).toLong();duration=maxOf(0,mp?.duration?:0).toLong()
    playing=mp?.isPlaying==true}}}}}}
 fun toggle(){try{toggleInner()}catch(e:Throwable){error="操作失败：${e.message}"}}
 private fun toggleInner(){val e=exo
  if(e!=null){if(e.isPlaying){e.pause();playing=false}else{e.play();playing=true}}
  else{val p=mp?:return;if(p.isPlaying){p.pause();playing=false}else{p.start();playing=true}}
  appCtx?.let{PlaybackService.refresh(it)}}
 fun seekTo(ms:Long){runCatching{exo?.seekTo(ms)};runCatching{mp?.seekTo(ms.toInt())};position=ms}
 fun cycleMode():PlayMode{
  mode=PlayMode.values()[(mode.ordinal+1)%PlayMode.values().size]
  shuffleHistory.clear();appCtx?.let{Store.putStr(it,"playmode",mode.name)};return mode}
 fun next(auto:Boolean=false){
  if(queue.isEmpty())return
  // AI大脑记忆：自动播完=完播加权；手动早切(<30秒)=切歌降权
  val ctx0=appCtx;current?.let{s->if(ctx0!=null)scope.launch{
   if(auto)Brain.onComplete(ctx0,s)
   else if(position in 1..30000&&duration>60000)Brain.onSkip(ctx0,s)}}
  when(mode){
   PlayMode.SINGLE->if(auto){ // 单曲循环：原地重播，不重新解析/取歌词
     val e=exo;val p=mp
     if(e!=null){e.seekTo(0);e.play();playing=true}
     else if(p!=null){runCatching{p.seekTo(0);p.start()};playing=true}
     else playCurrent()
     position=0}
    else{index=if(index+1<queue.size)index+1 else 0;playCurrent()}
   PlayMode.SHUFFLE->{
    if(queue.size==1){if(auto)nextSingleReplay() else playCurrent();return}
    shuffleHistory.add(index);if(shuffleHistory.size>100)shuffleHistory.removeAt(0)
    var n=index;while(n==index)n=queue.indices.random()
    index=n;playCurrent()}
   PlayMode.SEQUENCE->{
    if(auto&&index+1>=queue.size){playing=false;loading=false;position=duration;return} // 播完停，不绕回
    index=if(index+1<queue.size)index+1 else 0;playCurrent()}
   PlayMode.LOOP->{index=if(index+1<queue.size)index+1 else 0;playCurrent()}}}
 private fun nextSingleReplay(){
  val e=exo;val p=mp
  if(e!=null){e.seekTo(0);e.play();playing=true}
  else if(p!=null){runCatching{p.seekTo(0);p.start()};playing=true}
  else playCurrent();position=0}
 fun prev(){
  if(queue.isEmpty())return
  if(mode==PlayMode.SHUFFLE&&shuffleHistory.isNotEmpty()){
   index=shuffleHistory.removeAt(shuffleHistory.size-1);playCurrent();return}
  index=if(index-1>=0)index-1 else queue.size-1;playCurrent()}
 fun applyEffect(e:Effect){effect=e;DspState.effect=e;appCtx?.let{Store.putStr(it,"effect",e.name)};applyFx()}
 fun applyHeadphone(h:Headphone){headphone=h;DspState.headphone=h;appCtx?.let{Store.putStr(it,"headphone",h.name)};applyFx()}

 // 酷我听感近似（非私有算法复刻）+ 耳机官方曲线校正（频段增益 dB，60/230/910/3.6k/14k）
 private fun gains():FloatArray{
  val base=when(effect){
   Effect.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Effect.PANORAMA_51->floatArrayOf(6f,3f,-1f,4f,7f)
   Effect.VOCAL->floatArrayOf(-4f,-1f,7f,6f,2f)
   Effect.BASS->floatArrayOf(11f,7f,0f,-1f,0f)
   Effect.HIFI->floatArrayOf(4f,1f,2f,4f,6f)
   Effect.LIVE->floatArrayOf(4f,3f,0f,3f,4f)
   Effect.BLACK_DIAMOND->floatArrayOf(5f,2f,0f,4f,5f)}
  val hp=when(headphone){
   Headphone.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Headphone.AKG->floatArrayOf(6f,3f,0f,-2f,3f)      // K240 MKII 低频补足
   Headphone.SONY->floatArrayOf(-5f,-2f,2f,3f,3f)    // XM5 低频收敛、高频提亮
   Headphone.AIRPODS->floatArrayOf(2f,0f,3f,3f,2f)}  // AirPods Pro 人声/高频
  return FloatArray(5){(base[it]+hp[it]).coerceIn(-12f,12f)}}
 private fun releaseFx(){listOf(eq,bass,virt,reverb,loud).forEach{runCatching{it?.release()}};eq=null;bass=null;virt=null;reverb=null;loud=null}
 fun applyFx(){
  val p=mp?:return;val session=p.audioSessionId;if(session==0)return
  if(effect==Effect.NONE&&headphone==Headphone.NONE){releaseFx();return} // 全关不创建任何 audiofx（部分机型 native 崩溃）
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
    eq!!.enabled=effect!=Effect.NONE||headphone!=Headphone.NONE}
   bass?.setStrength(when(effect){Effect.BASS->700;Effect.PANORAMA_51->800;Effect.LIVE->500;Effect.BLACK_DIAMOND->600;else->0}.toShort());bass?.enabled=effect==Effect.BASS||effect==Effect.PANORAMA_51||effect==Effect.LIVE
   val vs=when(effect){Effect.PANORAMA_51->1000;Effect.LIVE->900;Effect.HIFI->600;Effect.VOCAL->300;Effect.BLACK_DIAMOND->700;else->0};virt?.setStrength(vs.toShort());virt?.enabled=vs>0
   reverb?.preset=when(effect){Effect.LIVE->PresetReverb.PRESET_LARGEHALL;Effect.PANORAMA_51->PresetReverb.PRESET_LARGEHALL;else->PresetReverb.PRESET_NONE}
   reverb?.enabled=effect==Effect.LIVE||effect==Effect.PANORAMA_51
   loud?.setTargetGain(when(effect){Effect.HIFI->500;Effect.PANORAMA_51->300;Effect.BASS->0;else->0});loud?.enabled=effect==Effect.HIFI||effect==Effect.PANORAMA_51||effect==Effect.BASS
  }.onFailure{error="音效不可用：${it.message}"}}
 fun downloadCurrent(c:Context,onDone:(String)->Unit){
  val song=current?:return;scope.launch{
   try{var url=cachedUrl(song.key)?:LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k")).also{putUrl(song.key,it)}
    val bytes=try{Net.bytes(url,max=100*1024*1024)}catch(e:Throwable){invalidateUrl(song.key)
     url=LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k"));putUrl(song.key,url);Net.bytes(url,max=100*1024*1024)};val tree=Store.downloadDirUri(c)
    if(tree.isNotEmpty()){
     val treeUri=Uri.parse(tree);val docId=DocumentsContract.getTreeDocumentId(treeUri)
     val parent=DocumentsContract.buildDocumentUriUsingTree(treeUri,docId)
     val name=(song.name+" - "+song.singer).replace(Regex("[\\\\/:*?\"<>|]"),"_")+".audio"
     val doc=DocumentsContract.createDocument(c.contentResolver,parent,"audio/*",name)?:error("无法在所选目录创建文件")
     c.contentResolver.openOutputStream(doc)?.use{it.write(bytes)}?:error("无法写入所选目录")
     Store.setDownloadUri(c,song,doc.toString())
    }else{
     // 默认下载到手机主目录 Wmusic 文件夹；系统不允许直写时走 MediaStore 同名目录，uri 存档供播放/删除
     val name=(song.name+" - "+song.singer).replace(Regex("[\\\\/:*?\"<>|]"),"_")+".audio"
     val root=File(android.os.Environment.getExternalStorageDirectory(),"Wmusic")
     val wroteRoot=runCatching{root.mkdirs();val f=File(root,name);val tmp=File(root,name+".part")
      tmp.writeBytes(bytes);if(f.exists())f.delete()
      if(!tmp.renameTo(f)){tmp.copyTo(f,overwrite=true);tmp.delete()}
      require(f.length()==bytes.size.toLong());Store.setDownloadUri(c,song,Uri.fromFile(f).toString());true}.getOrDefault(false)
     if(!wroteRoot){
      val cv=android.content.ContentValues().apply{
       put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,name)
       put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"audio/*")
       if(android.os.Build.VERSION.SDK_INT>=29)put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,"Wmusic")}
      val uri=(if(android.os.Build.VERSION.SDK_INT>=29)c.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv) else null)
       ?:error("无法创建主目录 Wmusic 文件夹，请在下载设置里选目录")
      c.contentResolver.openOutputStream(uri)?.use{it.write(bytes)}?:error("无法写入 Wmusic 文件夹")
      Store.setDownloadUri(c,song,uri.toString())}}
    val l=Store.downloads(c);l.removeAll{it.key==song.key};l.add(0,song);Store.setDownloads(c,l)
    withContext(Dispatchers.Main){onDone("已下载 ${song.name}")}}
   catch(e:Throwable){withContext(Dispatchers.Main){onDone("下载失败：${e.message}")}}}}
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
