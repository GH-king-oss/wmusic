package com.wmusic.app
import android.app.*
import android.content.*
import android.media.*
import android.media.audiofx.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.io.File
import `is`.xyz.mpv.BaseMPVView

enum class Effect(val label:String){NONE("原声"),PANORAMA_51("全景环绕 5.1"),VOCAL("纯净人声"),BASS("超重低音"),HIFI("一键 HiFi"),LIVE("虚拟现场")}
enum class Headphone(val label:String){NONE("不勾选（外放）"),AKG("AKG K240 MKII"),SONY("Sony XM5"),AIRPODS("AirPods Pro")}

/** 播放内核：先 MediaPlayer 直连兜底（mpv 精简音频内核后续替换同一接口），内存预取下一首。 */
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
 var lyricText by mutableStateOf("")
 val current:Song? get()=queue.getOrNull(index)
 private var mp:MediaPlayer?=null
 private var mpvView:BaseMPVView?=null
 @Volatile var usingMpv=false
 var engineName by mutableStateOf("MediaPlayer")
 private var eq:Equalizer?=null;private var bass:BassBoost?=null;private var virt:Virtualizer?=null
 private var reverb:PresetReverb?=null;private var loud:LoudnessEnhancer?=null
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var appCtx:Context?=null
 // 内存缓存：已解析链接 + 下一首头部字节（秒播预取）
 private val urlCache=object:LinkedHashMap<String,String>(16,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,String>)=size>32}
 private val headCache=object:LinkedHashMap<String,ByteArray>(8,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,ByteArray>)=size>4}
 @Volatile var prefetchedHeadBytes=0

 fun init(c:Context){appCtx=c.applicationContext
  effect=runCatching{Effect.valueOf(Store.getStr(c,"effect","NONE"))}.getOrDefault(Effect.NONE)
  headphone=runCatching{Headphone.valueOf(Store.getStr(c,"headphone","NONE"))}.getOrDefault(Headphone.NONE)}
 private fun ctx()=appCtx!!

 fun playList(c:Context,list:List<Song>,start:Int){
  init(c);queue=list;index=start.coerceIn(0,maxOf(0,list.size-1));playCurrent()}
 fun playCurrent(){
  val song=current?:return;val c=ctx();loading=true;error="";lyricText="";position=0;duration=0;playing=false
  scope.launch{
   try{
    val local=Store.downloadFile(c,song)
    val url=if(local.exists()&&local.length()>10000)local.absolutePath
     else urlCache[song.key]?:LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k")).also{urlCache[song.key]=it}
    withContext(Dispatchers.Main){startMedia(url,song)}
    Store.addHeard(c,song)
    // 歌词：平台优先，音源兜底
    var ly=runCatching{MusicApi.lyric(song)}.getOrDefault("")
    if(ly.isBlank())ly=runCatching{LxEngine.lyric(c,song)}.getOrDefault("")
    withContext(Dispatchers.Main){if(current?.key==song.key)lyricText=ly}
    prefetchNext()
   }catch(e:Throwable){withContext(Dispatchers.Main){loading=false;playing=false;error=e.message?:"播放失败"}}
  }}
 private fun prefetchNext(){
  val next=queue.getOrNull(index+1)?:return;val c=ctx()
  scope.launch{runCatching{
   if(urlCache[next.key]==null){val u=LxEngine.resolveUrl(c,next,Store.getStr(c,"quality","320k"));urlCache[next.key]=u
    val head=Net.bytes(u,max=512*1024,range="bytes=0-524287");headCache[next.key]=head;prefetchedHeadBytes=head.size}
  }}}
 private fun startMedia(url:String,song:Song){
  // mpv 无 Surface 初始化在部分机型 native 闪退（Java 抓不住），默认 MediaPlayer 直连，mpv 需手动开启
  if(Store.getStr(ctx(),"use_mpv","0")=="1"&&startMpv(url,song))return
  try{startMediaPlayer(url,song)}catch(e:Throwable){loading=false;playing=false;error="播放失败：${e.message}"}}
 private fun startMpv(url:String,song:Song):Boolean{
  return try{
   releaseFx();runCatching{mp?.release()};mp=null
   val c=ctx()
   if(mpvView==null){
    val v=object:BaseMPVView(c,null){
     override fun postInitOptions(){}
     override fun observeProperties(){}
     override fun initOptions(){
      mpv.setOptionString("vo","null");mpv.setOptionString("vid","no")
      mpv.setOptionString("ao","aaudio,audiotrack,opensles")
      mpv.setOptionString("msg-level","all=fatal");mpv.setOptionString("cache","yes")
      mpv.setOptionString("cache-secs","20");mpv.setOptionString("demuxer-max-bytes","67108864")
      mpv.setOptionString("demuxer-lavf-o","extension_picky=0")
      mpv.setOptionString("demuxer-lavf-probesize","131072");mpv.setOptionString("demuxer-lavf-analyzeduration","0.3")
      mpv.setOptionString("network-timeout","10");mpv.setOptionString("keep-open","no")
      mpv.setOptionString("audio-pitch-correction","yes")}}
    v.initialize(File(c.filesDir,"mpv").apply{mkdirs()}.absolutePath,File(c.cacheDir,"mpv").apply{mkdirs()}.absolutePath)
    mpvView=v}
   val v=mpvView!!
   usingMpv=true;engineName="mpv"
   runCatching{v.mpv.command("stop")}
   v.mpv.command("loadfile",url,"replace")
   v.mpv.setPropertyString("pause","no")
   applyMpvFx()
   PlaybackService.start(c);startTicker()
   // 看门狗：6秒无时长/进度 -> MediaPlayer兜底
   scope.launch{delay(6000);withContext(Dispatchers.Main){
    if(usingMpv&&current?.key==song.key&&duration<=0L&&position<=0L){
     usingMpv=false;engineName="MediaPlayer兜底";runCatching{v.mpv.command("stop")};startMediaPlayer(url,song)}}}
   true
  }catch(e:Throwable){usingMpv=false;mpvView=null;engineName="MediaPlayer兜底";false}}
 private fun applyMpvFx(){
  val v=mpvView?:return;if(!usingMpv)return
  val g=gains();val freqs=intArrayOf(60,230,910,3600,14000)
  val eq=freqs.indices.joinToString(","){"equalizer=f=${freqs[it]}:t=o:w=1:g=${g[it]}"}
  val extra=when(effect){Effect.PANORAMA_51->",extrastereo=m=2.5";Effect.LIVE->",extrastereo=m=1.8,aecho=0.8:0.7:60:0.25";Effect.BASS->",bass=g=6";else->""}
  runCatching{v.mpv.setPropertyString("af","lavfi=[$eq$extra]")}}
 private fun startMediaPlayer(url:String,song:Song){
  usingMpv=false;releaseFx();runCatching{mp?.release()}
  val player=MediaPlayer()
  player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
  player.setDataSource(url)
  player.setOnPreparedListener{try{loading=false;duration=maxOf(0,it.duration).toLong();it.start();playing=true;applyFx()}catch(e:Throwable){error="起播失败：${e.message}"};runCatching{PlaybackService.refresh(ctx())}}
  player.setOnCompletionListener{next(auto=true)}
  player.setOnErrorListener{_,what,extra->loading=false;playing=false;error="播放器错误 $what/$extra";true}
  mp=player;player.prepareAsync()
  runCatching{PlaybackService.start(ctx())}
  startTicker()}
 private var ticker:Job?=null
 private fun startTicker(){ticker?.cancel();ticker=scope.launch{while(true){delay(500)
  withContext(Dispatchers.Main){runCatching{
   if(usingMpv){val v=mpvView;position=((v?.mpv?.getPropertyString("time-pos")?.toDoubleOrNull()?:0.0)*1000).toLong()
    duration=((v?.mpv?.getPropertyString("duration")?.toDoubleOrNull()?:0.0)*1000).toLong()
    playing=v?.mpv?.getPropertyString("pause")=="no";if(duration>0)loading=false
    if(v?.mpv?.getPropertyString("eof-reached")=="yes"&&duration>0)next(auto=true)}
   else{position=maxOf(0,mp?.currentPosition?:0).toLong();duration=maxOf(0,mp?.duration?:0).toLong();playing=mp?.isPlaying==true}}}}}}
 fun toggle(){try{toggleInner()}catch(e:Throwable){error="操作失败：${e.message}"}}
 private fun toggleInner(){if(usingMpv){val v=mpvView?:return;val paused=v.mpv.getPropertyString("pause")=="yes";v.mpv.setPropertyString("pause",if(paused)"no" else "yes");playing=paused}else{val p=mp?:return;if(p.isPlaying){p.pause();playing=false}else{p.start();playing=true}};PlaybackService.refresh(ctx())}
 fun seekTo(ms:Long){if(usingMpv)runCatching{mpvView?.mpv?.command("seek",(ms/1000.0).toString(),"absolute")} else runCatching{mp?.seekTo(ms.toInt())};position=ms}
 fun next(auto:Boolean=false){if(queue.isEmpty())return;index=if(index+1<queue.size)index+1 else 0;playCurrent()}
 fun prev(){if(queue.isEmpty())return;index=if(index-1>=0)index-1 else queue.size-1;playCurrent()}
 fun applyEffect(e:Effect){effect=e;Store.putStr(ctx(),"effect",e.name);applyFx()}
 fun applyHeadphone(h:Headphone){headphone=h;Store.putStr(ctx(),"headphone",h.name);applyFx()}

 // 酷我听感近似（非私有算法复刻）+ 耳机官方曲线校正（频段增益 dB，60/230/910/3.6k/14k）
 private fun gains():FloatArray{
  val base=when(effect){
   Effect.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Effect.PANORAMA_51->floatArrayOf(3f,1f,0f,2f,4f)
   Effect.VOCAL->floatArrayOf(-2f,0f,4f,3f,1f)
   Effect.BASS->floatArrayOf(7f,4f,0f,0f,0f)
   Effect.HIFI->floatArrayOf(2f,0f,1f,2f,3f)
   Effect.LIVE->floatArrayOf(2f,2f,0f,1f,2f)}
  val hp=when(headphone){
   Headphone.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Headphone.AKG->floatArrayOf(4f,2f,0f,-1f,2f)      // K240 MKII 低频补足
   Headphone.SONY->floatArrayOf(-3f,-1f,1f,2f,2f)    // XM5 低频收敛、高频提亮
   Headphone.AIRPODS->floatArrayOf(1f,0f,2f,2f,1f)}  // AirPods Pro 人声/高频
  return FloatArray(5){(base[it]+hp[it]).coerceIn(-10f,10f)}}
 private fun releaseFx(){listOf(eq,bass,virt,reverb,loud).forEach{runCatching{it?.release()}};eq=null;bass=null;virt=null;reverb=null;loud=null}
 fun applyFx(){
  if(usingMpv){applyMpvFx();return}
  val p=mp?:return;val session=p.audioSessionId;if(session==0)return
  if(effect==Effect.NONE&&headphone==Headphone.NONE){releaseFx();return} // 全关不创建任何 audiofx（部分机型 native 崩溃）
  runCatching{
   if(eq==null)eq=runCatching{Equalizer(0,session)}.getOrNull()
   if(bass==null)bass=runCatching{BassBoost(0,session)}.getOrNull()
   if(virt==null)virt=runCatching{Virtualizer(0,session)}.getOrNull()
   if(reverb==null)reverb=runCatching{PresetReverb(0,session)}.getOrNull()
   if(loud==null)loud=runCatching{LoudnessEnhancer(session)}.getOrNull()
   if(eq==null)return
   val g=gains();val bands=eq!!.numberOfBands.toInt()
   for(b in 0 until bands){val freq=eq!!.getCenterFreq(b.toShort())/1000
    val idx=when{freq<120->0;freq<450->1;freq<1800->2;freq<7000->3;else->4}
    eq!!.setBandLevel(b.toShort(),(g[idx]*100).toInt().coerceIn(-1500,1500).toShort())}
   eq!!.enabled=effect!=Effect.NONE||headphone!=Headphone.NONE
   bass?.setStrength(when(effect){Effect.BASS->900;Effect.PANORAMA_51->500;else->0}.toShort());bass?.enabled=effect==Effect.BASS||effect==Effect.PANORAMA_51
   val vs=when(effect){Effect.PANORAMA_51->1000;Effect.LIVE->700;Effect.HIFI->400;else->0};virt?.setStrength(vs.toShort());virt?.enabled=vs>0
   reverb?.preset=when(effect){Effect.LIVE->PresetReverb.PRESET_LARGEROOM;Effect.PANORAMA_51->PresetReverb.PRESET_MEDIUMHALL;else->PresetReverb.PRESET_NONE}
   reverb?.enabled=effect==Effect.LIVE||effect==Effect.PANORAMA_51
   loud?.setTargetGain(if(effect==Effect.HIFI)300 else 0);loud?.enabled=effect==Effect.HIFI
  }.onFailure{error="音效不可用：${it.message}"}}
 fun downloadCurrent(c:Context,onDone:(String)->Unit){
  val song=current?:return;scope.launch{
   try{val url=urlCache[song.key]?:LxEngine.resolveUrl(c,song,Store.getStr(c,"quality","320k"))
    val f=Store.downloadFile(c,song);val tmp=File(f.absolutePath+".part")
    tmp.writeBytes(Net.bytes(url));tmp.renameTo(f)
    val l=Store.downloads(c);l.removeAll{it.key==song.key};l.add(0,song);Store.setDownloads(c,l)
    withContext(Dispatchers.Main){onDone("已下载 ${song.name}")}}
   catch(e:Exception){withContext(Dispatchers.Main){onDone("下载失败：${e.message}")}}}}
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
  runCatching{if(Build.VERSION.SDK_INT>=29)startForeground(1,buildNotification(),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(1,buildNotification())}}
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
