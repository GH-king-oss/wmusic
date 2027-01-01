package com.wmusic.app
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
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
/** 组队时长门(0.3.315用户定版):出歌单时就筛选,几秒/十几秒的片段不收入
 * 自动队列(成品组队/decide/金池/续批)。阈值:普通类<45秒不入队——正常短歌
 * (儿歌/抖音片段/朋克小品)绝大多数>=60秒,45秒留足余量不误杀;特殊类
 * (儿歌/助眠/ASMR/播客/白噪音/胎教/戏曲/深夜电台)本身有短素材,<20秒才拦;
 * 时长未知(0)放行,靠解析时提示音频拦截兜底;电台(dt)不拦。
 * 用户显式点选的歌(搜索/榜单/收藏/下载点播)不走此门,只拦自动组队。 */
object QueueGate{
 private val shortOkCats=setOf("儿歌亲子","助眠","ASMR/音效素材","播客/有声内容",
  "白噪音/环境音","胎教/孕产","戏曲/传统曲艺","深夜电台","冥想/瑜伽/正念")
 fun tooShort(song:Song,cat:String=""):Boolean{
  if(song.source=="dt"||song.duration<=0)return false
  val floor=if(cat in shortOkCats)20 else 45
  return song.duration<floor}
}

/** 提示音频识别(0.3.315用户定版:屏蔽,换线路,换平台):酷我等账号过期/失败时
 * 返回的不是这首歌,而是一段合法提示音频(时长十几秒/约24秒、体积几十KB、
 * 元数据时长数分钟、部分URL含/lx/resource/)。旧链路只判链接通就当成功出声
 * 还记成功进缓存清冷却。现组合判定,任一强证据成立即判提示音频:
 * 1)已知提示路径+/lx/resource/且体积<600KB(或体积未知时读到尾<600KB);
 * 2)体积与元数据严重不符:平均码率<20kbps且体积<500KB(正常歌最低64kbps
 *   也有三倍余量,短歌按自身元数据算不误杀);
 * 3)MP3帧码率估时长<=40秒且元数据>=90秒且估时长<元数据35%且体积<800KB;
 * 4)元数据未知时体积<100KB且估时长<=40秒(正常整首歌不可能这么小)。
 * 探活超时/体积未知且无已知路径时不判(不拖秒播、不误杀),只认实测证据。 */
object NoticeGuard{
 fun knownPath(url:String)=url.contains("/lx/resource/")
 fun isNotice(url:String,finalUrl:String,totalBytes:Long,bitrateKbps:Int,metaSec:Int):Boolean{
  if(totalBytes<=0)return false
  if((knownPath(url)||knownPath(finalUrl))&&totalBytes<600_000)return true
  if(metaSec>=45&&totalBytes<500_000&&totalBytes<metaSec*2500L)return true
  val estSec=if(bitrateKbps>0)totalBytes*8/(bitrateKbps*1000L) else -1L
  if(estSec in 1..40&&metaSec>=90&&estSec*100<metaSec*35L&&totalBytes<800_000)return true
  if(metaSec<=0&&totalBytes<100_000&&estSec in 1..40)return true
  return false}
}
data class Playlist(val name:String,val songs:MutableList<Song>)

/** 阶段面包屑：native 闪退无 crash.log 时，关于页看最后一步定位。同步落盘。 */
object Stage{
 // 异步单线程落盘：旧版同步读改写 stage.log，播放/切歌在主线程调用即卡顿；消息截断防日志膨胀
 private val exec=java.util.concurrent.Executors.newSingleThreadExecutor{r->Thread(r,"stage-log").apply{isDaemon=true}}
 fun log(c:Context,msg:String){val app=c.applicationContext;val line=
  java.text.SimpleDateFormat("HH:mm:ss").format(java.util.Date())+" "+msg.take(500)+"\n"
  runCatching{exec.execute{runCatching{val f=File(app.filesDir,"stage.log")
   if(f.length()>8192){val old=f.readText().takeLast(3000);f.writeText(old)}
   f.appendText(line)}}}}
 fun tail(c:Context,n:Int=6):String=runCatching{
  val f=File(c.filesDir,"stage.log");if(!f.exists())return@runCatching ""
  val bytes=ByteArray(8192);var read=0
  java.io.RandomAccessFile(f,"r").use{raf->val start=maxOf(0L,raf.length()-8192);raf.seek(start)
   while(read<bytes.size){val r=raf.read(bytes,read,bytes.size-read);if(r<0)break;read+=r}}
  String(bytes,0,read,Charsets.UTF_8).lines().filter{it.isNotBlank()}.takeLast(n).joinToString("\n")}.getOrDefault("")
}

object Net{
 init{System.setProperty("http.keepAlive","true");System.setProperty("http.maxConnections","8")}
 // DNS预热+连接复用：开App后台先解析各平台域名，首歌不付DNS冷启动
 fun preheat(){Thread{listOf("music.163.com","c.y.qq.com","u.y.qq.com","y.gtimg.cn",
  "mobilecdn.kugou.com","mobilecdnbj.kugou.com","lyrics.kugou.com","kbangserver.kuwo.cn",
  "pd.musicapp.migu.cn","api.qishui.com")
  .forEach{runCatching{java.net.InetAddress.getAllByName(it)}}}.apply{isDaemon=true;name="dns-preheat"}.start()}
 fun get(url:String,headers:Map<String,String> =emptyMap(),timeout:Int=12000):String{
  val c=URL(url).openConnection() as HttpURLConnection
  c.connectTimeout=timeout;c.readTimeout=timeout;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  headers.forEach{(k,v)->c.setRequestProperty(k,v)}
  val ins=if(c.responseCode in 200..299)c.inputStream else c.errorStream
  return ins?.bufferedReader(Charsets.UTF_8)?.use{r->val sb=StringBuilder();val buf=CharArray(16384)
   while(sb.length<=4_000_000){val n=r.read(buf);if(n<0)break;sb.append(buf,0,minOf(n,4_000_001-sb.length))};sb.toString()}?:""
 }
 // 有上限读取：音源脚本导入专用。旧版 readText 无上限，链接返回大文件/本地选错大文件直接 OOM 闪退
 fun getLimited(url:String,maxChars:Int,timeout:Int=20000):String{
  require(url.startsWith("http://")||url.startsWith("https://")){"音源链接须以 http(s):// 开头"}
  val c=URL(url).openConnection() as HttpURLConnection
  c.connectTimeout=timeout;c.readTimeout=timeout;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  val code=c.responseCode;require(code in 200..299){"下载音源失败 HTTP $code"}
  return c.inputStream.bufferedReader(Charsets.UTF_8).use{r->val sb=StringBuilder();val buf=CharArray(16384)
   while(true){val n=r.read(buf);if(n<0)break;sb.append(buf,0,n)
    require(sb.length<=maxChars){"音源脚本过大（超过${maxChars/1000000}MB）"}};sb.toString()}}
 fun post(url:String,body:String,headers:Map<String,String> =emptyMap(),timeout:Int=12000):String{
  val c=URL(url).openConnection() as HttpURLConnection
  c.requestMethod="POST";c.doOutput=true;c.connectTimeout=timeout;c.readTimeout=timeout
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  c.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
  headers.forEach{(k,v)->c.setRequestProperty(k,v)}
  c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}
  val ins=if(c.responseCode in 200..299)c.inputStream else c.errorStream
  return ins?.bufferedReader(Charsets.UTF_8)?.use{r->val sb=StringBuilder();val buf=CharArray(16384)
   while(sb.length<=4_000_000){val n=r.read(buf);if(n<0)break;sb.append(buf,0,minOf(n,4_000_001-sb.length))};sb.toString()}?:""
 }
 @Volatile var lastContentType:String=""
 fun bytes(url:String,headers:Map<String,String> =emptyMap(),max:Int=100*1024*1024,range:String?=null,timeoutMs:Int=12000,readTimeoutMs:Int=30000,shouldContinue:()->Boolean={true}):ByteArray{
  val c=URL(url).openConnection() as HttpURLConnection
  try{
  c.connectTimeout=timeoutMs;c.readTimeout=readTimeoutMs;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  if(range!=null)c.setRequestProperty("Range",range)
  headers.forEach{(k,v)->c.setRequestProperty(k,v)}
  val code=c.responseCode;lastContentType=c.contentType?:"";require(code in 200..299){"HTTP $code"}
  if(range==null&&c.contentLengthLong>max)throw IllegalStateException("文件过大（超过${max/1024/1024}MB）")
  val out=java.io.ByteArrayOutputStream();val buf=ByteArray(65536)
  c.inputStream.use{ins->while(true){if(!shouldContinue())throw IllegalStateException("cancelled")
   val n=ins.read(buf);if(n<0)break
   // 超上限明确报错而非静默截断：下载截断文件会播残曲/报错循环
   require(out.size()+n<=max){"文件过大（超过${max/1024/1024}MB）"}
   out.write(buf,0,n)}}
  return out.toByteArray()
  }finally{c.disconnect()}
 }
 // 多链叠加加速:4条Range分段并行拉同一文件拼装(CDN单链限速时叠加带宽);
 // 不支持Range/长度未知/分段失败自动回退单链;shouldContinue=false立即放弃不抢切歌带宽
 fun bytesMulti(url:String,max:Int=24*1024*1024,parts:Int=4,shouldContinue:()->Boolean={true}):ByteArray{
  val total=runCatching{
   val c=URL(url).openConnection() as HttpURLConnection
   try{c.connectTimeout=4000;c.readTimeout=4000;c.instanceFollowRedirects=true
    c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
    c.setRequestProperty("Range","bytes=0-0");val code=c.responseCode;lastContentType=c.contentType?:""
    val cr=c.getHeaderField("Content-Range")?:""
    runCatching{(if(code in 200..399)c.inputStream else c.errorStream)?.close()}
    if(code!=206)0L else cr.substringAfterLast('/').toLongOrNull()?:0L
   }finally{c.disconnect()}}.getOrDefault(0L)
  if(total<=1024*1024||total>max)return bytes(url,max=max,shouldContinue=shouldContinue)
  val n=parts.coerceIn(2,6);val seg=(total+n-1)/n
  val pool=java.util.concurrent.Executors.newFixedThreadPool(n)
  try{
   val futs=(0 until n).map{i->pool.submit<ByteArray>{
    val start=i*seg;val end=minOf(total-1,start+seg-1)
    val c=URL(url).openConnection() as HttpURLConnection
    try{c.connectTimeout=5000;c.readTimeout=20000;c.instanceFollowRedirects=true
     c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
     c.setRequestProperty("Range","bytes=$start-$end")
     require(c.responseCode==206){"range unsupported"}
     val out=java.io.ByteArrayOutputStream();val buf=ByteArray(65536)
     c.inputStream.use{ins->while(true){if(!shouldContinue())throw IllegalStateException("cancelled")
      val r=ins.read(buf);if(r<0)break;out.write(buf,0,r)}}
     val b=out.toByteArray();require(b.size.toLong()==end-start+1){"segment short"};b
    }finally{c.disconnect()}}}
   val out=java.io.ByteArrayOutputStream(total.toInt())
   futs.forEach{out.write(it.get(60,java.util.concurrent.TimeUnit.SECONDS))}
   val b=out.toByteArray();require(b.size.toLong()==total){"multi size mismatch"};return b
  }catch(e:Exception){
   if(!shouldContinue())throw e
   return bytes(url,max=max,shouldContinue=shouldContinue) // 多链失败回退单链,不因加速反而播不了;切歌后不许回退成僵尸整首下载抢带宽
  }finally{pool.shutdownNow()}
 }
 data class Resp(val code:Int,val text:String,val headers:Map<String,String>,val url:String="")
 fun request(url:String,method:String,body:String,headers:Map<String,String>,timeout:Int):Resp=
  requestCancellable(url,method,body,headers,timeout){}
 // 真取消版:连接一建好就回调注册,切歌/竞速败者可直接disconnect断开,不等返回堵连接池
 fun requestCancellable(url:String,method:String,body:String,headers:Map<String,String>,timeout:Int,
   deadlineAt:Long=0L,onConn:(HttpURLConnection)->Unit):Resp{
  val c=URL(url).openConnection() as HttpURLConnection
  runCatching{onConn(c)}
  // 总时限:readTimeout只是单次读不活跃超时,慢滴响应能把线程占远超竞速预算;
  // 有deadline时连接/读超时与读循环都按剩余预算封顶。
  val remain=if(deadlineAt>0)(deadlineAt-System.currentTimeMillis()).coerceIn(300,timeout.toLong()).toInt() else timeout
  c.connectTimeout=remain;c.readTimeout=remain;c.instanceFollowRedirects=true
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
  headers.forEach{(k,v)->runCatching{c.setRequestProperty(k,v)}}
  if(method=="head")c.requestMethod="HEAD"
  if(method=="post"){c.requestMethod="POST";c.doOutput=true
   if(headers.keys.none{it.equals("Content-Type",true)})c.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
   // 定长发送：默认 chunked 部分音源接口不认（落雪 needle 带 Content-Length），与落雪对齐
   val bytes=body.toByteArray(Charsets.UTF_8);c.setFixedLengthStreamingMode(bytes.size)
   c.outputStream.use{it.write(bytes)}}
  val code=c.responseCode
  val text=if(method=="head")"" else{
   val ins=if(code in 200..299)c.inputStream else c.errorStream
   ins?.bufferedReader(Charsets.UTF_8)?.use{r->val sb=StringBuilder();val buf=CharArray(16384)
    while(sb.length<=2_000_000){
     if(deadlineAt>0&&System.currentTimeMillis()>=deadlineAt){runCatching{c.disconnect()}
      throw java.net.SocketTimeoutException("race deadline")}
     val n=r.read(buf);if(n<0)break;sb.append(buf,0,minOf(n,2_000_001-sb.length))};sb.toString()}?:""}
  val hm=mutableMapOf<String,String>();c.headerFields.forEach{(k,v)->if(k!=null)hm[k]=v.joinToString(",")}
  return Resp(code,text,hm,c.url.toString())}
 data class Probe(val code:Int,val totalBytes:Long=-1L,val bitrateKbps:Int=0,val finalUrl:String="")
 fun probe(url:String,timeoutMs:Int=900):Int=probeAudio(url,timeoutMs).code
 /** 探活升级(0.3.315):Range读头部8KB,同一次请求拿到状态码+总大小
  * (Content-Range总长/Content-Length)+MP3帧平均码率,供提示音频判定;
  * 不多发请求、不等整首,秒播探活预算不变。体积未知且是已知提示路径时
  * 才续读到600KB封顶确认是否小文件(正常歌该路径不存在,不影响秒播)。 */
 fun probeAudio(url:String,timeoutMs:Int=900):Probe{
  return try{val c=URL(url).openConnection() as HttpURLConnection
   c.connectTimeout=timeoutMs;c.readTimeout=timeoutMs;c.instanceFollowRedirects=true
   c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
   c.setRequestProperty("Range","bytes=0-8191");val code=c.responseCode
   val finalUrl=runCatching{c.url.toString()}.getOrDefault(url)
   if(code !in 200..399){runCatching{c.disconnect()};return Probe(code,finalUrl=finalUrl)}
   var total=-1L
   val cr=c.getHeaderField("Content-Range")?:""
   if(cr.contains("/"))total=cr.substringAfterLast('/').trim().toLongOrNull()?:-1L
   if(total<=0&&code==200)total=c.contentLengthLong // 服务器忽略Range回整首长度
   val head=ByteArray(8192);var hn=0;var eof=false
   runCatching{c.inputStream.use{ins->
    while(hn<head.size){val r=ins.read(head,hn,head.size-hn);if(r<0){eof=true;break};hn+=r}
    if(eof&&total<=0)total=hn.toLong()
    else if(total<=0&&(NoticeGuard.knownPath(url)||NoticeGuard.knownPath(finalUrl))){
     // 已知提示路径但无长度头:续读封顶600KB,读到尾=小文件实锤,超了=正常大文件放行
     var got=hn.toLong();val buf=ByteArray(65536)
     while(got<600_000){val r=ins.read(buf);if(r<0){total=got;break};got+=r}}}}
   runCatching{c.disconnect()}
   Probe(code,total,mp3BitrateKbps(head,hn),finalUrl)
  }catch(e:Exception){Probe(-1)}}
 /** MP3头部帧平均码率:跳ID3v2后逐帧走,按帧字节加权平均;非MP3/解析不出回0。
  * 只读头部8KB估算,判定阈值留足余量(见NoticeGuard),VBR开头波动不误杀。 */
 private fun mp3BitrateKbps(b:ByteArray,n:Int):Int{
  var i=0
  if(n>10&&b[0]==0x49.toByte()&&b[1]==0x44.toByte()&&b[2]==0x33.toByte()){
   val sz=((b[6].toInt() and 0x7f) shl 21) or ((b[7].toInt() and 0x7f) shl 14) or
    ((b[8].toInt() and 0x7f) shl 7) or (b[9].toInt() and 0x7f)
   i=10+sz;if(b[5].toInt() and 0x10!=0)i+=10}
  val brV1=intArrayOf(0,32,40,48,56,64,80,96,112,128,160,192,224,256,320)
  val brV2=intArrayOf(0,8,16,24,32,40,48,56,64,80,96,112,128,144,160)
  val srV1=intArrayOf(44100,48000,32000);val srV2=intArrayOf(22050,24000,16000)
  val srV25=intArrayOf(11025,12000,8000)
  var frames=0;var weighted=0L;var bytes=0L;var guard=0
  while(i+4<=n&&guard++<64){
   val h0=b[i].toInt() and 0xff;val h1=b[i+1].toInt() and 0xff
   if(h0!=0xff||(h1 and 0xe0)!=0xe0){i++;continue} // 找帧同步
   val ver=(h1 shr 3) and 3;val layer=(h1 shr 1) and 3
   if(ver==1||layer!=1){i++;continue} // 只认MPEG Layer III
   val h2=b[i+2].toInt() and 0xff
   val brIdx=(h2 shr 4) and 0xf;val srIdx=(h2 shr 2) and 3;val pad=(h2 shr 1) and 1
   if(brIdx==0||brIdx==15||srIdx==3){i++;continue}
   val br=if(ver==3)brV1[brIdx] else brV2[brIdx]
   val sr=when(ver){3->srV1[srIdx];2->srV2[srIdx];else->srV25[srIdx]}
   val frameLen=(if(ver==3)144 else 72)*br*1000/sr+pad
   if(frameLen<24){i++;continue}
   frames++;weighted+=br.toLong()*frameLen;bytes+=frameLen
   i+=frameLen}
  return if(frames>=2&&bytes>0)(weighted/bytes).toInt() else 0}
 /** 电台线路探活(专属通道用,不淘汰):真GET读首部字节,m3u8须含#EXTM3U;
  * 慢台给足超时,探活失败只代表这条线路先不选,不判台死。 */
 fun probeLive(url:String,timeoutMs:Int=8000):Boolean{
  // 手动跟重定向(含https->http降级,HttpURLConnection自动跟随跨协议会停在3xx误判false);
  // 3xx带Location即视为可达并跟一跳,最多3跳,跳满仍3xx+Location也算可达不判死。
  // HLS按全串含.m3u8判定(Hit FM代理地址.m3u8在?后),或内容含#EXTM3U,或Content-Type为mpegurl。
  try{var cur=url;var hops=0
   while(true){
    val c=URL(cur).openConnection() as HttpURLConnection
    c.connectTimeout=timeoutMs;c.readTimeout=timeoutMs;c.instanceFollowRedirects=false
    c.setRequestProperty("User-Agent","Lavf/60.16.100")
    val code=c.responseCode
    if(code in 300..399){
     val loc=c.getHeaderField("Location");runCatching{c.disconnect()}
     if(loc.isNullOrBlank())return false
     if(++hops>3)return true
     cur=URL(URL(cur),loc).toString();continue}
    if(code !in 200..299){runCatching{c.disconnect()};return false}
    val ctype=(c.contentType?:"").lowercase()
    val buf=ByteArray(4096);var n=0
    c.inputStream.use{ins->while(n<buf.size){val r=ins.read(buf,n,buf.size-n);if(r<0)break;n+=r
     if(n>=512)break}}
    runCatching{c.disconnect()}
    if(n<=0)return false
    val head=String(buf,0,n,Charsets.UTF_8)
    return if(url.contains(".m3u8",true)||cur.contains(".m3u8",true)||ctype.contains("mpegurl"))
     head.contains("#EXTM3U") else true}
  }catch(e:Exception){return false}
  return false}
 fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 fun md5(s:String)=MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}
}

/** 平台公开接口：搜索/排行榜/分类/新歌（同落雪思路，播放链接由用户导入音源解析） */
object MusicApi{
 // 网易云榜单 id：热歌/新歌/飙升/原创
 // 各音源排行榜（2026-12-24 接口实测有数据才列）：网易15/QQ13/酷狗5/酷我7
 val chartSources=listOf(
  Triple("wy","网易云",listOf("热歌榜" to "3778678","新歌榜" to "3779629","飙升榜" to "19723756","原创榜" to "2884035","说唱榜" to "991319590","电音榜" to "10520166","抖音榜" to "2250011882","国风榜" to "5059642708","ACG榜" to "3001835560","古典榜" to "71384707","民谣榜" to "5059661515","摇滚榜" to "5059633707","Billboard" to "60198","UK榜" to "180106","Oricon" to "60131")),
  Triple("tx","QQ音乐",listOf("热歌榜" to "26","新歌榜" to "27","飙升榜" to "62","原创榜" to "52","流行指数" to "4","内地榜" to "5","DJ舞曲" to "63","国风榜" to "65","动漫榜" to "72","KTV榜" to "101","Billboard" to "108","UK榜" to "107","日本榜" to "105","韩国榜" to "129")),
  Triple("kg","酷狗音乐",listOf("TOP500" to "8888","飙升榜" to "6666","网络红歌" to "23784","DJ热歌" to "24971","说唱榜" to "44412")),
  Triple("kw","酷我音乐",listOf("热歌榜" to "16","新歌榜" to "17","飙升榜" to "93","抖音榜" to "158","先锋榜" to "104","热评榜" to "284","铃声榜" to "292")))
 val charts=chartSources[0].third
 // 搜索结果内存缓存(10分钟):同关键词重复搜/返回再搜秒出,不再四平台重跑一遍
 private val searchCache=object:LinkedHashMap<String,Pair<Long,List<Song>>>(32,0.75f,true){
  override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Pair<Long,List<Song>>>)=size>32}
 // 缓存键含声明集:启停音源后平台集变了,旧缓存结果含已停用平台/缺新平台,不能复用
 private fun searchKey(keyword:String,page:Int)=
  "$page|${PlatformRegistry.declaredCodes().sorted().joinToString(",")}|$keyword"
 private fun cachedSearch(keyword:String,page:Int):List<Song>?=synchronized(searchCache){
  val k=searchKey(keyword,page);val v=searchCache[k]?:return null
  if(System.currentTimeMillis()-v.first>10*60*1000L){searchCache.remove(k);null}else v.second}
 private fun putSearchCache(keyword:String,page:Int,list:List<Song>){
  if(list.isNotEmpty())synchronized(searchCache){searchCache[searchKey(keyword,page)]=System.currentTimeMillis() to list}}
 /** 只搜JS声明平台(总表24+0.3.313新增):启用源声明什么搜什么,含四平台外的
  * 咪咕mg/汽水qs等;没声明的不搜。旧版jobs写死四平台,mg/qs声明了也永远搜不到,
  * 且只声明mg时allow()对四平台全放行(搜了没声明的、漏了声明的)。
  * 无任何音乐平台声明(脚本未加载/首装)才四平台兜底保出歌;dt/local非音乐不计。
  * 未知声明平台无公开搜索接口:搜JS声明自带歌曲(chartSongs)接通,不编造接口。 */
 private fun searchJobs(keyword:String,page:Int,tmo:Int):List<Pair<String,()->List<Song>>>{
  val declared=PlatformRegistry.declaredCodes()-setOf("dt","local")
  val known=listOf<Pair<String,()->List<Song>>>(
   "kg" to {searchKg(keyword,page,tmo)},"wy" to {searchWy(keyword,page,tmo)},
   "tx" to {searchTx(keyword,page,tmo)},"kw" to {searchKw(keyword,page,tmo)},
   "mg" to {searchMg(keyword,page,tmo)},"qs" to {searchQs(keyword,page,tmo)})
  if(declared.isEmpty())return known.take(4)
  val jobs=known.filter{it.first in declared}.toMutableList()
  (declared-known.map{it.first}.toSet()).sorted().forEach{code->
   jobs+=code to {searchDeclared(code,keyword)}}
  return jobs}
 private fun mergeParts(parts:List<List<Song>>):List<Song>{
  val out=mutableListOf<Song>();var i=0
  while(out.size<90){var added=false
   for(part in parts){part.getOrNull(i)?.let{out+=it;added=true}}
   if(!added)break;i++}
  return out.distinctBy{it.name+"|"+it.singer}.take(60)}
 /** 流式搜索:哪家先回来先回调哪家结果上屏,后续平台回来再合并补齐。
  * 旧版搜索页等齐四平台(最坏10秒)才显示=搜索慢主因;现在首家回来即出结果。 */
 fun searchStreaming(keyword:String,page:Int=1,timeoutMs:Long=8000,onPartial:(List<Song>)->Unit):List<Song>{
  cachedSearch(keyword,page)?.let{onPartial(it);return it}
  val tmo=timeoutMs.coerceIn(1500,12000).toInt()
  val jobs=searchJobs(keyword,page,tmo)
  val pool=java.util.concurrent.Executors.newFixedThreadPool(maxOf(1,jobs.size)){r->Thread(r,"search").apply{isDaemon=true}}
  val cs=java.util.concurrent.ExecutorCompletionService<List<Song>>(pool)
  val futs=jobs.map{cs.submit(java.util.concurrent.Callable<List<Song>>{it.second()})}
  val deadline=System.currentTimeMillis()+timeoutMs
  val parts=mutableListOf<List<Song>>();var done=0;var merged=emptyList<Song>()
  while(done<futs.size){
   val left=deadline-System.currentTimeMillis();if(left<=0)break
   val f=runCatching{cs.poll(left,java.util.concurrent.TimeUnit.MILLISECONDS)}.getOrNull()?:break
   done++;val part=runCatching{f.get()}.getOrDefault(emptyList())
   if(part.isNotEmpty()){parts+=part;merged=mergeParts(parts);runCatching{onPartial(merged)}}}
  futs.forEach{it.cancel(true)};pool.shutdownNow()
  if(done==futs.size)putSearchCache(keyword,page,merged) // 只缓存全部平台齐全的结果,半成品不毒化缓存
  return merged}
 fun search(keyword:String,page:Int=1,timeoutMs:Long=10000,minResults:Int=0,minCovered:Int=0):List<Song>{
  cachedSearch(keyword,page)?.let{return it}
  // 多平台并行竞速:谁先回来先收,够minResults立即返回,不等最慢一家(旧版等齐3家=秒播大敌);
  // 结果三平台轮询交错(旧版酷狗30首排最前,分类take15全是酷狗一家,精准/音源都偏)
  val tmo=timeoutMs.coerceIn(1500,12000).toInt()
  val jobs=searchJobs(keyword,page,tmo)
  val pool=java.util.concurrent.Executors.newFixedThreadPool(maxOf(1,jobs.size)){r->Thread(r,"search").apply{isDaemon=true}}
  val cs=java.util.concurrent.ExecutorCompletionService<List<Song>>(pool)
  val futs=jobs.map{cs.submit(java.util.concurrent.Callable<List<Song>>{it.second()})}
  val deadline=System.currentTimeMillis()+timeoutMs
  val parts=mutableListOf<List<Song>>();var distinct=0;var done=0
  while(done<futs.size){
   val left=deadline-System.currentTimeMillis();if(left<=0)break
   val f=runCatching{cs.poll(left,java.util.concurrent.TimeUnit.MILLISECONDS)}.getOrNull()?:break
   done++;val part=runCatching{f.get()}.getOrDefault(emptyList())
   if(part.isNotEmpty()){parts+=part
    distinct=parts.flatten().distinctBy{it.name+"|"+it.singer}.size
    // 封面补图专用:酷我/酷狗搜索无封面字段,若只数distinct,先回的无封面一家凑够量就截断,
    // 网易带picUrl的结果还没回来=队列多首音符占位根因。minCovered>0时须带封面候选够量才走
    val covered=if(minCovered>0)parts.flatten().count{validCover(it.cover)} else Int.MAX_VALUE
    if(minResults>0&&distinct>=minResults&&covered>=minCovered)break}}
  futs.forEach{it.cancel(true)};pool.shutdownNow()
  val merged=mergeParts(parts)
  if(done==futs.size)putSearchCache(keyword,page,merged)
  return merged
 }
 private fun searchKg(keyword:String,page:Int=1,timeout:Int=12000):List<Song>{
  val out=mutableListOf<Song>()
  runCatching{ // 酷狗
   val j=JSONObject(Net.get("http://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=${Net.enc(keyword)}&page=$page&pagesize=30&showtype=1",timeout=timeout))
   val arr=j.optJSONObject("data")?.optJSONArray("info")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i)
    // 酷狗搜索接口没有 imgurl 字段（2026-12-24 实测），封面靠 album_id 查专辑接口，id 存 raw
    out+=Song(o.optString("hash"),o.optString("songname"),o.optString("singername"),o.optString("album_name"),"kg",o.optInt("duration"),
     o.optString("imgurl").replace("{size}","400"),"128k,320k,flac",o.optString("album_id"))}
  }
  return out}
 private fun searchWy(keyword:String,page:Int=1,timeout:Int=12000):List<Song>{
  val out=mutableListOf<Song>()
  runCatching{ // 网易云
   // 旧POST接口现返回加密串解析不出歌(桌面实测),改GET api/search/get同结构
   val j=JSONObject(Net.get("https://music.163.com/api/search/get?s=${Net.enc(keyword)}&type=1&offset=${(page-1)*30}&limit=30",
    mapOf("Referer" to "https://music.163.com"),timeout))
   val arr=j.optJSONObject("result")?.optJSONArray("songs")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val ar=o.optJSONArray("artists")
    out+=Song(o.optLong("id").toString(),o.optString("name"),ar?.optJSONObject(0)?.optString("name")?:"",o.optJSONObject("album")?.optString("name")?:"","wy",
     o.optInt("duration")/1000,o.optJSONObject("album")?.optString("picUrl")?:"","128k,320k,flac")}
  }
  return out}
 private fun searchTx(keyword:String,page:Int=1,timeout:Int=12000):List<Song>{
  val out=mutableListOf<Song>()
  runCatching{ // QQ
   val j=JSONObject(Net.get("https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.song&searchid=1&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=$page&n=30&w=${Net.enc(keyword)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
    mapOf("Referer" to "https://y.qq.com"),timeout=timeout))
   val arr=j.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val singer=o.optJSONArray("singer")?.optJSONObject(0)?.optString("name")?:""
    val mid=o.optString("mid");if(mid.isEmpty())continue
    val albMid=o.optJSONObject("album")?.optString("mid")?:""
    out+=Song(mid,o.optString("name"),singer,o.optJSONObject("album")?.optString("name")?:"","tx",o.optInt("interval"),
     if(albMid.isEmpty())"" else "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albMid.jpg","128k,320k,flac",
     JSONObject().put("songmid",mid).put("strMediaMid",o.optJSONObject("file")?.optString("media_mid")?:"").toString())}
  }
  return out}
 private fun searchKw(keyword:String,page:Int=1,timeout:Int=12000):List<Song>{
  val out=mutableListOf<Song>()
  runCatching{ // 酷我(桌面实测可用;QQ搜索接口现500,多一家竞速保出歌)
   val j=JSONObject(Net.get("http://search.kuwo.cn/r.s?client=kt&all=${Net.enc(keyword)}&pn=${page-1}&rn=30&uid=794762570&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1&newver=1&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json&vermerge=1&mobi=1",timeout=timeout))
   val arr=j.optJSONArray("abslist")?:JSONArray()
   for(i in 0 until arr.length()){val o=arr.getJSONObject(i)
    val sid=o.optString("MUSICRID").removePrefix("MUSIC_");if(sid.isEmpty())continue
    out+=Song(sid,o.optString("SONGNAME").ifEmpty{o.optString("NAME")},o.optString("ARTIST"),o.optString("ALBUM"),"kw",
     o.optString("DURATION").toIntOrNull()?:0,"","128k,320k,flac")}
  }
  return out}
 /** 咪咕搜索(落雪mg同款公开接口):id=copyrightId,与Lx解析mg分支songmid/copyrightId对齐。 */
 private fun searchMg(keyword:String,page:Int=1,timeout:Int=12000):List<Song>{
  val out=runCatching{parseMg(Net.get(
   "https://pd.musicapp.migu.cn/MIGUM3.0/v1.0/content/search_all.do?text=${Net.enc(keyword)}&pageNo=$page&pageSize=30&isCopyright=1&sort=0&searchSwitch=${Net.enc("{\"song\":1}")}",
   mapOf("channel" to "0146951","Referer" to "https://music.migu.cn/"),timeout))}.getOrDefault(emptyList())
  return out.ifEmpty{searchDeclared("mg",keyword)}}
 internal fun parseMg(json:String):List<Song>{
  val arr=JSONObject(json).optJSONObject("songResultData")?.optJSONArray("result")?:return emptyList()
  val out=mutableListOf<Song>()
  for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
   val cid=o.optString("copyrightId").ifEmpty{o.optString("id")};if(cid.isEmpty())continue
   val singers=o.optJSONArray("singers")
   val singer=(0 until (singers?.length()?:0)).mapNotNull{singers?.optJSONObject(it)?.optString("name")}
    .filter{it.isNotBlank()}.joinToString("、")
   val album=o.optJSONArray("albums")?.optJSONObject(0)
   val img=o.optJSONArray("imgItems")?.optJSONObject(0)?.optString("img")?:""
   val dur=o.optInt("duration").let{if(it>3600)it/1000 else it} // 秒/毫秒两种回法都收
   out+=Song(cid,o.optString("name"),singer,album?.optString("name")?:"","mg",dur,img,"128k,320k,flac")}
  return out}
 /** 汽水搜索(luna公开接口):id=track id,与JS qs声明解析对齐(songmid=id)。
  * 上游PC搜索可能要求签名(a_bogus),未签名空回时不报错、其它平台照常出结果,
  * 并回退搜JS声明自带歌曲;真机若空回即上游风控,不是没接通。 */
 private fun searchQs(keyword:String,page:Int=1,timeout:Int=12000):List<Song>{
  val q="query=${Net.enc(keyword)}&cursor=${(page-1)*20}&search_id=&aid=386088&device_platform=web&channel=pc_web&version_code=100000&version_name=1.0.0"
  for(host in listOf("https://api.qishui.com","https://beta-luna.douyin.com")){
   val out=runCatching{parseQs(Net.get("$host/luna/pc/search/track?$q",
    mapOf("Referer" to "https://www.qishui.com/"),timeout))}.getOrDefault(emptyList())
   if(out.isNotEmpty())return out}
  return searchDeclared("qs",keyword)}
 internal fun parseQs(json:String):List<Song>{
  if(json.isBlank())return emptyList()
  val root=runCatching{JSONObject(json)}.getOrNull()?:return emptyList()
  val data=root.optJSONObject("data")?:root
  val arr=data.optJSONArray("tracks")?:data.optJSONArray("list")
   ?:root.optJSONArray("tracks")?:return emptyList()
  val out=mutableListOf<Song>()
  for(i in 0 until arr.length()){var o=arr.optJSONObject(i)?:continue
   o.optJSONObject("track")?.let{o=it} // 部分回法每条包一层track
   val id=o.optString("id").ifEmpty{o.optLong("id").takeIf{it>0}?.toString()?:""}
   if(id.isEmpty()||id=="0")continue
   val artists=o.optJSONArray("artists")
   val singer=(0 until (artists?.length()?:0)).mapNotNull{artists?.optJSONObject(it)?.optString("name")}
    .filter{it.isNotBlank()}.joinToString("、")
    .ifEmpty{o.optJSONObject("artist")?.optString("name")?:""}
   val album=o.optJSONObject("album")
   val cover=album?.optJSONObject("url_cover")?.optJSONArray("urls")?.optString(0)
    ?:album?.optString("cover")?:""
   val dur=o.optInt("duration").let{if(it>3600)it/1000 else it}
   out+=Song(id,o.optString("name").ifEmpty{o.optString("title")},singer,
    album?.optString("name")?:"","qs",dur,cover,"128k,320k,flac")}
  return out}
 /** 未知声明平台/接口空回兜底:在JS声明自带歌曲里按歌名/歌手匹配,不编造接口。 */
 private fun searchDeclared(code:String,keyword:String):List<Song>{
  val kw=keyword.trim().lowercase();if(kw.isEmpty())return emptyList()
  val words=kw.split(Regex("\\s+")).filter{it.isNotEmpty()}
  return PlatformRegistry.declaredSongs(code)
   .filter{s->words.all{w->s.name.lowercase().contains(w)||s.singer.lowercase().contains(w)}}
   .take(30)}
 // 榜单内存缓存(10分钟):搜索页热门每次进页重拉整榜200首与搜索抢带宽,缓存后秒出不抢
 private val chartCache=object:LinkedHashMap<String,Pair<Long,List<Song>>>(16,0.75f,true){
  override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Pair<Long,List<Song>>>)=size>16}
 private fun cachedChart(key:String):List<Song>?=synchronized(chartCache){
  val v=chartCache[key]?:return null
  if(System.currentTimeMillis()-v.first>10*60*1000L){chartCache.remove(key);null}else v.second}
 private fun putChartCache(key:String,list:List<Song>){
  if(list.isNotEmpty())synchronized(chartCache){chartCache[key]=System.currentTimeMillis() to list}}
 fun chart(id:String,timeout:Int=5000):List<Song>{
  cachedChart("wy|$id")?.let{return it}
  val list=chartWy(id,timeout);putChartCache("wy|$id",list);return list}
 private fun chartWy(id:String,timeout:Int=5000):List<Song>{
  val j=JSONObject(Net.get("https://music.163.com/api/playlist/detail?id=$id",mapOf("Referer" to "https://music.163.com"),timeout))
  val arr=j.optJSONObject("result")?.optJSONArray("tracks")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val ar=o.optJSONArray("artists") // 源多少首列多少,不截断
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
  if(raw.isNotEmpty()){val cached=runCatching{val parts=raw.split("\n",limit=2)
   val ts=parts.getOrNull(0)?.toLongOrNull()?:0L
   if(parts.size==2&&System.currentTimeMillis()-ts<7L*24*3600*1000){
    val a=JSONArray(parts[1]);List(a.length()){val o=a.getJSONObject(it);o.optString("n") to o.optString("i")}}
   else emptyList()}.getOrDefault(emptyList())
   if(cached.isNotEmpty())return cached}
  // 自动识别的新平台(咪咕/汽水/电台等):子目录来自JS声明/电台分类,不写死
  val declared=PlatformRegistry.all(c).firstOrNull{it.code==source}
  if(source !in listOf("wy","tx","kg","kw"))
   return declared?.charts?:emptyList()
  val list=runCatching{when(source){
   "wy"->catalogWy()
   "tx"->catalogTx()
   "kg"->catalogKg()
   "kw"->catalogKw()
   else->emptyList()}}.getOrDefault(emptyList())
   .filter{it.first.isNotBlank()&&it.second.isNotBlank()}.distinctBy{it.second}
  if(list.isEmpty())return declared?.charts?.ifEmpty{null}
   ?:chartSources.firstOrNull{it.first==source}?.third?:emptyList()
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
  // 总截止20秒：旧版每个future各等20秒，串行get最坏拖数分钟
  val deadline=System.currentTimeMillis()+20000
  val out=futures.mapNotNull{f->val left=deadline-System.currentTimeMillis()
   if(left<=0)null else runCatching{f.get(left,java.util.concurrent.TimeUnit.MILLISECONDS)}.getOrNull()}
  pool.shutdownNow();return out}
 fun chartBy(source:String,id:String):List<Song>{
  cachedChart("$source|$id")?.let{return it}
  val list=when(source){
   "tx"->chartTx(id)
   "kg"->chartKg(id)
   "kw"->chartKw(id)
   "dt"->RadioStations.songs(id) // 电台子目录=分类,点播直播流
   "wy"->chart(id)
   else->emptyList()} // 未知平台歌曲走chartByCtx读JS声明
  putChartCache("$source|$id",list);return list}
 fun chartByCtx(c:Context,source:String,id:String):List<Song>{
  if(source=="dt"){RadioStations.stations(c);return chartBy(source,id)}
  if(source in listOf("wy","tx","kg","kw"))return chartBy(source,id)
  // 定版:无子目录平台不进排行榜列表(无「推荐」子目录),只参加搜索;
  // 能走到这里的自动平台必带声明子目录,按子目录取歌/搜索兜底
  val declared=PlatformRegistry.all(c).firstOrNull{it.code==source}
  val songs=declared?.chartSongs?.get(id)
  if(!songs.isNullOrEmpty())return songs
  // 声明了子目录但没带歌曲的咪咕/汽水:按子目录名搜索兜底,不空屏
  if(source=="mg"||source=="qs")return recommend(source,id)
  return emptyList()}
 /** 声明平台推荐:该平台搜索热歌/流行,接口空回时回退JS声明自带歌曲。 */
 private fun recommend(source:String,keyword:String="热歌"):List<Song>{
  val kw=keyword.ifBlank{"热歌"}
  val out=when(source){
   "mg"->searchMg(kw,1,8000)
   "qs"->searchQs(kw,1,8000)
   else->searchDeclared(source,kw)}
  if(out.isNotEmpty())return out.distinctBy{it.name+"|"+it.singer}.take(50)
  val alt=when(source){
   "mg"->searchMg("流行",1,8000)
   "qs"->searchQs("流行",1,8000)
   else->emptyList()}
  return (alt+PlatformRegistry.declaredSongs(source))
   .distinctBy{it.name+"|"+it.singer}.take(50)}
 private fun chartTx(id:String):List<Song>{
  val j=JSONObject(Net.get("https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?g_tk=5381&uin=0&format=json&inCharset=utf-8&outCharset=utf-8&notice=0&platform=h5&needNewCode=1&tpl=3&page=detail&type=top&topid=$id",mapOf("Referer" to "https://y.qq.com")))
  val arr=j.optJSONArray("songlist")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until arr.length()){val o=arr.getJSONObject(i).optJSONObject("data")?:continue
   val mid=o.optString("songmid");if(mid.isEmpty())continue
   out+=Song(mid,o.optString("songname"),o.optJSONArray("singer")?.optJSONObject(0)?.optString("name")?:"",o.optString("albumname"),"tx",
    o.optInt("interval"),if(o.optString("albummid").isEmpty())"" else "https://y.gtimg.cn/music/photo_new/T002R300x300M000${o.optString("albummid")}.jpg","128k,320k,flac",
    JSONObject().put("songmid",mid).put("strMediaMid",o.optString("strMediaMid")).put("albumMid",o.optString("albummid")).toString())}
  return out}
 private fun chartKg(id:String):List<Song>{
  val j=JSONObject(Net.get("http://mobilecdnbj.kugou.com/api/v3/rank/song?version=9108&ranktype=2&plat=0&pagesize=1000&area_code=1&page=1&rankid=$id&with_res_tag=0&show_portrait_mv=1"))
  val arr=j.optJSONObject("data")?.optJSONArray("info")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val hash=o.optString("hash");if(hash.isEmpty())continue
   out+=Song(hash,o.optString("songname"),o.optJSONArray("authors")?.optJSONObject(0)?.optString("author_name")?:"","","kg",
    o.optInt("duration"),o.optString("album_sizable_cover").replace("{size}","240"),"128k,320k,flac")}
  return out}
 private fun chartKw(id:String):List<Song>{
  val j=JSONObject(Net.get("http://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=0&rn=1000&type=bang&data=content&id=$id&show_copyright_off=1&pcmp4=1&isbang=1"))
  val arr=j.optJSONArray("musiclist")?:JSONArray();val out=mutableListOf<Song>()
  for(i in 0 until arr.length()){val o=arr.getJSONObject(i);val sid=o.optString("id");if(sid.isEmpty())continue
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
  // 按id直查优先(2026-12-31队列封面缺失根因):种子索引636首/酷我搜索/历史熟歌cover多为空,
  // 旧版只靠跨源模糊搜索补图,慢且易被无封面结果截断。网易id直查专辑图一请求命中;
  // QQ raw带albumMid直接拼图。直查失败才落跨源搜索兜底。全异步,不挡点歌秒播。
  if(song.source=="wy"&&song.id.isNotEmpty()&&song.id.all{it.isDigit()}){
   val u=runCatching{JSONObject(Net.get(
    "https://music.163.com/api/song/detail/?id=${song.id}&ids=%5B${song.id}%5D",
    mapOf("Referer" to "https://music.163.com"),4000))
    .optJSONArray("songs")?.optJSONObject(0)?.optJSONObject("album")?.optString("picUrl")?:""}.getOrDefault("")
   if(validCover(u))return u}
  if(song.source=="tx"){
   val alb=runCatching{JSONObject(song.raw).optString("albumMid")}.getOrDefault("")
   if(alb.isNotEmpty())return "https://y.gtimg.cn/music/photo_new/T002R300x300M000$alb.jpg"}
  if(song.source=="kg"&&song.raw.isNotEmpty()&&song.raw.all{it.isDigit()}){
   val u=runCatching{JSONObject(Net.get(
    "http://mobilecdn.kugou.com/api/v3/album/info?albumid=${song.raw}",timeout=8000))
    .optJSONObject("data")?.optString("imgurl")?.replace("{size}","400")?:""}.getOrDefault("")
   if(validCover(u))return u}
  val queries=listOf(song.name+" "+song.singer,cleanName(song.name)+" "+song.singer).distinct()
  for(q in queries){
   val cands=runCatching{search(q,timeoutMs=4000,minResults=12,minCovered=3)}.getOrDefault(emptyList())
    .filter{it.name==song.name||cleanName(it.name)==cleanName(song.name)||
     (it.singer==song.singer&&cleanName(it.name).contains(cleanName(song.name)))}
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
 // 歌词内存LRU(与封面同级120首):切歌/预取进内存,切到立马呈现不等待网络;失败负缓存5分钟防反复打接口
 // 歌词仓2MiB(第2次分仓):条数200+字节封顶双限;磁盘层20MB杀进程不丢
 private val lyricCache=object:LinkedHashMap<String,String>(64,0.75f,true){
  override fun removeEldestEntry(e:MutableMap.MutableEntry<String,String>)=size>200}
 private fun lyricPut(key:String,text:String){synchronized(lyricCache){
  lyricCache[key]=text
  while(lyricCache.values.sumOf{it.length*2}>MemoryBudget.LYRIC&&lyricCache.size>1)
   lyricCache.remove(lyricCache.keys.first())}
  DiskCache.putLyric(key,text)}
 fun clearLyricCache(){synchronized(lyricCache){lyricCache.clear()}
  synchronized(lyricFailAt){lyricFailAt.clear()}}
 fun lyricCacheBytes()=synchronized(lyricCache){lyricCache.values.sumOf{it.length*2}}
 fun clearSearchChartCache(){synchronized(searchCache){searchCache.clear()}
  synchronized(chartCache){chartCache.clear()}}
 private val lyricFailAt=mutableMapOf<String,Long>()
 fun lyricCached(song:Song):String?=synchronized(lyricCache){lyricCache[song.key]}
  ?:DiskCache.lyricText(song.key)?.also{synchronized(lyricCache){lyricCache[song.key]=it}}
 fun lyric(song:Song):String{
  lyricCached(song)?.let{return it}
  synchronized(lyricFailAt){val t=lyricFailAt[song.key]?:0L;if(System.currentTimeMillis()-t<5*60*1000L)return ""}
  val direct=lyricDirect(song);if(direct.isNotBlank()){lyricPut(song.key,direct);return direct}
  // 跨源兜底：同名同歌手换平台取歌词；时长接近优先，最多试 4 首
  val queries=listOf(song.name+" "+song.singer,cleanName(song.name)+" "+song.singer).distinct()
  for(q in queries){
   val cands=runCatching{search(q,timeoutMs=3500,minResults=6)}.getOrDefault(emptyList())
    .filter{it.key!=song.key&&(it.name==song.name||cleanName(it.name)==cleanName(song.name))}
    .sortedBy{if(song.duration>0&&it.duration>0)kotlin.math.abs(it.duration-song.duration) else 9999}
    .distinctBy{it.key}.take(4)
   for(alt in cands){val t=lyricDirect(alt);if(t.isNotBlank()){lyricPut(song.key,t);return t}}
  }
  synchronized(lyricFailAt){lyricFailAt[song.key]=System.currentTimeMillis()}
  return ""
 }
}

object Store{
 private fun prefs(c:Context)=c.getSharedPreferences("wmusic",Context.MODE_PRIVATE)
 private fun getList(c:Context,k:String):MutableList<Song>{
  // 坏缓存JSON不闪退：旧版直接JSONArray()解析，数据损坏进收藏/下载页即崩
  return runCatching{val s=prefs(c).getString(k,"[]")?:"[]";val a=JSONArray(s);val out=mutableListOf<Song>()
  for(i in 0 until minOf(a.length(),5000))a.optJSONObject(i)?.let{out+=Song.from(it)};out}.getOrDefault(mutableListOf())}
 private fun putList(c:Context,k:String,l:List<Song>){val a=JSONArray();l.forEach{a.put(it.toJson())};prefs(c).edit().putString(k,a.toString()).apply()}
 // 收藏进私有数据库（AI大脑），清缓存不删；prefs 留镜像双保险
 // 五页数据内存缓存(0.3.253):收藏查SQLite+逐首JSON解析、下载/歌单解析prefs大JSON,
 // 旧版进页在主线程同步做=点收藏/下载/我的卡一下;主页不查这些所以不卡。
 // 启动后IO预加载进缓存,进页只读缓存秒出,后台再刷新;写操作同步更新缓存不脏读。
 @Volatile private var favCache:MutableList<Song>?=null
 @Volatile private var dlCache:MutableList<Song>?=null
 @Volatile private var plCache:MutableList<Playlist>?=null
 fun favCached():List<Song>?=favCache
 fun downloadsCached():List<Song>?=dlCache
 fun playlistsCached():List<Playlist>?=plCache
 fun preload(c:Context){ // 必须IO线程调用:五页数据+下载目录扫描一次备齐
  runCatching{fav(c)};runCatching{downloads(c)};runCatching{playlists(c)}
  runCatching{scanDownloads(c)}}
 fun fav(c:Context):MutableList<Song>{favCache?.let{return it}
  val l=Brain.fav(c);favCache=l;return l}
 fun setFav(c:Context,l:List<Song>){Brain.setFav(c,l);putList(c,"fav",l);favCache=l.toMutableList()}
 fun downloads(c:Context):MutableList<Song>{dlCache?.let{return it}
  val l=getList(c,"dl");dlCache=l;return l}
 fun setDownloads(c:Context,l:List<Song>){putList(c,"dl",l);dlCache=l.toMutableList()}
 fun heard(c:Context)=getList(c,"heard");fun setHeard(c:Context,l:List<Song>)=putList(c,"heard",l.take(200));fun addHeard(c:Context,s:Song){val l=heard(c);l.removeAll{it.key==s.key};l.add(0,s);putList(c,"heard",l.take(200))}
 fun history(c:Context):MutableList<String>{return runCatching{val a=JSONArray(prefs(c).getString("hist","[]"));MutableList(minOf(a.length(),20)){a.optString(it)}}.getOrDefault(mutableListOf())}
 fun addHistory(c:Context,q:String){val l=history(c);l.remove(q);l.add(0,q);val a=JSONArray();l.take(20).forEach{a.put(it)};prefs(c).edit().putString("hist",a.toString()).apply()}
 fun clearHistory(c:Context){prefs(c).edit().remove("hist").apply()}
 fun playlists(c:Context):MutableList<Playlist>{plCache?.let{return it}
  val l=runCatching{val a=JSONArray(prefs(c).getString("pl","[]"));val out=mutableListOf<Playlist>()
  for(i in 0 until minOf(a.length(),500)){val o=a.optJSONObject(i)?:continue;val sa=o.optJSONArray("songs")?:JSONArray()
   out+=Playlist(o.optString("name"),MutableList(minOf(sa.length(),5000)){j->Song.from(sa.optJSONObject(j)?:JSONObject())})}
  out}.getOrDefault(mutableListOf());plCache=l;return l}
 fun setPlaylists(c:Context,l:List<Playlist>){val a=JSONArray();l.forEach{p->val sa=JSONArray();p.songs.forEach{sa.put(it.toJson())};a.put(JSONObject().put("name",p.name).put("songs",sa))}
  prefs(c).edit().putString("pl",a.toString()).apply();plCache=l.toMutableList()}
 fun getStr(c:Context,k:String,d:String="")=prefs(c).getString(k,d)?:d
 fun putStr(c:Context,k:String,v:String){prefs(c).edit().putString(k,v).apply()}
 fun putStrSync(c:Context,k:String,v:String){prefs(c).edit().putString(k,v).commit()}
 fun downloadFile(c:Context,s:Song):File{val d=File(c.filesDir,"music");d.mkdirs();return File(d,s.key.replace(":","_")+".audio")}
 fun downloadDirUri(c:Context)=getStr(c,"dl_dir_uri")
 fun setDownloadDirUri(c:Context,v:String)=putStrSync(c,"dl_dir_uri",v)
 fun downloadUri(c:Context,s:Song)=getStr(c,"dl_uri_"+s.key)
 fun setDownloadUri(c:Context,s:Song,v:String)=putStrSync(c,"dl_uri_"+s.key,v)
 fun clearDownloadUri(c:Context,s:Song){prefs(c).edit().remove("dl_uri_"+s.key).apply()}
 // ---- 下载目录:SAF文件夹授权(用户定版,不走MediaStore/不直写主目录) ----
 // 根因(0.3.237真机反馈):安卓11+系统禁止用SAF授权手机首目录本身(及Download本身、SD卡根),
 // 选择器停在首目录时"使用此文件夹"不可用,用户只能手动新建文件夹再选,自动创建永远走不到。
 // 修法:选择器默认定位到可授权的Music文件夹,用户点"使用此文件夹"授权后App自动在里面建/复用Wmusic;
 // 改选任一普通父目录同样自动建;选的正好是Wmusic就直接用它,不套娃。授权持久化,重启/升级后仍有效。
 fun downloadDirInitialUri(c:Context):Uri{
  // 已选过就定位到已选文件夹(不再每次打开都跳Music/别的文件夹);没选过才默认Music
  if(hasDownloadDir(c)){val tree=Uri.parse(downloadDirUri(c))
   return DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))}
  return DocumentsContract.buildDocumentUriUsingTree(
   DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Music"),"primary:Music")}
 fun hasDownloadDir(c:Context):Boolean{val v=downloadDirUri(c);if(v.isEmpty())return false
  val u=runCatching{Uri.parse(v)}.getOrNull()?:return false
  return c.contentResolver.persistedUriPermissions.any{it.uri==u&&it.isReadPermission&&it.isWritePermission}}
 // 返回null=授权成功;否则返回可直接提示用户的中文失败原因(旧版只回Boolean,失败原因全被吞)
 fun saveDownloadDir(c:Context,uri:Uri):String?{
  val flags=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
  try{c.contentResolver.takePersistableUriPermission(uri,flags)}
  catch(e:SecurityException){return "授权失败：系统未给出长期读写权限。首目录和 Download 本身不能授权，请选 Music 或其他普通文件夹"}
  catch(e:Throwable){return "授权失败（${e.javaClass.simpleName}），请重新选择 Music 或其他普通文件夹"}
  if(c.contentResolver.persistedUriPermissions.none{it.uri==uri&&it.isReadPermission&&it.isWritePermission})
   return "授权失败：只拿到只读权限，无法自动建 Wmusic。请选 Music 或其他普通文件夹重新授权"
  // 不释放旧授权:换父目录后旧Wmusic里已下载歌曲的uri仍可播放,持久授权上限512个,留着无害
  setDownloadDirUri(c,uri.toString());prefs(c).edit().remove("dl_dir_target").apply();return null}
 fun downloadDirLabel(c:Context):String{
  if(!hasDownloadDir(c))return "未授权 · 点选 Music 文件夹，自动建 Wmusic"
  val path=Uri.decode(downloadDirUri(c)).substringAfterLast(':').trim('/')
  return "下载到："+(if(path.isEmpty())"首目录/Wmusic" else if(path.endsWith("Wmusic",true))path else "$path/Wmusic")}
 private fun docName(c:Context,uri:Uri):String=runCatching{
  c.contentResolver.query(uri,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{cur->
   if(cur.moveToFirst())cur.getString(0)?:"" else ""}?:""}.getOrDefault("")
 private fun docMime(c:Context,uri:Uri):String=runCatching{
  c.contentResolver.query(uri,arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE),null,null,null)?.use{cur->
   if(cur.moveToFirst())cur.getString(0)?:"" else ""}?:""}.getOrDefault("")
 // 子项列表:(documentId,显示名,mime)
 fun childDocs(c:Context,tree:Uri,parentId:String):List<Triple<String,String,String>>{
  val out=mutableListOf<Triple<String,String,String>>()
  runCatching{c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree,parentId),
   arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE),
   null,null,null)?.use{cur->while(cur.moveToNext())out+=Triple(cur.getString(0)?:"",cur.getString(1)?:"",cur.getString(2)?:"")}}
  return out}
 // 确保Wmusic文件夹存在,返回可直接建文件的目录document uri;未授权抛SecurityException,建不了抛中文原因
 fun ensureDownloadDir(c:Context):Uri{
  if(!hasDownloadDir(c))throw SecurityException("未授权下载文件夹")
  val tree=Uri.parse(downloadDirUri(c));val rootId=DocumentsContract.getTreeDocumentId(tree)
  val root=DocumentsContract.buildDocumentUriUsingTree(tree,rootId)
  if(docName(c,root).equals("Wmusic",true))return root
  val cached=getStr(c,"dl_dir_target")
  if(cached.isNotEmpty()){val u=DocumentsContract.buildDocumentUriUsingTree(tree,cached)
   if(docName(c,u).equals("Wmusic",true)&&docMime(c,u)==DocumentsContract.Document.MIME_TYPE_DIR)return u}
  childDocs(c,tree,rootId).firstOrNull{it.second.equals("Wmusic",true)&&it.third==DocumentsContract.Document.MIME_TYPE_DIR}
   ?.let{putStrSync(c,"dl_dir_target",it.first);return DocumentsContract.buildDocumentUriUsingTree(tree,it.first)}
  // 自动创建:异常不再被吞,转成明确中文原因抛给界面提示
  val created=try{DocumentsContract.createDocument(c.contentResolver,root,DocumentsContract.Document.MIME_TYPE_DIR,"Wmusic")}
   catch(e:SecurityException){throw IllegalStateException("没有在所选文件夹里建文件夹的权限，请重新授权 Music 或其他普通文件夹（首目录、Download 本身不能授权）")}
   catch(e:Throwable){throw IllegalStateException("无法在所选文件夹里创建 Wmusic（${e.javaClass.simpleName}），请换一个文件夹重试")}
   ?:throw IllegalStateException("无法在所选文件夹里创建 Wmusic，请换一个文件夹重试")
  if(!docName(c,created).equals("Wmusic",true)){
   // 建出来被改名(如"Wmusic (1)"):说明已有同名项但刚才子项查询没查到,复查一次
   val exist=childDocs(c,tree,rootId).firstOrNull{it.second.equals("Wmusic",true)&&it.third==DocumentsContract.Document.MIME_TYPE_DIR}
   runCatching{DocumentsContract.deleteDocument(c.contentResolver,created)} // 删掉刚建的改名空文件夹,不留垃圾
   if(exist!=null){putStrSync(c,"dl_dir_target",exist.first);return DocumentsContract.buildDocumentUriUsingTree(tree,exist.first)}
   throw IllegalStateException("所选文件夹里已有名为 Wmusic 的文件，无法创建 Wmusic 文件夹，请改选其他文件夹")}
  if(docMime(c,created)!=DocumentsContract.Document.MIME_TYPE_DIR)
   throw IllegalStateException("创建 Wmusic 文件夹失败，请换一个文件夹重试")
  putStrSync(c,"dl_dir_target",DocumentsContract.getDocumentId(created));return created}
 fun downloadBaseName(s:Song)=(s.name+" - "+s.singer).replace(Regex("[\\/:*?\"<>|]"),"_")
 fun downloadFileName(s:Song,ext:String)=downloadBaseName(s)+"."+ext
 fun audioMime(ext:String)=when(ext){"mp3"->"audio/mpeg";"flac"->"audio/flac";"m4a"->"audio/mp4"
  "ogg"->"audio/ogg";"wav"->"audio/wav";"aac"->"audio/aac";"ape"->"audio/ape";"wma"->"audio/x-ms-wma";else->"audio/*"}
 fun detectAudioExt(head:ByteArray,url:String="",contentType:String=""):String?{
  fun at(i:Int,t:String)=head.size>=i+t.length&&String(head,i,t.length,Charsets.US_ASCII)==t
  val magic=when{
   at(0,"fLaC")->"flac"
   at(0,"OggS")->"ogg"
   at(0,"RIFF")&&at(8,"WAVE")->"wav"
   at(4,"ftyp")->"m4a" // mp4/m4a容器,音频下载统一.m4a
   at(0,"ID3")->"mp3"
   at(0,"MAC ")->"ape"
   head.size>=4&&head[0]==0x30.toByte()&&head[1]==0x26.toByte()&&head[2]==0xB2.toByte()&&head[3]==0x75.toByte()->"wma"
   head.size>=2&&head[0]==0xFF.toByte()&&(head[1].toInt() and 0xE0)==0xE0->
    if(((head[1].toInt() shr 1) and 0x3)==0)"aac" else "mp3" // ADTS层位恒0,MP3帧层位非0
   else->null}
  if(magic!=null)return magic
  val known=setOf("flac","mp3","m4a","ogg","wav","aac","ape","wma")
  val fromUrl=url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
  if(fromUrl in known)return fromUrl
  val ct=contentType.lowercase()
  return when{"flac" in ct->"flac";"mpeg" in ct||"mp3" in ct->"mp3";"mp4" in ct||"m4a" in ct->"m4a"
   "ogg" in ct->"ogg";"wav" in ct||"wave" in ct->"wav";"aac" in ct->"aac";else->null}}
 fun canReadDownload(c:Context,v:String):Boolean{
  val u=runCatching{Uri.parse(v)}.getOrNull()?:return false
  return when(u.scheme){"content"->runCatching{c.contentResolver.openFileDescriptor(u,"r")?.use{true}?:false}.getOrDefault(false)
   "file"->runCatching{val f=File(u.path?:"");f.exists()&&f.length()>10000}.getOrDefault(false)
   else->false}}
 // 下载页列表:扫授权Wmusic目录真实文件与本地记录合并(目录里有的必显示,旧落点记录保留)
 fun scanDownloads(c:Context):List<Song>{
  val meta=downloads(c)
  if(!hasDownloadDir(c))return meta
  return runCatching{
   val tree=Uri.parse(downloadDirUri(c));val dir=ensureDownloadDir(c)
   val files=childDocs(c,tree,DocumentsContract.getDocumentId(dir))
    .filter{it.third!=DocumentsContract.Document.MIME_TYPE_DIR&&
     (it.second.endsWith(".audio",true)||it.second.endsWith(".mp3",true)||it.second.endsWith(".flac",true)||
      it.second.endsWith(".m4a",true)||it.second.endsWith(".ogg",true)||it.second.endsWith(".wav",true)||
      it.second.endsWith(".aac",true)||it.second.endsWith(".ape",true)||it.second.endsWith(".wma",true)||it.third.startsWith("audio"))}
   val used=mutableSetOf<String>();val out=mutableListOf<Song>()
   for(raw in files){var f=raw
    var docUri=DocumentsContract.buildDocumentUriUsingTree(tree,f.first).toString()
    if(f.second.endsWith(".audio",true)){ // 老版.audio:读文件头判真实格式并重命名,失败保留原名照常显示
     val ext=runCatching{c.contentResolver.openInputStream(Uri.parse(docUri))?.use{ins->
      val head=ByteArray(16);var n=0;while(n<head.size){val r=ins.read(head,n,head.size-n);if(r<0)break;n+=r}
      detectAudioExt(head.copyOf(n))}}.getOrNull()
     if(ext!=null){val newName=f.second.dropLast(6)+"."+ext
      val renamed=runCatching{DocumentsContract.renameDocument(c.contentResolver,Uri.parse(docUri),newName)}.getOrNull()
      if(renamed!=null){docUri=renamed.toString();f=Triple(DocumentsContract.getDocumentId(renamed),newName,audioMime(ext))}}}
    val hit=meta.firstOrNull{it.key !in used&&(downloadUri(c,it)==docUri||downloadBaseName(it)==f.second.substringBeforeLast('.'))}
    if(hit!=null){used+=hit.key;if(downloadUri(c,hit)!=docUri)setDownloadUri(c,hit,docUri);out+=hit}
    else{val base=f.second.substringBeforeLast('.')
     val song=Song(f.first,base.substringBeforeLast(" - ").ifEmpty{base},
      base.substringAfterLast(" - ","").ifEmpty{"本地下载"},"","local")
     used+=song.key;setDownloadUri(c,song,docUri);out+=song}}
   out+=meta.filter{it.key !in used}
   setDownloads(c,out);out}.getOrDefault(meta)}
 // 删除下载:授权目录文件走DocumentsContract,旧file/MediaStore落点一并清
 fun deleteDownload(c:Context,s:Song){
  runCatching{downloadFile(c,s).delete()}
  val v=downloadUri(c,s)
  if(v.isNotEmpty()){val u=runCatching{Uri.parse(v)}.getOrNull()
   if(u!=null){if(u.scheme=="file")runCatching{File(u.path?:"").delete()}
    else if(!runCatching{DocumentsContract.deleteDocument(c.contentResolver,u)}.getOrDefault(false))
     runCatching{c.contentResolver.delete(u,null,null)}}}
  clearDownloadUri(c,s)}
}
