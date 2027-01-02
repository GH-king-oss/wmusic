package com.wmusic.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 第1次源加速：统一地址缓存（400条）+ 解析记账 + 平台自动识别注册表。
 * 旧地址缓存只有 Player 私有 32 条，下载/预解析/切歌互不复用；现统一一处，
 * 谁解析谁存、处处复用。键=歌曲键+音质档，同音质竞速不降档，缓存也不串档。 */
object UrlCache{
 private data class Entry(val url:String,val at:Long,val from:String)
 private val map=LinkedHashMap<String,Entry>(64,0.75f,true)
 // 队首地址钉住区(0.3.316):162键x2套队首预解析地址钉住不被普通LRU挤掉,
 // 点击命中直接出声;钉住区上限400,普通区400,总上限800。TTL过期照常失效
 // 由预解析周期刷新,不靠钉住续命过期地址。
 private val pinned=java.util.Collections.synchronizedSet(mutableSetOf<String>())
 fun pinHeads(songs:List<Song>,quality:String){
  synchronized(pinned){pinned.clear();songs.forEach{pinned+=key(it,quality)}}}
 fun pinnedCount()=synchronized(pinned){pinned.size}
 private fun trimLocked(){
  while(map.size>400+pinned.size){
   val eldest=map.keys.firstOrNull{it !in pinned}?:break
   map.remove(eldest)}}
 private const val TTL=15*60*1000L
 @Volatile var hits=0;@Volatile var misses=0
 private fun key(song:Song,quality:String)=song.key+"|"+quality
 fun get(song:Song,quality:String):String?=synchronized(map){
  val k=key(song,quality);val e=map[k]
  if(e==null){misses++;null}
  else if(System.currentTimeMillis()-e.at>TTL||NoticeGuard.knownPath(e.url)){
   map.remove(k);misses++;null} // 旧版误存的提示音频地址命中即驱逐重解析
  else{hits++;e.url}}
 fun put(song:Song,quality:String,url:String,from:String=""){
  if(!url.startsWith("http")||NoticeGuard.knownPath(url))return // 提示音频不进缓存
  synchronized(map){map[key(song,quality)]=Entry(url,System.currentTimeMillis(),from)
   trimLocked()}}
 fun invalidate(song:Song,quality:String){synchronized(map){map.remove(key(song,quality))}}
 fun size()=synchronized(map){map.size}
 // 第2次:地址年龄(滚动窗口临过期刷新)+备用地址槽(失效三级切换第一级)+清理
 fun ageMs(song:Song,quality:String):Long=synchronized(map){
  val e=map[key(song,quality)]?:return Long.MAX_VALUE
  System.currentTimeMillis()-e.at}
 private val backup=object:LinkedHashMap<String,Entry>(32,0.75f,true){
  override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Entry>)=size>200}
 fun putBackup(song:Song,quality:String,url:String,from:String=""){
  if(!url.startsWith("http")||NoticeGuard.knownPath(url))return
  synchronized(backup){backup[key(song,quality)]=Entry(url,System.currentTimeMillis(),from)}}
 fun getBackup(song:Song,quality:String):String?=synchronized(backup){
  val k=key(song,quality);val e=backup[k]
  if(e==null)null else if(System.currentTimeMillis()-e.at>TTL||NoticeGuard.knownPath(e.url)){
   backup.remove(k);null}else e.url}
 fun clear(){synchronized(map){map.clear()};synchronized(backup){backup.clear()}}
}

/** 内存分仓(第2次,企划4.6):总上限72MiB,每仓独立LRU不挤占别仓。
 * 音频16+封面大12+封面小12+歌词2+小缓存4+JS引擎18+Exo/DSP8=72。 */
object MemoryBudget{
 const val AUDIO=16*1024*1024;const val COVER_LARGE=12*1024*1024
 const val COVER_SMALL=12*1024*1024;const val LYRIC=2*1024*1024
 const val SMALL=4*1024*1024;const val JS=18*1024*1024;const val EXO=8*1024*1024
 const val TOTAL=AUDIO+COVER_LARGE+COVER_SMALL+LYRIC+SMALL+JS+EXO // 72MiB
}

/** 磁盘缓存(第2次,企划4.7):只认cacheDir下白名单子目录,物理碰不到
 * AI大脑/收藏/下载/歌单(filesDir/prefs)。总量封顶500MB,分类LRU淘汰。 */
object DiskCache{
 const val AUDIO_CAP=300L*1024*1024;const val COVER_CAP=80L*1024*1024
 const val LYRIC_CAP=20L*1024*1024;const val TOTAL_CAP=500L*1024*1024
 @Volatile var appCtx:Context?=null
 private fun dir(name:String):java.io.File?{
  val c=appCtx?:RadioStations.appCtxRef?:return null
  return java.io.File(c.cacheDir,name).apply{mkdirs()}}
 private fun file(cat:String,key:String,ext:String):java.io.File?{
  val d=dir(cat)?:return null;return java.io.File(d,Net.md5(key)+ext)}
 fun audioFile(song:Song):java.io.File?{
  val f=file("audio",song.key,".bin")?:return null
  return if(f.exists()&&f.length()>100000){f.setLastModified(System.currentTimeMillis());f}else null}
 fun putAudio(song:Song,bytes:ByteArray){
  val f=file("audio",song.key,".bin")?:return
  runCatching{val tmp=java.io.File(f.parentFile,f.name+".tmp")
   tmp.writeBytes(bytes);if(!tmp.renameTo(f)){f.writeBytes(bytes);tmp.delete()}
   trim("audio",AUDIO_CAP);trimTotal()}}
 fun coverBytes(url:String):ByteArray?{
  val f=file("cover",url,".img")?:return null
  if(!f.exists()||f.length()==0L)return null
  f.setLastModified(System.currentTimeMillis())
  return runCatching{f.readBytes()}.getOrNull()}
 // 补到的封面URL落盘(键=歌曲key):杀进程/重开队列不再重跑跨源搜索补图,占位不复发
 fun coverUrl(key:String):String?{
  val f=file("coverurl",key,".txt")?:return null
  if(!f.exists()||f.length()==0L)return null
  return runCatching{f.readText().trim()}.getOrNull()?.ifBlank{null}}
 fun putCoverUrl(key:String,url:String){
  Thread{val f=file("coverurl",key,".txt")?:return@Thread
   runCatching{f.writeText(url)}}.apply{isDaemon=true;name="cover-url"}.start()}
 fun putCover(url:String,bytes:ByteArray){
  val f=file("cover",url,".img")?:return
  runCatching{if(!f.exists()){f.writeBytes(bytes);trim("cover",COVER_CAP)}}}
 fun lyricText(key:String):String?{
  val f=file("lyric",key,".txt")?:return null
  if(!f.exists()||f.length()==0L)return null
  f.setLastModified(System.currentTimeMillis())
  return runCatching{f.readText()}.getOrNull()?.ifBlank{null}}
 fun putLyric(key:String,text:String){
  val f=file("lyric",key,".txt")?:return
  runCatching{f.writeText(text);trim("lyric",LYRIC_CAP)}}
 fun sizeOf(cat:String):Long{
  val c=appCtx?:RadioStations.appCtxRef?:return 0
  val d=java.io.File(c.cacheDir,cat);if(!d.isDirectory)return 0
  return d.walkTopDown().filter{it.isFile}.sumOf{it.length()}}
 fun countOf(cat:String):Int{
  val c=appCtx?:RadioStations.appCtxRef?:return 0
  val d=java.io.File(c.cacheDir,cat);if(!d.isDirectory)return 0
  return d.walkTopDown().count{it.isFile}}
 fun trim(cat:String,cap:Long){
  val c=appCtx?:RadioStations.appCtxRef?:return
  val d=java.io.File(c.cacheDir,cat);if(!d.isDirectory)return
  val files=d.walkTopDown().filter{it.isFile}.sortedBy{it.lastModified()}.toList()
  var total=files.sumOf{it.length()}
  for(f in files){if(total<=cap)break;val len=f.length()
   if(runCatching{f.delete()}.getOrDefault(false))total-=len}}
 fun trimTotal(){
  // 总量封顶:先砍音频(最大仓)再封面/歌词,直到<=500MB
  var guard=0
  while(guard++<6){
   val total=sizeOf("audio")+sizeOf("cover")+sizeOf("lyric")+sizeOf("navframes")
   if(total<=TOTAL_CAP)return
   val over=total-TOTAL_CAP
   trim("audio",maxOf(0L,sizeOf("audio")-over))
   if(sizeOf("audio")+sizeOf("cover")+sizeOf("lyric")+sizeOf("navframes")<=TOTAL_CAP)return
   trim("cover",maxOf(0L,sizeOf("cover")-over/2))}}
 /** 分类清理:只删白名单缓存目录;大脑/收藏/下载/歌单不在cacheDir,绝不进此列表。 */
 fun clearCategory(cat:String):Long{
  val before=sizeOf(cat)
  val c=appCtx?:RadioStations.appCtxRef?:return 0
  val d=java.io.File(c.cacheDir,cat)
  if(d.isDirectory)d.walkTopDown().filter{it.isFile}.forEach{runCatching{it.delete()}}
  return before}
 fun clearLogs():Long{
  val c=appCtx?:RadioStations.appCtxRef?:return 0
  var freed=0L
  listOf("stage.log","crash.log").forEach{name->
   val f=java.io.File(c.filesDir,name)
   if(f.exists()){freed+=f.length();runCatching{f.delete()}}}
  return freed}
 fun logSize():Long{
  val c=appCtx?:RadioStations.appCtxRef?:return 0
  return listOf("stage.log","crash.log").sumOf{
   val f=java.io.File(c.filesDir,it);if(f.exists())f.length() else 0L}}
}

/** 解析记账：源文件 × 平台记成功率 EWMA + 真实解析耗时 EWMA，排序分=预期出声时间。
 * 排序只按真实解析延迟+成功率，不用网站 ping 延迟（ping 快≠解析出歌快）。
 * 0.3.293：失败也记真实耗时（旧版慢失败不记 lat，快但已过期的源靠旧快成绩
 * 永远排头，每首先堵它）；过期/账号失效类失败重记账+冷却（冷却期内排序垫底，
 * 只在无其它线路时才轮到它），连续过期冷却翻倍 2/4/8/15 分钟封顶；
 * 平台级成绩记在 file="*plat"（跨平台兜底排序与首选平台是否已死都看它）。
 * 成绩存 prefs 跨重启；内存为准、落盘节流，避免每次解析都写 prefs。 */
object ResolveLedger{
 // kind: 0普通失败 1慢/超时/链接失效 2过期/账号失效/无权限
 private data class Stat(var lat:Double=1200.0,var succ:Double=0.85,var n:Int=0,
  var deadUntil:Long=0L,var streak:Int=0)
 private val stats=java.util.concurrent.ConcurrentHashMap<String,Stat>()
 @Volatile private var loaded=false;@Volatile private var lastFlush=0L
 private fun k(file:String,platform:String)="$file|$platform"
 private fun load(c:Context){if(loaded)return;synchronized(this){if(loaded)return
  runCatching{val o=JSONObject(Store.getStr(c,"resolve_ledger","{}"))
   o.keys().forEach{key->val v=o.optJSONArray(key)
    if(v!=null&&v.length()>=3)stats[key]=Stat(v.optDouble(0,1200.0),v.optDouble(1,0.85),
     v.optInt(2,0),if(v.length()>3)v.optLong(3,0L) else 0L,
     if(v.length()>4)v.optInt(4,0) else 0)}}
  loaded=true}}
 fun record(c:Context,file:String,platform:String,ms:Long,ok:Boolean,kind:Int=0){
  load(c);val s=stats.getOrPut(k(file,platform)){Stat()}
  val now=System.currentTimeMillis()
  synchronized(s){s.n++
   if(ok){s.lat=s.lat*0.6+ms.coerceIn(1,60000)*0.4;s.succ=s.succ*0.7+0.3
    s.streak=0;s.deadUntil=0L}
   else when(kind){
    2->{ // 过期/失效：成功率重砍、预期耗时拉满、进冷却，下一首不再先堵它
     s.succ*=0.25;s.lat=s.lat*0.5+8000.0*0.5;s.streak++
     val cool=minOf(15*60_000L,2*60_000L*(1L shl minOf(3,s.streak-1)))
     s.deadUntil=now+cool}
    1->{ // 慢/超时/链接失效：真实耗时入账（至少按2.5秒记），慢源自然沉底
     s.lat=s.lat*0.6+ms.coerceIn(2500,9000)*0.4;s.succ*=0.7}
    else->{if(ms>800)s.lat=s.lat*0.6+ms.coerceIn(1,9000)*0.4;s.succ*=0.7}}}
  if(now-lastFlush>5000){lastFlush=now
   val o=JSONObject();stats.forEach{(key,v)->synchronized(v){
    o.put(key,JSONArray().put(v.lat).put(v.succ).put(v.n).put(v.deadUntil).put(v.streak))}}
   Store.putStr(c,"resolve_ledger",o.toString())}}
 /** 排序分越小越先跑=真实解析耗时EWMA+(1-成功率)*4000，冷却中直接垫底。
  * 无样本时回退旧逐源耗时分（老用户成绩不丢），冷启动新源取中位附近。 */
 fun score(c:Context,file:String,platform:String):Double{
  load(c);val s=stats[k(file,platform)]
  if(s==null||s.n==0){
   val old=Store.getStr(c,"srchealth_"+file,"").toDoubleOrNull()
   return if(old!=null)old.coerceIn(300.0,20000.0) else 1650.0}
  return synchronized(s){s.lat+(1.0-s.succ)*4000.0+
   if(s.deadUntil>System.currentTimeMillis())60000.0 else 0.0}}
 fun isDead(c:Context,file:String,platform:String):Boolean{
  load(c);val s=stats[k(file,platform)]?:return false
  return synchronized(s){s.deadUntil>System.currentTimeMillis()}}
 /** 平台级：真实解析延迟排序分 / 是否过期冷却中 / 耗时EWMA（无样本返回-1） */
 fun platformScore(c:Context,platform:String)=score(c,"*plat",platform)
 fun platformDead(c:Context,platform:String)=isDead(c,"*plat",platform)
 fun platformLat(c:Context,platform:String):Double{
  load(c);val s=stats[k("*plat",platform)]
  if(s==null||s.n==0)return -1.0
  return synchronized(s){s.lat}}
 fun describe(c:Context,file:String,platform:String):String{
  load(c);val s=stats[k(file,platform)]?:return "无样本"
  return synchronized(s){"样本${s.n} 成功率${(s.succ*100).toInt()}% 耗时EWMA${s.lat.toInt()}ms"+
   if(s.deadUntil>System.currentTimeMillis())" 过期冷却中" else ""}}
}

/** 平台自动识别：JS 在 inited 里声明支持什么平台就登记什么，不写死。
 * 排行榜列表定版：固定网易云/QQ音乐/酷狗音乐/酷我音乐/电台在前顺序不变，
 * 其后仅当 JS 在 sources[平台] 声明子目录（charts/topLists/categories，
 * 可带 songs 列表）才自动加进列表；没子目录不加、只参加搜索。
 * 已知平台显示名锁死中文
 * （0.3.314：刷新后 JS 声明的英文名/字母代码不许覆盖中文显示）。
 * 声明按源文件存 prefs，重启后不依赖脚本先跑完才显示。 */
data class PlatformInfo(val code:String,val name:String,
 val charts:List<Pair<String,String>> =emptyList(),
 val chartSongs:Map<String,List<Song>> =emptyMap(),
 val fromFiles:Set<String> =emptySet())
object PlatformRegistry{
 private val knownNames=mapOf("wy" to "网易云","tx" to "QQ音乐","kg" to "酷狗音乐",
  "kw" to "酷我音乐","mg" to "咪咕音乐","qs" to "汽水音乐","dt" to "电台",
  "local" to "本地")
 // 0.3.314平台名改回中文:已知平台一律中文名,JS声明的字母代码(wy/tx/kg/kw等)
 // 不得覆盖显示;未知平台声明名若就是代码本身也不显示字母,兜底"音乐平台",
 // 声明了真实名称(如Spotify)的未知平台保留其名称。内部代码不变,只改显示。
 fun displayName(code:String,declared:String=""):String{
  knownNames[code]?.let{return it}
  val n=declared.trim()
  if(n.isEmpty()||n.equals(code,true)||n.lowercase() in knownNames.keys)return "音乐平台"
  return n}
 // file -> (platform -> info)
 private val byFile=java.util.concurrent.ConcurrentHashMap<String,Map<String,PlatformInfo>>()
 @Volatile private var loaded=false
 fun init(c:Context){if(loaded)return;synchronized(this){if(loaded)return
  runCatching{val o=JSONObject(Store.getStr(c,"lx_platforms","{}"))
   o.keys().forEach{file->byFile[file]=parseDeclared(o.optJSONObject(file)?:JSONObject(),file)}}
  loaded=true}}
 private fun parseDeclared(sources:JSONObject,file:String):Map<String,PlatformInfo>{
  val out=mutableMapOf<String,PlatformInfo>()
  sources.keys().forEach{code->
   val v=sources.optJSONObject(code)?:return@forEach
   val charts=mutableListOf<Pair<String,String>>()
   val songs=mutableMapOf<String,List<Song>>()
   // 子目录声明兼容 charts / topLists / categories 三种写法
   val arr=v.optJSONArray("charts")?:v.optJSONArray("topLists")?:v.optJSONArray("categories")
   if(arr!=null)for(i in 0 until arr.length()){
    val item=arr.opt(i)
    when(item){
     is String->{charts+=item to item}
     is JSONObject->{
      val name=item.optString("name").ifEmpty{item.optString("title")}
      val id=item.optString("id").ifEmpty{name}
      if(name.isNotBlank()){charts+=name to id
       val sa=item.optJSONArray("songs")?:item.optJSONArray("musicList")
       if(sa!=null){val list=mutableListOf<Song>()
        for(j in 0 until sa.length()){val so=sa.optJSONObject(j)?:continue
         val sid=so.optString("id").ifEmpty{so.optString("songmid")}
         val sname=so.optString("name").ifEmpty{so.optString("title")}
         if(sid.isNotBlank()&&sname.isNotBlank())
          list+=Song(sid,sname,so.optString("singer").ifEmpty{so.optString("artist")},
           so.optString("album"),code,so.optInt("duration"),
           so.optString("cover").ifEmpty{so.optString("img")},"128k,320k,flac",so.toString())}
        if(list.isNotEmpty())songs[id]=list}}}}}
   out[code]=PlatformInfo(code,displayName(code,v.optString("name")),
    charts,songs,setOf(file))}
  return out}
 /** 脚本 inited 后调用：记录该源声明的全部平台（含未知平台），落盘。 */
 fun declare(c:Context,file:String,initedJson:String){
  init(c)
  val root=runCatching{JSONObject(initedJson)}.getOrNull()?:return
  val sources=root.optJSONObject("sources")?:return
  val parsed=parseDeclared(sources,file)
  if(parsed.isEmpty())return
  byFile[file]=parsed
  val all=JSONObject()
  byFile.forEach{(f,map)->val fo=JSONObject()
   map.values.forEach{p->val po=JSONObject().put("name",p.name)
    if(p.charts.isNotEmpty()){val ca=JSONArray()
     p.charts.forEach{(n,id)->val co=JSONObject().put("name",n).put("id",id)
      p.chartSongs[id]?.let{list->val sa=JSONArray()
       list.forEach{s->sa.put(JSONObject().put("id",s.id).put("name",s.name)
        .put("singer",s.singer).put("album",s.album).put("duration",s.duration)
        .put("cover",s.cover))};co.put("songs",sa)}
      ca.put(co)};po.put("charts",ca)}
    fo.put(p.code,po)}
   all.put(f,fo)}
  Store.putStr(c,"lx_platforms",all.toString())}
 fun forget(c:Context,file:String){init(c);byFile.remove(file)
  // 落盘重写走 declare 的同一路径：借空声明触发不了，直接删键
  runCatching{val o=JSONObject(Store.getStr(c,"lx_platforms","{}"));o.remove(file)
   Store.putStr(c,"lx_platforms",o.toString())}}
 fun declaredBy(file:String):Set<String> = byFile[file]?.keys?:emptySet()
 // 启用源文件集(LxEngine.sources/saveSources同步):停用源的声明不算数,
 // 否则关掉唯一声明mg的源后搜索还搜mg、或声明集含停用源平台误判已声明。
 // null=尚未同步(冷启动搜索抢在prewarm前),此时按全部声明算不误杀。
 @Volatile private var enabledFiles:Set<String>?=null
 fun setEnabledFiles(files:Set<String>){enabledFiles=files}
 fun declaredCodes():Set<String>{
  val en=enabledFiles
  return byFile.entries.filter{en==null||it.key in en}
   .flatMap{it.value.keys}.toSet()}
 /** 某声明平台JS自带歌曲(榜单songs):无公开搜索接口的未知平台靠它接通搜索。 */
 fun declaredSongs(code:String):List<Song>{
  val en=enabledFiles
  return byFile.entries.filter{en==null||it.key in en}
   .mapNotNull{it.value[code]}.flatMap{it.chartSongs.values.flatten()}
   .distinctBy{it.id}}
 /** 全部平台（内部登记，含无子目录的搜索平台）：固定四平台+电台在前，
  * JS 新声明平台随后合并；排行榜是否显示由 chartPlatforms 按子目录过滤。 */
 fun all(c:Context):List<PlatformInfo>{
  init(c)
  val merged=linkedMapOf<String,PlatformInfo>()
  MusicApi.chartSources.forEach{(code,_,charts)->
   merged[code]=PlatformInfo(code,knownNames[code]?:code,charts)}
  // 电台平台：内置电台 JS 声明 dt，子目录=电台分类（190台按分类,全国+国际,欧洲整合一类）
  // 传 c 读台单:prewarm 未跑 appCtxRef 为空时电台也不能从固定五项里掉出去
  val radioCats=RadioStations.categories(c)
  if(radioCats.isNotEmpty())
   merged["dt"]=PlatformInfo("dt","电台",radioCats.map{it to it})
  // 只合并启用源的声明:停用源声明的平台不进列表(启用集未同步时按全部算,不误杀)
  val en=enabledFiles
  byFile.entries.filter{en==null||it.key in en}.forEach{(_,map)->map.values.forEach{p->
   val old=merged[p.code]
   merged[p.code]=if(old==null)
    PlatformInfo(p.code,displayName(p.code,p.name),p.charts,p.chartSongs,p.fromFiles)
    else PlatformInfo(p.code,displayName(p.code,p.name),
    // 子目录取并集：内置目录不丢，JS 新子目录自动追加
    (old.charts+p.charts).distinctBy{it.second},
    old.chartSongs+p.chartSongs,old.fromFiles+p.fromFiles)}}
  return merged.values.toList()}
 /** 排行榜显示的平台（0.3.314定版）：前面固定五项顺序不变——
  * 网易云/QQ音乐/酷狗音乐/酷我音乐/电台；后面自动识别：启用源声明带
  * 子目录（charts/topLists/categories 解析出非空 charts）才自动加进列表，
  * 没子目录（如咪咕mg/汽水qs只声明解析）不加、不给「推荐」子目录，
  * 只参加搜索（searchJobs 走 declaredCodes，不受此处过滤影响）。
  * 停用源声明不算数（all已按启用集过滤，其子目录也不合并进来）。 */
 fun chartPlatforms(c:Context):List<PlatformInfo>{
  val fixed=listOf("wy","tx","kg","kw","dt")
  return all(c).filter{it.charts.isNotEmpty()}
   .sortedBy{fixed.indexOf(it.code).let{i->if(i<0)fixed.size else i}}}
 fun label(code:String):String{
  knownNames[code]?.let{return it}
  byFile.values.forEach{map->map[code]?.let{return displayName(code,it.name)}}
  return displayName(code)}
}

/** 内置电台 190 台（全国76+国际114，欧洲整合一类）：台单在 assets/lx-radio.js
 * （音乐 JS 格式）里一份，App 解析同一份台单生成排行榜子目录与歌曲，不另存一份。
 * 点播走电台专属通道直读多线路（lines），不进歌曲解析竞速/跨平台/探活淘汰。 */
object RadioStations{
 @Volatile private var cache:List<Triple<String,String,String>>?=null // category,name,url
 @Volatile private var linesCache:Map<String,List<String>>?=null // 台名->全部线路(首选在前)
 fun invalidate(){cache=null;linesCache=null}
 // 真台单声明才算电台JS:注释/变量名里带STATIONS子串不劫持台单(0.3.316
 // Skill阻断);且台单须能解析出有效台行,解析不出跳过该脚本看下一份。
 private val stationsDecl=Regex("""(?m)^\s*(?:var|let|const)\s+STATIONS\s*=\s*\[""")
 fun isRadioScript(text:String):Boolean=stationsDecl.containsMatchIn(text)&&
  parseStations(text).first.isNotEmpty()
 /** 纯解析无副作用(0.3.316回炉):只返回台行+线路表,绝不写linesCache。
  * 检查函数(isRadioScript/importedScript/radioScriptCount)逐份试脚本时
  * 不污染生效台单的线路缓存;只有stations()选定生效台单后才同源写缓存。 */
 private fun parseStations(text:String):
  Pair<List<Triple<String,String,String>>,Map<String,List<String>>> =
  runCatching{
   val empty=emptyList<Triple<String,String,String>>() to
    emptyMap<String,List<String>>()
   val m=stationsDecl.find(text)?:return@runCatching empty
   val arrStart=text.indexOf('[',m.range.first)
   val arrEnd=text.indexOf("];",arrStart)
   if(arrStart<0||arrEnd<0)return@runCatching empty
   val a=JSONArray(text.substring(arrStart,arrEnd+1))
   val parsed=List(a.length()){i->val o=a.optJSONObject(i)
     ?:return@List Triple("","","") to emptyList<String>()
    val urls=o.optJSONArray("urls")?.let{u->List(u.length()){u.optString(it)}}
     ?.filter{it.startsWith("http")}?.distinct().orEmpty()
    val lineUrls=urls.ifEmpty{
     o.optJSONArray("lines")?.let{u->List(u.length()){
      u.optJSONObject(it)?.optString("url")?:""}}?.filter{it.startsWith("http")}
      .orEmpty()}
    Triple(o.optString("category"),o.optString("name"),o.optString("url")) to
     lineUrls.ifEmpty{listOf(o.optString("url"))}}
    .filter{it.first.second.isNotBlank()&&it.first.third.startsWith("http")}
   // 线路表只收生效台行(无效行不进缓存),与台单逐台一致
   parsed.map{it.first} to parsed.associate{it.first.second to it.second}}
   .getOrDefault(emptyList<Triple<String,String,String>>() to
    emptyMap<String,List<String>>())
 /** 用户导入的电台JS(启用源里真声明STATIONS台单的脚本,手动导入排前优先);
  * 与包内assets内容相同视为内置,不算用户导入。 */
 private fun importedScript(ctx:Context):String?{
  val dir=java.io.File(ctx.filesDir,"lx");if(!dir.isDirectory)return null
  val assetsText=runCatching{ctx.assets.open("lx-radio.js").bufferedReader().use{it.readText()}}
   .getOrDefault("")
  // 启用源顺序即优先级(手动导入在前);无清单时扫目录按修改时间
  val files=runCatching{LxEngine.sources(ctx).filter{it.enabled}
   .map{java.io.File(dir,it.file)}}.getOrDefault(emptyList())
   .ifEmpty{dir.listFiles{f->f.extension=="js"}?.sortedByDescending{it.lastModified()}
    ?.toList().orEmpty()}
  for(f in files){if(!f.exists())continue
   val t=runCatching{f.readText()}.getOrDefault("")
   if(t!=assetsText&&isRadioScript(t))return t}
  return null}
 fun hasImported(c:Context):Boolean=importedScript(c)!=null
 /** 全部台单脚本数(不分启用/停用,删除保护专用):用户台单启用+内置停用
  * 时启用只剩1份,按启用数会把用户那份当旧内置删掉;数全部才看得见
  * 停用的内置,>=2份含用户导入不删。播放选用仍只认启用(importedScript)。 */
 fun radioScriptCount(ctx:Context):Int{
  val dir=java.io.File(ctx.filesDir,"lx")
  return runCatching{LxEngine.sources(ctx)}.getOrDefault(emptyList())
   .count{src->val f=java.io.File(dir,src.file)
    f.exists()&&isRadioScript(runCatching{f.readText()}.getOrDefault(""))}}
 fun stations(c:Context?=null):List<Triple<String,String,String>>{
  // 台单与线路缓存必须同源同批写入;任一缺失都重解析生效台单自愈,不拼凑
  cache?.let{if(linesCache!=null)return it}
  val ctx=c?:appCtxRef?:return emptyList()
  // 电台排序/台单读用户导入JS优先;导入台单解析为空回落包内assets,不变空台单
  var (list,lm)=importedScript(ctx)?.let{parseStations(it)}
   ?: (emptyList<Triple<String,String,String>>() to
    emptyMap<String,List<String>>())
  if(list.isEmpty()){val r=runCatching{
   parseStations(ctx.assets.open("lx-radio.js").bufferedReader().use{it.readText()})}
   .getOrDefault(emptyList<Triple<String,String,String>>() to
    emptyMap<String,List<String>>());list=r.first;lm=r.second}
  if(list.isNotEmpty()){cache=list;linesCache=lm} // 唯一写缓存处:生效台单同源
  return list.ifEmpty{cache.orEmpty()}}
 /** 该台全部线路（首选在前，全国台多线路/国际台单线路）；台单未加载先触发加载。 */
 fun lines(name:String,c:Context?=null):List<String>{
  if(linesCache==null)stations(c)
  return linesCache?.get(name)?.filter{it.startsWith("http")}.orEmpty()}
 @Volatile var appCtxRef:Context?=null
 fun categories(c:Context?=null):List<String> = stations(c).map{it.first}.distinct()
 fun songs(category:String):List<Song> = stations().filter{it.first==category}
  .map{(cat,name,_)->Song(name,name,"直播电台",cat,"dt",0,"","128k",cat)}
}
