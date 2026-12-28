package com.wmusic.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 第1次源加速：统一地址缓存（400条）+ 解析记账 + 平台自动识别注册表。
 * 旧地址缓存只有 Player 私有 32 条，下载/预解析/切歌互不复用；现统一一处，
 * 谁解析谁存、处处复用。键=歌曲键+音质档，同音质竞速不降档，缓存也不串档。 */
object UrlCache{
 private data class Entry(val url:String,val at:Long,val from:String)
 private val map=object:LinkedHashMap<String,Entry>(64,0.75f,true){
  override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Entry>)=size>400}
 private const val TTL=15*60*1000L
 @Volatile var hits=0;@Volatile var misses=0
 private fun key(song:Song,quality:String)=song.key+"|"+quality
 fun get(song:Song,quality:String):String?=synchronized(map){
  val k=key(song,quality);val e=map[k]
  if(e==null){misses++;null}
  else if(System.currentTimeMillis()-e.at>TTL){map.remove(k);misses++;null}
  else{hits++;e.url}}
 fun put(song:Song,quality:String,url:String,from:String=""){if(!url.startsWith("http"))return
  synchronized(map){map[key(song,quality)]=Entry(url,System.currentTimeMillis(),from)}}
 fun invalidate(song:Song,quality:String){synchronized(map){map.remove(key(song,quality))}}
 fun size()=synchronized(map){map.size}
}

/** 解析记账：源文件 × 平台记成功率 EWMA + 成功耗时 EWMA，排序分=预期出声时间。
 * 旧版只有耗时 EWMA（失败记30秒），慢但稳的源会被误杀、快但常挂的源排前面拖尾。
 * 成绩存 prefs 跨重启；内存为准、落盘节流，避免每次解析都写 prefs。 */
object ResolveLedger{
 private data class Stat(var lat:Double=1200.0,var succ:Double=0.85,var n:Int=0)
 private val stats=java.util.concurrent.ConcurrentHashMap<String,Stat>()
 @Volatile private var loaded=false;@Volatile private var lastFlush=0L
 private fun k(file:String,platform:String)="$file|$platform"
 private fun load(c:Context){if(loaded)return;synchronized(this){if(loaded)return
  runCatching{val o=JSONObject(Store.getStr(c,"resolve_ledger","{}"))
   o.keys().forEach{key->val v=o.optJSONArray(key)
    if(v!=null&&v.length()>=3)stats[key]=Stat(v.optDouble(0,1200.0),v.optDouble(1,0.85),v.optInt(2,0))}}
  loaded=true}}
 fun record(c:Context,file:String,platform:String,ms:Long,ok:Boolean){
  load(c);val s=stats.getOrPut(k(file,platform)){Stat()}
  synchronized(s){s.n++
   if(ok){s.lat=s.lat*0.6+ms.coerceIn(1,60000)*0.4;s.succ=s.succ*0.7+0.3}
   else s.succ=s.succ*0.7}
  val now=System.currentTimeMillis()
  if(now-lastFlush>5000){lastFlush=now
   val o=JSONObject();stats.forEach{(key,v)->synchronized(v){
    o.put(key,JSONArray().put(v.lat).put(v.succ).put(v.n))}}
   Store.putStr(c,"resolve_ledger",o.toString())}}
 /** 排序分越小越先跑。无样本时回退旧逐源耗时分（老用户成绩不丢），
  * 冷启动新源取中位附近，不排第一也不垫底，几次解析即校准。 */
 fun score(c:Context,file:String,platform:String):Double{
  load(c);val s=stats[k(file,platform)]
  if(s==null||s.n==0){
   val old=Store.getStr(c,"srchealth_"+file,"").toDoubleOrNull()
   return if(old!=null)old.coerceIn(300.0,20000.0) else 1650.0}
  return synchronized(s){s.lat+(1.0-s.succ)*3000.0}}
 fun describe(c:Context,file:String,platform:String):String{
  load(c);val s=stats[k(file,platform)]?:return "无样本"
  return synchronized(s){"样本${s.n} 成功率${(s.succ*100).toInt()}% 耗时EWMA${s.lat.toInt()}ms"}}
}

/** 平台自动识别：JS 在 inited 里声明支持什么平台，App 就显示什么平台，不写死。
 * 含咪咕/汽水/电台等未知平台；JS 若在 sources[平台].charts 里声明排行榜子目录
 * （可带 songs 列表），排行榜自动出现该平台与子目录。默认四平台只作兜底，
 * JS 声明的名称优先。声明按源文件存 prefs，重启后不依赖脚本先跑完才显示。 */
data class PlatformInfo(val code:String,val name:String,
 val charts:List<Pair<String,String>> =emptyList(),
 val chartSongs:Map<String,List<Song>> =emptyMap(),
 val fromFiles:Set<String> =emptySet())
object PlatformRegistry{
 private val knownNames=mapOf("wy" to "网易云","tx" to "QQ音乐","kg" to "酷狗音乐",
  "kw" to "酷我音乐","mg" to "咪咕音乐","qs" to "汽水音乐","dt" to "电台",
  "local" to "本地")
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
   out[code]=PlatformInfo(code,
    v.optString("name").ifBlank{knownNames[code]?:code.uppercase()},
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
 /** 全部平台：默认四平台兜底在前（带内置榜单），JS 新声明的平台随后自动出现。 */
 fun all(c:Context):List<PlatformInfo>{
  init(c)
  val merged=linkedMapOf<String,PlatformInfo>()
  MusicApi.chartSources.forEach{(code,_,charts)->
   merged[code]=PlatformInfo(code,knownNames[code]?:code,charts)}
  // 电台平台：内置电台 JS 声明 dt，子目录=电台分类（41台按分类）
  val radioCats=RadioStations.categories()
  if(radioCats.isNotEmpty())
   merged["dt"]=PlatformInfo("dt","电台",radioCats.map{it to it})
  byFile.values.forEach{map->map.values.forEach{p->
   val old=merged[p.code]
   merged[p.code]=if(old==null)p else PlatformInfo(p.code,
    // JS 声明的名称优先于兜底名（电台保持“电台”）
    if(p.code=="dt")"电台" else p.name,
    // 子目录取并集：内置目录不丢，JS 新子目录自动追加
    (old.charts+p.charts).distinctBy{it.second},
    old.chartSongs+p.chartSongs,old.fromFiles+p.fromFiles)}}
  return merged.values.toList()}
 /** 排行榜显示的平台：有子目录的才进排行榜（默认四平台+电台+JS声明带榜单的新平台）。 */
 fun chartPlatforms(c:Context):List<PlatformInfo> = all(c).filter{it.charts.isNotEmpty()}
 fun label(code:String):String{
  byFile.values.forEach{map->map[code]?.let{return it.name}}
  return knownNames[code]?:code}
}

/** 内置电台 41 台：台单在 assets/lx-radio.js（音乐 JS 格式）里一份，
 * App 解析同一份台单生成排行榜子目录与歌曲，点播走 JS 解析直播流，不另存一份。 */
object RadioStations{
 @Volatile private var cache:List<Triple<String,String,String>>?=null // category,name,url
 fun stations(c:Context?=null):List<Triple<String,String,String>>{
  cache?.let{return it}
  val ctx=c?:appCtxRef?:return emptyList()
  val list=runCatching{
   val text=ctx.assets.open("lx-radio.js").bufferedReader().use{it.readText()}
   val start=text.indexOf("var STATIONS")
   val arrStart=text.indexOf('[',start);val arrEnd=text.indexOf("];",arrStart)
   val a=JSONArray(text.substring(arrStart,arrEnd+1))
   List(a.length()){i->val o=a.getJSONObject(i)
    Triple(o.optString("category"),o.optString("name"),o.optString("url"))}
    .filter{it.second.isNotBlank()&&it.third.startsWith("http")}
  }.getOrDefault(emptyList())
  if(list.isNotEmpty())cache=list
  return list}
 @Volatile var appCtxRef:Context?=null
 fun categories():List<String> = stations().map{it.first}.distinct()
 fun songs(category:String):List<Song> = stations().filter{it.first==category}
  .map{(cat,name,_)->Song(name,name,"直播电台",cat,"dt",0,"","128k",cat)}
}
