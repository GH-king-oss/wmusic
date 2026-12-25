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
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class LxSource(val name:String,val author:String,val version:String,val file:String,var enabled:Boolean=true){
 fun toJson()=JSONObject().apply{put("name",name);put("author",author);put("version",version);put("file",file);put("enabled",enabled)}
}

/** 落雪 LX 自定义源兼容：QuickJS 沙箱，只暴露 lx API 与受控网络代理，无文件/系统访问。 */
object LxEngine{
 private var runtime:JSRuntime?=null
 private var ctx:JSContext?=null
 private var loadedFile:String?=null
 @Volatile var status:String="未导入音源"
 private val lock=Any()
 private val httpResults=java.util.concurrent.ConcurrentLinkedQueue<Pair<Int,String>>()
 // DNS 负缓存：yy.zddyr.top 公共 DNS 已 NXDOMAIN（2026-12-24 dns.google 实测 Status=3），
 // 落雪同样解不了、靠其它 API 成功。死域名每音质/每平台重复解析只拖慢失败，记 10 分钟直返。
 private val dnsFail=java.util.concurrent.ConcurrentHashMap<String,Long>()
 private val httpSeq=java.util.concurrent.atomic.AtomicInteger(0)
 private val httpPool=java.util.concurrent.ThreadPoolExecutor(4,8,30,java.util.concurrent.TimeUnit.SECONDS,
  java.util.concurrent.ArrayBlockingQueue(32),{r->Thread(r,"lx-http").apply{isDaemon=true}})
 // QuickJS 上下文线程亲和：创建/执行/关闭必须同一线程。旧版在 Dispatchers.IO 线程池间迁移，
 // synchronized 只防并发不防迁移，native 层闪退且无 crash.log。现固定专用单线程（8MB 栈，混淆大脚本）。
 private fun newJsExecutor()=java.util.concurrent.Executors.newSingleThreadExecutor{r->
  Thread(null,r,"lx-js",8L*1024*1024).apply{isDaemon=true}}
 @Volatile private var jsExecutor=newJsExecutor()
 // JS卡死恢复：脚本死循环时旧线程无法安全杀掉，旧版后续所有解析排队等70秒/次，App像卡死。
 // 超时即标记毒化，下次调用换新引擎线程+新上下文（旧线程daemon泄漏一个），解析恢复可用。
 @Volatile private var jsPoisoned=false
 private val engineGen=java.util.concurrent.atomic.AtomicInteger(0)
 // 秒播令牌:新切歌令牌递增,旧解析(排队中/等待中/预取)30ms内自弃,不再堵单线程JS队列等20秒
 @Volatile private var resolveToken=0
 fun newResolveToken():Int{resolveToken++;return resolveToken}
 @Volatile private var prewarmed=false
 /** 开App后台预加载音源脚本:首歌不付脚本执行+初始化等待(秒播) */
 fun prewarm(c:Context){if(prewarmed)return
  Thread{runCatching{val src=sources(c).firstOrNull{it.enabled}
   if(src!=null){prewarmed=true;onJs{ensure(c,src)}}}}
   .apply{isDaemon=true;name="lx-prewarm"}.start()}
 fun invalidatePrefetch(){resolveToken++}
 private fun stale(token:Int)=token!=0&&token!=resolveToken
 private fun <T> onJs(block:()->T):T{
  if(Thread.currentThread().name=="lx-js"&&!jsPoisoned)return block()
  if(jsPoisoned)synchronized(lock){if(jsPoisoned){jsExecutor=newJsExecutor();ctx=null;runtime=null
   loadedFile=null;httpResults.clear();engineGen.incrementAndGet();jsPoisoned=false}}
  try{return jsExecutor.submit(java.util.concurrent.Callable{block()})
   .get(70,java.util.concurrent.TimeUnit.SECONDS)}
  catch(e:java.util.concurrent.ExecutionException){throw e.cause?:e}
  catch(e:java.util.concurrent.TimeoutException){jsPoisoned=true;throw IllegalStateException("音源引擎超时，已重置")}}
 private fun closeCtx(gen:Int=engineGen.get()){if(gen!=engineGen.get())return
  runCatching{ctx?.close()};ctx=null;runCatching{runtime?.close()};runtime=null;loadedFile=null;httpResults.clear()}
 // 根因（0.3.7 真机卡 lx invoke handler）：旧库 taoweiji quickjs 从不调用 JS_ExecutePendingJob，
 // Promise/async 的微任务只入队不执行，handler 第一个 await 后永远不返回；桌面 Node 自动推进所以测不出。
 // 换 seven332 库后，每次 eval/回投/定时器后必须主动 pump 微任务队列。
 private fun pump(context:JSContext){var n=0;while(n++<10000&&runCatching{context.executePendingJob()}.getOrDefault(false)){}}
 private fun evalVoid(context:JSContext,script:String,file:String){context.evaluate(script,file);pump(context)}
 private fun evalString(context:JSContext,script:String):String{
  val r=runCatching{context.evaluate(script,"poll.js",String::class.java)}.getOrNull();pump(context);return r?:""}

 private fun parseSources(raw:String):MutableList<LxSource>{
  val out=mutableListOf<LxSource>();runCatching{val a=JSONArray(raw)
   for(i in 0 until a.length()){val o=a.getJSONObject(i)
    out+=LxSource(o.optString("name"),o.optString("author"),o.optString("version"),o.optString("file"),o.optBoolean("enabled",true))}}
  return out}
 fun sources(c:Context):MutableList<LxSource>{
  // 音源不能丢：prefs 为空时先读文件备份，再扫描脚本目录自动恢复并回写
  var out=parseSources(Store.getStr(c,"lx_sources","[]"))
  val dir=File(c.filesDir,"lx");var recovered=false
  if(out.isEmpty()){out=parseSources(runCatching{File(dir,"sources.json").readText()}.getOrDefault("[]"));recovered=out.isNotEmpty()}
  if(out.isEmpty()&&dir.isDirectory){
   dir.listFiles{ f->f.extension=="js"}?.sortedByDescending{it.lastModified()}?.forEach{f->
    // 只读文件头 3000 字节：旧版 readText 全文再 take，大脚本/坏文件在主线程读爆内存卡死
    val head=runCatching{f.inputStream().use{ins->val b=ByteArray(3000);var n=0
     while(n<3000){val r=ins.read(b,n,3000-n);if(r<0)break;n+=r};String(b,0,n,Charsets.UTF_8)}}.getOrDefault("")
    out+=LxSource(meta(head,"name").ifEmpty{"自定义音源"},meta(head,"author"),meta(head,"version"),f.name,true)}
   recovered=out.isNotEmpty()}
  val before=out.size
  out=out.filter{it.file.isNotEmpty()&&File(dir,it.file).exists()}.toMutableList()
  // 只在恢复/过滤变化时落盘：旧版每次 sources() 都同步 commit+写文件，UI 主线程调用即卡顿
  if(out.isNotEmpty()&&(recovered||out.size!=before))saveSources(c,out)
  return out}
 fun saveSources(c:Context,l:List<LxSource>){val a=JSONArray();l.forEach{a.put(it.toJson())}
  Store.putStrSync(c,"lx_sources",a.toString())
  runCatching{val dir=File(c.filesDir,"lx");dir.mkdirs();File(dir,"sources.json").writeText(a.toString())}}

 private fun meta(script:String,key:String):String{
  val m=Regex("""@\s*$key\s+(.+)""").find(script.take(3000));return m?.groupValues?.get(1)?.trim()?:""}
 fun importScript(c:Context,script:String,origin:String):LxSource{
  require(script.length in 100..2_000_000){"音源脚本大小异常"}
  require(script.contains("lx")||script.contains("EVENT_NAMES")||script.contains("send(")){"不是落雪音源脚本"}
  val name=meta(script,"name").ifEmpty{"自定义音源"}
  val dir=File(c.filesDir,"lx");dir.mkdirs()
  val f=File(dir,Net.md5(name+script.take(500))+".js")
  val tmp=File(dir,f.name+".tmp");tmp.writeText(script);if(!tmp.renameTo(f)){f.writeText(script);tmp.delete()}
  val src=LxSource(name,meta(script,"author"),meta(script,"version"),f.name,true)
  prewarmed=false
  val l=sources(c);l.filter{it.name==name&&it.file!=f.name}.forEach{File(dir,it.file).delete()}
  l.removeAll{it.name==name};l.add(0,src);saveSources(c,l)
  // 异步关旧上下文：旧版同步 onJs 等 JS 线程（解析中可达数十秒），导入/删除界面卡死像闪退。
  // 单线程队列 FIFO，关闭排在下一次解析前，顺序不乱。
  jsExecutor.execute{closeCtx()}
  status="已导入 $name（$origin）"
  return src}
 fun importOnline(c:Context,url:String):LxSource=importScript(c,Net.getLimited(url.trim(),2_000_000),"在线")
 fun delete(c:Context,s:LxSource){jsExecutor.execute{if(loadedFile==s.file)closeCtx()}
  File(File(c.filesDir,"lx"),s.file).delete();saveSources(c,sources(c).filter{it.file!=s.file})}

 private fun hostCall(json:String):String{
  // JS -> native 同步代理：http / md5 / aes / random
  return try{
   val o=JSONObject(json);when(o.optString("op")){
    "httpAsync"->{
     val id=httpSeq.incrementAndGet();val url=o.optString("url");val opt=o.optJSONObject("options")?:JSONObject()
     // 线程封顶：恶意/坏脚本狂发request旧版无限建线程，线程耗尽闪退
     val task=Runnable{val r=try{hostCall(JSONObject().put("op","http").put("url",url).put("options",opt).toString())}
       catch(e:Throwable){JSONObject().put("error",e.message?:"net").toString()}
      httpResults.add(id to r)}
     try{httpPool.execute(task)}catch(e:java.util.concurrent.RejectedExecutionException){
      httpResults.add(id to JSONObject().put("error","too many requests").toString())}
     JSONObject().put("ok",true).put("id",id).toString()}
    "http"->{
     val url=o.optString("url");val opt=o.optJSONObject("options")?:JSONObject()
     val method=opt.optString("method","get").lowercase()
     val headers=mutableMapOf<String,String>();val h=opt.optJSONObject("headers")
     if(h!=null){val it=h.keys();while(it.hasNext()){val k=it.next();headers[k]=h.optString(k)}}
     val body=when{opt.has("body")&&opt.opt("body") is JSONObject->opt.optJSONObject("body").toString()
       opt.has("form")&&opt.opt("form") is JSONObject->{val fo=opt.optJSONObject("form");val sb=StringBuilder();val it=fo.keys()
        while(it.hasNext()){val k=it.next();if(sb.isNotEmpty())sb.append('&');sb.append(Net.enc(k)).append('=').append(Net.enc(fo.optString(k)))};sb.toString()}
       else->opt.optString("body","")}
     // 对齐落雪：lx.request 单请求预算 20 秒。旧版压到 6 秒，helloworld 酷狗上游冷探活
     // 实测 6.5~11 秒（2026-12-24 实例：6 秒截断 abort、放宽后 0.9 秒出链），落雪能播我们不能。
     val timeout=opt.optInt("timeout",20000).coerceIn(2000,20000) // 对齐LX:未指定即20秒预算
     val host=runCatching{java.net.URL(url).host}.getOrDefault("")
     val failAt=dnsFail[host]?:0L
     if(failAt>0&&System.currentTimeMillis()-failAt<600_000)
      throw java.net.UnknownHostException("Unable to resolve host \"$host\": No address associated with hostname")
     val resp=try{Net.request(url,method,body,headers,timeout)}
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
       catch(e:Exception){ // PKCS#1 RSAPublicKey 手工解析 modulus/exponent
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
       // 解压上限5MB防zip炸弹OOM；needsInput/needsDictionary时inflate返0防死循环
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

 private fun ensure(c:Context,src:LxSource):JSContext{
  if(ctx!=null&&loadedFile==src.file)return ctx!!
  closeCtx();Stage.log(c,"lx ensure ${src.name}")
  val rt=QuickJS.Builder().build().createJSRuntime();val context=rt.createJSContext()
  context.globalObject.setProperty("__hostCall",context.createJSFunction{_,args->
   val s=runCatching{args[0].cast(JSString::class.java).string}.getOrDefault("{}")
   context.createJSString(hostCall(s))})
  try{evalVoid(context,prelude,"lx-prelude.js")
  val scriptFile=File(File(c.filesDir,"lx"),src.file)
  require(scriptFile.length() in 1..2_000_000){"音源脚本大小异常"}
  val script=scriptFile.readText()
  Stage.log(c,"lx exec script ${script.length}")
  evalVoid(context,script,src.file)}
  catch(e:Throwable){runCatching{context.close()};runCatching{rt.close()};throw e}
  Stage.log(c,"lx script ok")
  runtime=rt;ctx=context;loadedFile=src.file
  // 给脚本初始化的异步请求/定时器一点时间（最多1.5秒，不阻塞太久）
  val until=System.currentTimeMillis()+1500
  while(System.currentTimeMillis()<until){
   var any=false
   if(httpResults.isNotEmpty())any=true;deliver(context)
   runCatching{evalVoid(context,"__lxTick()","tick.js")}
   val has=evalString(context,"globalThis.__lxHandler?'1':''")
   if(!has.isNullOrEmpty()&&httpResults.isEmpty())break
   Thread.sleep(50)}
  status="音源已加载：${src.name}"
  return context}

 private fun deliver(context:JSContext){
  while(true){val h=httpResults.poll()?:break
   val payload=if(h.second.length>2_500_000)JSONObject().put("error","response too large").toString() else h.second
   runCatching{evalVoid(context,"__lxDeliver(${h.first},${JSONObject.quote(payload)})","deliver.js")}}}
 private fun call(c:Context,action:String,song:Song,quality:String,deadlineMs:Long=20000,onlyFile:String?=null,token:Int=0):String{
  if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
  return onJs{if(stale(token))throw IllegalStateException("已切歌,旧解析取消");callInner(c,action,song,quality,deadlineMs,onlyFile,token)}}
 private fun callInner(c:Context,action:String,song:Song,quality:String,deadlineMs:Long=20000,onlyFile:String?=null,token:Int=0):String{
  val gen=engineGen.get();run{
   Stage.log(c,"lx call $action ${song.source} ${song.name}")
   // 音源提速:启用源按逐源健康分(解析耗时EWMA,测试/播放都喂)快者先试,不再按导入顺序慢源打头
   val list=sources(c).filter{if(onlyFile!=null)it.file==onlyFile else it.enabled}
    .sortedBy{srcHealth(c,it.file)}
   if(list.isEmpty())throw IllegalStateException("请先在「我的-音源导入」导入落雪音源")
   var lastErr="音源解析失败";val errs=mutableListOf<String>()
   val totalDeadline=System.currentTimeMillis()+deadlineMs // 总预算:旧版每源各等deadline,3源最坏60秒一直加载
   for((srcIdx,src) in list.withIndex()){
    if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
    if(System.currentTimeMillis()>=totalDeadline){errs+="总预算超时";break}
    val srcT0=System.currentTimeMillis()
    // 快切/预取多源时单源限片:慢源不吃满9秒预算,留时间给后面源;单源/测试仍整20秒对齐LX
    val srcDeadline=if(deadlineMs<=9000&&list.size>1)
     minOf(totalDeadline,srcT0+maxOf(2500L,(totalDeadline-srcT0)/(list.size-srcIdx))) else totalDeadline
    try{
     val context=ensure(c,src)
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
      put("types",types);put("_types",_types)
     }
     val call="__lxCall(${JSONObject.quote(action)},${JSONObject.quote(song.source)},${JSONObject.quote(info.toString())},${JSONObject.quote(quality)})"
     Stage.log(c,"lx invoke handler");evalVoid(context,call,"call.js");Stage.log(c,"lx handler invoked, pumping")
     // 等待 Promise 微任务/定时器完成
     val deadline=srcDeadline
     while(System.currentTimeMillis()<deadline){
      if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
      deliver(context);runCatching{evalVoid(context,"__lxTick()","tick.js")};pump(context)
      val r=evalString(context,"globalThis.__lxResult||''")
      if(!r.isNullOrEmpty()){
       // 桌面实测：长青返回的 wy 链接探活 522 死链，若直接采纳会播不了。
       // musicUrl 先探活，死链不采纳，自动换下一个已导入音源。
       if(action=="musicUrl"){val u=extractUrl(r);val code=if(u.startsWith("http"))Net.probe(u,if(deadlineMs<=9000)450 else 900) else -1 // 快切探活450ms封顶,不为探活多等
        if(code>0&&!(code in 200..399||code==403)){recordSrcHealth(c,src.file,System.currentTimeMillis()-srcT0,false);lastErr="链接失效($code)";errs+="${src.name}: 链接失效($code)，换下一个源";break}} // 探活超时(-1)不杀链,Exo验证+看门狗跳歌
       recordSrcHealth(c,src.file,System.currentTimeMillis()-srcT0,true)
       status="解析成功：${src.name}";return r}
      val e=evalString(context,"globalThis.__lxError||''")
      if(!e.isNullOrEmpty()){recordSrcHealth(c,src.file,System.currentTimeMillis()-srcT0,false);lastErr=e;errs+="${src.name}: $e";break}
      Thread.sleep(30)
     }
     if(System.currentTimeMillis()>=deadline){recordSrcHealth(c,src.file,System.currentTimeMillis()-srcT0,false)
      lastErr="音源超时：${src.name}";errs+="${src.name}: 超时（接口无响应或已失效）"}
    }catch(e:Throwable){if(stale(token))throw e;recordSrcHealth(c,src.file,System.currentTimeMillis()-srcT0,false);lastErr=e.message?:"音源异常";errs+="${src.name}: $lastErr";closeCtx(gen)}
   }
   throw IllegalStateException(if(errs.isEmpty())lastErr else errs.joinToString("；"))
  }
 }
 private fun extractUrl(r:String):String{
  if(r.startsWith("http"))return r
  val o=runCatching{JSONObject(r)}.getOrNull()
  return o?.optString("url")?:""}
 // 源健康评分：每平台解析耗时/成败 EWMA 存 prefs，跨平台兜底谁健康先拉谁
 private fun health(c:Context,src:String):Double=Store.getStr(c,"health_$src","5000").toDoubleOrNull()?:5000.0
 private fun recordHealth(c:Context,src:String,ms:Long,ok:Boolean){
  val cur=health(c,src);val sample=if(ok)ms.toDouble() else 30000.0
  Store.putStr(c,"health_$src",(cur*0.6+sample*0.4).toString())}
 // 逐源健康分:每个导入音源自己的解析耗时EWMA(失败记30秒),快源优先、慢/坏源自动沉底
 private fun srcHealth(c:Context,file:String):Double=Store.getStr(c,"srchealth_"+file,"5000").toDoubleOrNull()?:5000.0
 private fun recordSrcHealth(c:Context,file:String,ms:Long,ok:Boolean){
  val cur=srcHealth(c,file);val sample=if(ok)ms.toDouble() else 30000.0
  Store.putStr(c,"srchealth_"+file,(cur*0.6+sample*0.4).toString())}
 @Volatile private var testSongCache:Song?=null
 fun resolveUrl(c:Context,song:Song,quality:String="320k",prefetch:Boolean=false,fast:Boolean=false,token:Int=0):String{
  val t0=System.currentTimeMillis();val errs=mutableListOf<String>()
  val budget=if(prefetch)7000L else if(fast)9000L else 20000L // 切歌9秒总预算快速失败跳歌;首播/测试仍20秒对齐LX
  // 本平台：只解析请求音质，弱网也不降音质（CDN直拉）；链接探活，死链换平台同音质
  for(q in listOf(quality)){
   try{val u=extractUrl(call(c,"musicUrl",song,q,budget,token=token)) // callInner已探活,不再二次探活白等
    if(u.startsWith("http")){recordHealth(c,song.source,System.currentTimeMillis()-t0,true);return u}
    else errs+="${song.source}/$q 未返回链接"
   }catch(e:Exception){errs+=e.message?:"解析失败"
    // 脚本内部已做音质逐级降级（如 helloworld flac||320k||128k 全试），外层再试 128k 是整链重跑一遍，只拖慢报错
    if((e.message?:"").contains("||"))break}
  }
  // 跨平台兜底：同名同歌手换平台再解析（最多2个）
  if(stale(token))throw IllegalStateException("已切歌,旧解析取消")
  val remain=budget-(System.currentTimeMillis()-t0)
  if(remain<2500)throw IllegalStateException("播放解析失败："+errs.distinct().joinToString("；"))
  val alts=runCatching{MusicApi.search(song.name+" "+song.singer,timeoutMs=minOf(3000L,remain-1500))}.getOrDefault(emptyList())
   .filter{it.source!=song.source&&it.name==song.name}.distinctBy{it.source}.sortedBy{health(c,it.source)}.take(if(fast||prefetch)1 else 3)
  for(alt in alts){
   val left=budget-(System.currentTimeMillis()-t0);if(left<1200)break
   try{val u=extractUrl(call(c,"musicUrl",alt,quality,left,token=token))
    if(u.startsWith("http")){recordHealth(c,alt.source,System.currentTimeMillis()-t0,true);status="跨平台解析成功：${alt.source}";return u}
   }catch(e:Exception){errs+=e.message?:"解析失败"}
  }
  recordHealth(c,song.source,System.currentTimeMillis()-t0,false);throw IllegalStateException("播放解析失败："+errs.distinct().joinToString("；"))}
 /** 音源测试:指定单源解析一首测试歌,测速/可用/超时(20秒对齐LX),返回展示文案 */
 fun testSource(c:Context,src:LxSource):String{
  val t0=System.currentTimeMillis()
  // 测试歌内存缓存+竞速搜索够1首即返:旧版每次测试先等三平台搜索最坏10秒,测速数字还含搜索
  val song=testSongCache?:runCatching{MusicApi.search("周杰伦 晴天",timeoutMs=4000,minResults=1).firstOrNull()}.getOrNull()
   ?.also{testSongCache=it}
   ?:return "测试失败:测试歌曲搜索无结果(网络?)"
  return try{
   val u=extractUrl(call(c,"musicUrl",song,"128k",20000,src.file))
   val ms=System.currentTimeMillis()-t0
   if(!u.startsWith("http"))"不可用:未返回链接(${ms}ms)"
   else{val code=Net.probe(u,900)
    if(code in 200..399||code==403)"可用 ✓ 解析${ms}ms 链接探活$code"
    else "链接失效($code) 解析${ms}ms"}}
  catch(e:Exception){val ms=System.currentTimeMillis()-t0
   val m=e.message?:"失败"
   if(ms>=19000||m.contains("超时"))"超时 ✕ ${ms}ms(20秒预算) $m" else "不可用 ✕ ${ms}ms $m"}}
 fun lyric(c:Context,song:Song):String{
  val r=runCatching{call(c,"lyric",song,"128k")}.getOrDefault("")
  if(r.contains("["))return r
  val o=runCatching{JSONObject(r)}.getOrNull();return o?.optString("lyric")?:""}
}
