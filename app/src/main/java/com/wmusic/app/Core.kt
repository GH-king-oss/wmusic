package com.wmusic.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class Song(val id:String,val name:String,val singer:String,val album:String="",val source:String="kw",
 val duration:Int=0,val cover:String="",val qualities:String="128k",val raw:String="",val publish:Long=0){
 fun toJson()=JSONObject().apply{put("id",id);put("name",name);put("singer",singer);put("album",album);put("source",source);put("duration",duration);put("cover",cover);put("qualities",qualities);put("raw",raw);put("publish",publish)}
 companion object{fun from(o:JSONObject)=Song(o.optString("id"),o.optString("name"),o.optString("singer"),o.optString("album"),o.optString("source","kw"),o.optInt("duration"),o.optString("cover"),o.optString("qualities","128k"),o.optString("raw"),o.optLong("publish"))}
 val key get()="$source:$id"
}
data class Playlist(val name:String,val songs:MutableList<Song>)

/** 阶段面包屑：native 闪退无 crash.log 时，关于页看最后一步定位。同步落盘。 */
object Stage{
 @Synchronized fun log(c:Context,msg:String){runCatching{
  val f=File(c.filesDir,"stage.log");val old=if(f.exists())f.readText().takeLast(3000) else ""
  f.writeText(old+java.text.SimpleDateFormat("HH:mm:ss").format(java.util.Date())+" "+msg+"\n")}}
 fun tail(c:Context,n:Int=6):String=runCatching{
  File(c.filesDir,"stage.log").readLines().takeLast(n).joinToString("\n")}.getOrDefault("")
}

object Net{
 fun get(url:String,headers:Map<String,String> =emptyMap(),timeout:Int=12000):String{
  val c=URL(url).openConnection() as HttpURLConnection
  c.connectTimeout=timeout;c.readTimeout=timeout;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  headers.forEach{(k,v)->c.setRequestProperty(k,v)}
  val ins=if(c.responseCode in 200..299)c.inputStream else c.errorStream
  return ins?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}?:""
 }
 fun post(url:String,body:String,headers:Map<String,String> =emptyMap(),timeout:Int=12000):String{
  val c=URL(url).openConnection() as HttpURLConnection
  c.requestMethod="POST";c.doOutput=true;c.connectTimeout=timeout;c.readTimeout=timeout
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  c.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
  headers.forEach{(k,v)->c.setRequestProperty(k,v)}
  c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}
  val ins=if(c.responseCode in 200..299)c.inputStream else c.errorStream
  return ins?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}?:""
 }
 fun bytes(url:String,headers:Map<String,String> =emptyMap(),max:Int=Int.MAX_VALUE,range:String?=null):ByteArray{
  val c=URL(url).openConnection() as HttpURLConnection
  c.connectTimeout=12000;c.readTimeout=30000;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  if(range!=null)c.setRequestProperty("Range",range)
  headers.forEach{(k,v)->c.setRequestProperty(k,v)}
  val out=java.io.ByteArrayOutputStream();val buf=ByteArray(65536)
  c.inputStream.use{ins->while(true){val n=ins.read(buf);if(n<0)break;out.write(buf,0,minOf(n,max-out.size()));if(out.size()>=max)break}}
  return out.toByteArray()
 }
 data class Resp(val code:Int,val text:String,val headers:Map<String,String>)
 fun request(url:String,method:String,body:String,headers:Map<String,String>,timeout:Int):Resp{
  val c=URL(url).openConnection() as HttpURLConnection
  c.connectTimeout=timeout;c.readTimeout=timeout;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  headers.forEach{(k,v)->runCatching{c.setRequestProperty(k,v)}}
  if(method=="post"){c.requestMethod="POST";c.doOutput=true
   if(headers.keys.none{it.equals("Content-Type",true)})c.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
   c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}}
  val code=c.responseCode
  val ins=if(code in 200..299)c.inputStream else c.errorStream
  val text=ins?.bufferedReader(Charsets.UTF_8)?.use{r->val sb=StringBuilder();val buf=CharArray(16384)
   while(sb.length<=2_000_000){val n=r.read(buf);if(n<0)break;sb.append(buf,0,minOf(n,2_000_001-sb.length))};sb.toString()}?:""
  val hm=mutableMapOf<String,String>();c.headerFields.forEach{(k,v)->if(k!=null)hm[k]=v.joinToString(",")}
  return Resp(code,text,hm)}
 fun probe(url:String):Int{ // 播放链接探活：Range 1字节，返回状态码，异常返回-1
  return try{val c=URL(url).openConnection() as HttpURLConnection
   c.connectTimeout=6000;c.readTimeout=6000;c.instanceFollowRedirects=true
   c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
   c.setRequestProperty("Range","bytes=0-0");val code=c.responseCode;runCatching{c.inputStream?.close()};code
  }catch(e:Exception){-1}}
 fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 fun md5(s:String)=MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}
}

/** 平台公开接口：搜索/排行榜/分类/新歌（同落雪思路，播放链接由用户导入音源解析） */
object MusicApi{
 // 网易云榜单 id：热歌/新歌/飙升/原创
 // 各音源排行榜（2026-12-24 接口实测有数据才列）：网易15/QQ13/酷狗5/酷我7
 val chartSources=listOf(
  Triple("wy","网易",listOf("热歌榜" to "3778678","新歌榜" to "3779629","飙升榜" to "19723756","原创榜" to "2884035","说唱榜" to "991319590","电音榜" to "10520166","抖音榜" to "2250011882","国风榜" to "5059642708","ACG榜" to "3001835560","古典榜" to "71384707","民谣榜" to "5059661515","摇滚榜" to "5059633707","Billboard" to "60198","UK榜" to "180106","Oricon" to "60131")),
  Triple("tx","QQ",listOf("热歌榜" to "26","新歌榜" to "27","飙升榜" to "62","原创榜" to "52","流行指数" to "4","内地榜" to "5","DJ舞曲" to "63","国风榜" to "65","动漫榜" to "72","KTV榜" to "101","Billboard" to "108","UK榜" to "107","日本榜" to "105","韩国榜" to "129")),
  Triple("kg","酷狗",listOf("TOP500" to "8888","飙升榜" to "6666","网络红歌" to "23784","DJ热歌" to "24971","说唱榜" to "44412")),
  Triple("kw","酷我",listOf("热歌榜" to "16","新歌榜" to "17","飙升榜" to "93","抖音榜" to "158","先锋榜" to "104","热评榜" to "284","铃声榜" to "292")))
 val charts=chartSources[0].third
 fun search(keyword:String):List<Song>{
  val out=mutableListOf<Song>()
  runCatching{ // 酷狗
   val j=JSONObject(Net.get("http://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=${Net.enc(keyword)}&page=1&pagesize=30&showtype=1"))
   val arr=j.optJSONObject("data")?.optJSONArray("info")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i)
    // 酷狗搜索接口没有 imgurl 字段（2026-12-24 实测），封面靠 album_id 查专辑接口，id 存 raw
    out+=Song(o.optString("hash"),o.optString("songname"),o.optString("singername"),o.optString("album_name"),"kg",o.optInt("duration"),
     o.optString("imgurl").replace("{size}","400"),"128k,320k,flac",o.optString("album_id"))}
  }
  runCatching{ // 网易云
   val j=JSONObject(Net.post("https://music.163.com/api/search/get/web?csrf_token=","s=${Net.enc(keyword)}&type=1&offset=0&limit=30",
    mapOf("Referer" to "https://music.163.com")))
   val arr=j.optJSONObject("result")?.optJSONArray("songs")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val ar=o.optJSONArray("artists")
    out+=Song(o.optLong("id").toString(),o.optString("name"),ar?.optJSONObject(0)?.optString("name")?:"",o.optJSONObject("album")?.optString("name")?:"","wy",
     o.optInt("duration")/1000,o.optJSONObject("album")?.optString("picUrl")?:"","128k,320k,flac")}
  }
  runCatching{ // QQ
   val j=JSONObject(Net.get("https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.song&searchid=1&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=30&w=${Net.enc(keyword)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
    mapOf("Referer" to "https://y.qq.com")))
   val arr=j.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val singer=o.optJSONArray("singer")?.optJSONObject(0)?.optString("name")?:""
    val mid=o.optString("mid");if(mid.isEmpty())continue
    val albMid=o.optJSONObject("album")?.optString("mid")?:""
    out+=Song(mid,o.optString("name"),singer,o.optJSONObject("album")?.optString("name")?:"","tx",o.optInt("interval"),
     if(albMid.isEmpty())"" else "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albMid.jpg","128k,320k,flac",
     JSONObject().put("songmid",mid).put("strMediaMid",o.optJSONObject("file")?.optString("media_mid")?:"").toString())}
  }
  return out.distinctBy{it.name+"|"+it.singer}.take(60)
 }
 fun chart(id:String):List<Song>{
  val j=JSONObject(Net.get("https://music.163.com/api/playlist/detail?id=$id",mapOf("Referer" to "https://music.163.com")))
  val arr=j.optJSONObject("result")?.optJSONArray("tracks")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until minOf(arr.length(),500)){val o=arr.getJSONObject(i);val ar=o.optJSONArray("artists")
   out+=Song(o.optLong("id").toString(),o.optString("name"),ar?.optJSONObject(0)?.optString("name")?:"",o.optJSONObject("album")?.optString("name")?:"","wy",
    o.optInt("duration")/1000,o.optJSONObject("album")?.optString("picUrl")?:"","128k,320k,flac","",
    o.optJSONObject("album")?.optLong("publishTime")?:0L)}
  return out
 }
 // 榜单目录自动识别（2026-12-24 实测）：网易/QQ/酷狗有目录接口直接拉全；
 // 酷我无目录接口，并行探测 id 1..400（rn=1），只收有歌且 90 天内更新的，过滤测试/MV/相声等。
 // 结果缓存 7 天；目录拉不到回退静态表。每个音源榜单不一样，靠目录自动添加不写死。
 fun chartCatalog(c:Context,source:String):List<Pair<String,String>>{
  val key="chartcat_$source";val raw=Store.getStr(c,key)
  if(raw.isNotEmpty()){val parts=raw.split("\n",limit=2)
   if(parts.size==2&&(System.currentTimeMillis()-parts[0].toLongOrNull()!!)<7L*24*3600*1000){
    val a=JSONArray(parts[1]);if(a.length()>0)return List(a.length()){val o=a.getJSONObject(it);o.optString("n") to o.optString("i")}}}
  val list=runCatching{when(source){
   "wy"->catalogWy()
   "tx"->catalogTx()
   "kg"->catalogKg()
   "kw"->catalogKw()
   else->emptyList()}}.getOrDefault(emptyList())
   .filter{it.first.isNotBlank()&&it.second.isNotBlank()}.distinctBy{it.second}
  if(list.isEmpty())return chartSources.firstOrNull{it.first==source}?.third?:emptyList()
  val sorted=list.sortedBy{when{
   it.first.contains("热歌")||it.first=="TOP500"->0
   it.first.contains("新歌")->1
   it.first.contains("飙升")->2
   else->3}}
  val a=JSONArray();sorted.forEach{a.put(JSONObject().put("n",it.first).put("i",it.second))}
  Store.putStr(c,key,System.currentTimeMillis().toString()+"\n"+a.toString())
  return sorted}
 private fun catalogWy():List<Pair<String,String>>{
  val j=JSONObject(Net.get("https://music.163.com/api/toplist",mapOf("Referer" to "https://music.163.com")))
  val arr=j.optJSONArray("list")?:JSONArray();val out=mutableListOf<Pair<String,String>>()
  for(i in 0 until arr.length()){val o=arr.getJSONObject(i)
   out+=o.optString("name").removePrefix("网易云") to o.optLong("id").toString()}
  return out}
 private fun catalogTx():List<Pair<String,String>>{
  val data="{\"comm\":{\"ct\":24},\"toplist\":{\"module\":\"musicToplist.ToplistInfoServer\",\"method\":\"GetAll\",\"param\":{}}}"
  val j=JSONObject(Net.get("https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data="+Net.enc(data),mapOf("Referer" to "https://y.qq.com")))
  val groups=j.optJSONObject("toplist")?.optJSONObject("data")?.optJSONArray("group")?:JSONArray()
  val out=mutableListOf<Pair<String,String>>()
  for(g in 0 until groups.length()){val tops=groups.getJSONObject(g).optJSONArray("toplist")?:continue
   for(i in 0 until tops.length()){val o=tops.getJSONObject(i)
    out+=o.optString("title") to o.optInt("topId").toString()}}
  return out}
 private fun catalogKg():List<Pair<String,String>>{
  val j=JSONObject(Net.get("http://mobilecdnbj.kugou.com/api/v3/rank/list?version=9108&plat=0&showtype=2&parentid=0&apiver=6&area_code=1&with_res_tag=0"))
  val arr=j.optJSONObject("data")?.optJSONArray("info")?:JSONArray();val out=mutableListOf<Pair<String,String>>()
  fun walk(a:JSONArray){for(i in 0 until a.length()){val o=a.getJSONObject(i)
   out+=o.optString("rankname") to o.optInt("rankid").toString()
   o.optJSONArray("children")?.let{walk(it)}}}
  walk(arr);return out}
 private fun catalogKw():List<Pair<String,String>>{
  val cut=java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date(System.currentTimeMillis()-90L*24*3600*1000))
  val pool=java.util.concurrent.Executors.newFixedThreadPool(24)
  val bad=listOf("测试","置灰","MV","相声","佛","子榜")
  val futures=(1..400).map{id->pool.submit<Pair<String,String>?>{
   runCatching{val j=JSONObject(Net.get("http://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=0&rn=1&type=bang&data=content&id=$id&show_copyright_off=1&pcmp4=1&isbang=1",timeout=8000))
    val name=j.optString("name");val pub=j.optString("pub")
    if((j.optJSONArray("musiclist")?.length()?:0)>0&&pub>=cut&&bad.none{name.contains(it)})
     name.removePrefix("酷我") to id.toString() else null}.getOrNull()}}
  val out=futures.mapNotNull{runCatching{it.get()}.getOrNull()}
  pool.shutdown();return out}
 fun chartBy(source:String,id:String):List<Song>{
  return when(source){
   "tx"->chartTx(id)
   "kg"->chartKg(id)
   "kw"->chartKw(id)
   else->chart(id)}}
 private fun chartTx(id:String):List<Song>{
  val j=JSONObject(Net.get("https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?g_tk=5381&uin=0&format=json&inCharset=utf-8&outCharset=utf-8&notice=0&platform=h5&needNewCode=1&tpl=3&page=detail&type=top&topid=$id",mapOf("Referer" to "https://y.qq.com")))
  val arr=j.optJSONArray("songlist")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until minOf(arr.length(),500)){val o=arr.getJSONObject(i).optJSONObject("data")?:continue
   val mid=o.optString("songmid");if(mid.isEmpty())continue
   out+=Song(mid,o.optString("songname"),o.optJSONArray("singer")?.optJSONObject(0)?.optString("name")?:"",o.optString("albumname"),"tx",
    o.optInt("interval"),if(o.optString("albummid").isEmpty())"" else "https://y.gtimg.cn/music/photo_new/T002R300x300M000${o.optString("albummid")}.jpg","128k,320k,flac",
    JSONObject().put("songmid",mid).put("strMediaMid",o.optString("strMediaMid")).put("albumMid",o.optString("albummid")).toString())}
  return out}
 private fun chartKg(id:String):List<Song>{
  val j=JSONObject(Net.get("http://mobilecdnbj.kugou.com/api/v3/rank/song?version=9108&ranktype=2&plat=0&pagesize=500&area_code=1&page=1&rankid=$id&with_res_tag=0&show_portrait_mv=1"))
  val arr=j.optJSONObject("data")?.optJSONArray("info")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until minOf(arr.length(),500)){val o=arr.getJSONObject(i);val hash=o.optString("hash");if(hash.isEmpty())continue
   out+=Song(hash,o.optString("songname"),o.optJSONArray("authors")?.optJSONObject(0)?.optString("author_name")?:"","","kg",
    o.optInt("duration"),o.optString("album_sizable_cover").replace("{size}","240"),"128k,320k,flac")}
  return out}
 private fun chartKw(id:String):List<Song>{
  val j=JSONObject(Net.get("http://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=0&rn=500&type=bang&data=content&id=$id&show_copyright_off=1&pcmp4=1&isbang=1"))
  val arr=j.optJSONArray("musiclist")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until minOf(arr.length(),500)){val o=arr.getJSONObject(i);val sid=o.optString("id");if(sid.isEmpty())continue
   out+=Song(sid,o.optString("name"),o.optString("artist"),o.optString("album"),"kw",
    o.optString("song_duration").toIntOrNull()?:o.optString("duration").toIntOrNull()?:0,"","128k,320k,flac")}
  return out}
 // 歌词多源（2026-12-24 桌面实测）：旧版只取网易，酷狗/QQ 来源歌曲全无歌词。
 // 实测可用：网易直取、酷狗 lyrics.kugou.com 搜索+下载(base64 lrc)；QQ 标准接口按 mid 直取
 // (nobase64，失败再 base64 解)；酷我歌词接口实测失效，不直取、走跨源匹配。
 private fun lyricWy(id:String):String{
  val j=JSONObject(Net.get("https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1",mapOf("Referer" to "https://music.163.com"),8000))
  val t=j.optJSONObject("lrc")?.optString("lyric")?:""
  return if(t.isNotBlank())t else j.optJSONObject("tlyric")?.optString("lyric")?:""}
 private fun lyricKg(song:Song):String{
  val kw=Net.enc((song.singer+" "+song.name).trim())
  val j=JSONObject(Net.get("http://lyrics.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$kw&duration=${song.duration*1000}&hash=${song.id}",timeout=8000))
  val cand=j.optJSONArray("candidates")?.optJSONObject(0)?:return ""
  val d=JSONObject(Net.get("http://lyrics.kugou.com/download?ver=1&client=pc&id=${cand.optString("id")}&accesskey=${cand.optString("accesskey")}&fmt=lrc&charset=utf8",timeout=8000))
  val b64=d.optString("content");if(b64.isEmpty())return ""
  return String(android.util.Base64.decode(b64,android.util.Base64.DEFAULT),Charsets.UTF_8)}
 private fun lyricTx(mid:String):String{
  val t=Net.get("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&format=json&nobase64=1&g_tk=5381",
   mapOf("Referer" to "https://y.qq.com"),8000)
  val raw=runCatching{JSONObject(t).optString("lyric")}.getOrDefault("")
  if(raw.contains("["))return raw
  return runCatching{String(android.util.Base64.decode(raw,android.util.Base64.DEFAULT),Charsets.UTF_8)}.getOrDefault("")}
 private fun lyricDirect(song:Song):String=runCatching{when(song.source){
   "wy"->lyricWy(song.id)
   "kg"->lyricKg(song)
   "tx"->lyricTx(runCatching{JSONObject(song.raw).optString("songmid")}.getOrDefault("").ifEmpty{song.id})
   else->""}}.getOrDefault("")
 private fun cleanName(n:String)=n.replace(Regex("[（(\\[【].*?[）)\\]】]"),"").trim()
 // 封面补图（2026-12-24 实测根因）：酷狗搜索无 imgurl、酷我榜单无封面字段，
 // 播放页只能显示占位粒子。顺序：已有封面→酷狗专辑接口(album_id)→跨源同名同歌手匹配。
 fun validCover(u:String)=u.startsWith("http")&&!u.contains("M000.jpg")&&!u.contains("{size}")
 fun cover(song:Song):String{
  if(validCover(song.cover))return song.cover
  if(song.source=="kg"&&song.raw.isNotEmpty()&&song.raw.all{it.isDigit()}){
   val u=runCatching{JSONObject(Net.get(
    "http://mobilecdn.kugou.com/api/v3/album/info?albumid=${song.raw}",timeout=8000))
    .optJSONObject("data")?.optString("imgurl")?.replace("{size}","400")?:""}.getOrDefault("")
   if(validCover(u))return u}
  val queries=listOf(song.name+" "+song.singer,cleanName(song.name)+" "+song.singer).distinct()
  for(q in queries){
   val cands=runCatching{search(q)}.getOrDefault(emptyList())
    .filter{it.name==song.name||cleanName(it.name)==cleanName(song.name)}
    .sortedBy{if(song.duration>0&&it.duration>0)kotlin.math.abs(it.duration-song.duration) else 9999}
   // 酷狗候选封面为空但带 album_id，递归走专辑接口（只一层，候选已带封面或 album_id）
   for(alt in cands){if(validCover(alt.cover))return alt.cover
    if(alt.source=="kg"&&alt.raw.isNotEmpty()&&alt.raw.all{it.isDigit()}){
     val u=runCatching{JSONObject(Net.get(
      "http://mobilecdn.kugou.com/api/v3/album/info?albumid=${alt.raw}",timeout=8000))
      .optJSONObject("data")?.optString("imgurl")?.replace("{size}","400")?:""}.getOrDefault("")
     if(validCover(u))return u}}
  }
  return ""
 }
 fun lyric(song:Song):String{
  val direct=lyricDirect(song);if(direct.isNotBlank())return direct
  // 跨源兜底：同名同歌手换平台取歌词；时长接近优先，最多试 4 首
  val queries=listOf(song.name+" "+song.singer,cleanName(song.name)+" "+song.singer).distinct()
  for(q in queries){
   val cands=runCatching{search(q)}.getOrDefault(emptyList())
    .filter{it.key!=song.key&&(it.name==song.name||cleanName(it.name)==cleanName(song.name))}
    .sortedBy{if(song.duration>0&&it.duration>0)kotlin.math.abs(it.duration-song.duration) else 9999}
    .distinctBy{it.key}.take(4)
   for(alt in cands){val t=lyricDirect(alt);if(t.isNotBlank())return t}
  }
  return ""
 }
}

object Store{
 private fun prefs(c:Context)=c.getSharedPreferences("wmusic",Context.MODE_PRIVATE)
 private fun getList(c:Context,k:String):MutableList<Song>{
  val s=prefs(c).getString(k,"[]")?:"[]";val a=JSONArray(s);val out=mutableListOf<Song>()
  for(i in 0 until a.length())out+=Song.from(a.getJSONObject(i));return out}
 private fun putList(c:Context,k:String,l:List<Song>){val a=JSONArray();l.forEach{a.put(it.toJson())};prefs(c).edit().putString(k,a.toString()).apply()}
 // 收藏进私有数据库（AI大脑），清缓存不删；prefs 留镜像双保险
 fun fav(c:Context)=Brain.fav(c)
 fun setFav(c:Context,l:List<Song>){Brain.setFav(c,l);putList(c,"fav",l)}
 fun downloads(c:Context)=getList(c,"dl");fun setDownloads(c:Context,l:List<Song>)=putList(c,"dl",l)
 fun heard(c:Context)=getList(c,"heard");fun addHeard(c:Context,s:Song){val l=heard(c);l.removeAll{it.key==s.key};l.add(0,s);putList(c,"heard",l.take(200))}
 fun history(c:Context):MutableList<String>{val a=JSONArray(prefs(c).getString("hist","[]"));return MutableList(a.length()){a.optString(it)}}
 fun addHistory(c:Context,q:String){val l=history(c);l.remove(q);l.add(0,q);val a=JSONArray();l.take(20).forEach{a.put(it)};prefs(c).edit().putString("hist",a.toString()).apply()}
 fun clearHistory(c:Context){prefs(c).edit().remove("hist").apply()}
 fun playlists(c:Context):MutableList<Playlist>{
  val a=JSONArray(prefs(c).getString("pl","[]"));val out=mutableListOf<Playlist>()
  for(i in 0 until a.length()){val o=a.getJSONObject(i);val sa=o.optJSONArray("songs")?:JSONArray()
   out+=Playlist(o.optString("name"),MutableList(sa.length()){Song.from(sa.getJSONObject(it))})}
  return out}
 fun setPlaylists(c:Context,l:List<Playlist>){val a=JSONArray();l.forEach{p->val sa=JSONArray();p.songs.forEach{sa.put(it.toJson())};a.put(JSONObject().put("name",p.name).put("songs",sa))}
  prefs(c).edit().putString("pl",a.toString()).apply()}
 fun getStr(c:Context,k:String,d:String="")=prefs(c).getString(k,d)?:d
 fun putStr(c:Context,k:String,v:String){prefs(c).edit().putString(k,v).apply()}
 fun putStrSync(c:Context,k:String,v:String){prefs(c).edit().putString(k,v).commit()}
 fun downloadFile(c:Context,s:Song):File{val d=File(c.filesDir,"music");d.mkdirs();return File(d,s.key.replace(":","_")+".audio")}
 fun downloadDirUri(c:Context)=getStr(c,"dl_dir_uri")
 fun setDownloadDirUri(c:Context,v:String)=putStrSync(c,"dl_dir_uri",v)
 fun downloadUri(c:Context,s:Song)=getStr(c,"dl_uri_"+s.key)
 fun setDownloadUri(c:Context,s:Song,v:String)=putStrSync(c,"dl_uri_"+s.key,v)
 fun clearDownloadUri(c:Context,s:Song){prefs(c).edit().remove("dl_uri_"+s.key).apply()}
}
