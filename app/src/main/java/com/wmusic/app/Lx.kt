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
 private val httpSeq=java.util.concurrent.atomic.AtomicInteger(0)
 // QuickJS 上下文线程亲和：创建/执行/关闭必须同一线程。旧版在 Dispatchers.IO 线程池间迁移，
 // synchronized 只防并发不防迁移，native 层闪退且无 crash.log。现固定专用单线程（8MB 栈，混淆大脚本）。
 private val jsExecutor=java.util.concurrent.Executors.newSingleThreadExecutor{r->
  Thread(null,r,"lx-js",8L*1024*1024).apply{isDaemon=true}}
 private fun <T> onJs(block:()->T):T{
  if(Thread.currentThread().name=="lx-js")return block()
  try{return jsExecutor.submit(java.util.concurrent.Callable{block()})
   .get(70,java.util.concurrent.TimeUnit.SECONDS)}
  catch(e:java.util.concurrent.ExecutionException){throw e.cause?:e}
  catch(e:java.util.concurrent.TimeoutException){throw IllegalStateException("音源引擎超时")}}
 private fun closeCtx(){runCatching{ctx?.close()};ctx=null;runCatching{runtime?.close()};runtime=null;loadedFile=null;httpResults.clear()}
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
  val dir=File(c.filesDir,"lx")
  if(out.isEmpty())out=parseSources(runCatching{File(dir,"sources.json").readText()}.getOrDefault("[]"))
  if(out.isEmpty()&&dir.isDirectory){
   dir.listFiles{ f->f.extension=="js"}?.sortedByDescending{it.lastModified()}?.forEach{f->
    val head=runCatching{f.readText().take(3000)}.getOrDefault("")
    out+=LxSource(meta(head,"name").ifEmpty{"自定义音源"},meta(head,"author"),meta(head,"version"),f.name,true)}}
  out=out.filter{it.file.isNotEmpty()&&File(dir,it.file).exists()}.toMutableList()
  if(out.isNotEmpty())saveSources(c,out)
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
  val f=File(dir,Net.md5(name+script.take(500))+".js");f.writeText(script)
  val src=LxSource(name,meta(script,"author"),meta(script,"version"),f.name,true)
  val l=sources(c);l.removeAll{it.name==name};l.add(0,src);saveSources(c,l)
  runCatching{onJs{closeCtx()}}
  status="已导入 $name（$origin）"
  return src}
 fun importOnline(c:Context,url:String):LxSource=importScript(c,Net.get(url.trim(),timeout=20000),"在线")
 fun delete(c:Context,s:LxSource){runCatching{onJs{if(loadedFile==s.file)closeCtx()}}
  File(File(c.filesDir,"lx"),s.file).delete();saveSources(c,sources(c).filter{it.file!=s.file})}

 private fun hostCall(json:String):String{
  // JS -> native 同步代理：http / md5 / aes / random
  return try{
   val o=JSONObject(json);when(o.optString("op")){
    "httpAsync"->{
     val id=httpSeq.incrementAndGet();val url=o.optString("url");val opt=o.optJSONObject("options")?:JSONObject()
     Thread{val r=try{hostCall(JSONObject().put("op","http").put("url",url).put("options",opt).toString())}
       catch(e:Throwable){JSONObject().put("error",e.message?:"net").toString()}
      httpResults.add(id to r)}.apply{isDaemon=true;name="lx-http"}.start()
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
     val timeout=opt.optInt("timeout",6000).coerceIn(2000,6000)
     val resp=Net.request(url,method,body,headers,timeout)
     val parsed=runCatching{JSONObject(resp.text)}.getOrNull()
       ?:runCatching{JSONArray(resp.text)}.getOrNull()
     val hm=JSONObject();resp.headers.forEach{(k,v)->hm.put(k,v)}
     JSONObject().put("statusCode",resp.code).put("headers",hm).put("body",parsed?:resp.text).put("raw",resp.text).toString()}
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
    "random"->{val b=ByteArray(o.optInt("n",16));java.security.SecureRandom().nextBytes(b)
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
       val d=java.util.zip.Deflater();d.setInput(data);d.finish();val buf=ByteArray(data.size+1024);val n=d.deflate(buf);d.end();buf.copyOf(n)}
      else{val inf=java.util.zip.Inflater();inf.setInput(data);val bos=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
       while(!inf.finished()){val n=inf.inflate(buf);if(n==0)break;bos.write(buf,0,n)};inf.end();bos.toByteArray()}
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
globalThis.__lxHandler=null;globalThis.__lxResult='';globalThis.__lxError='';globalThis.__lxInfo='';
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
 if(r.error)cb(new Error(r.error),null,null);else cb(null,{statusCode:r.statusCode,headers:r.headers||{},body:r.body},r.body)};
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
 globalThis.__lxResult='';globalThis.__lxError='';
 if(!globalThis.__lxHandler){globalThis.__lxError='no handler';return}
 var info=JSON.parse(infoJson);
 var p;
 try{p=globalThis.__lxHandler({action:action,source:source,info:{musicInfo:info,type:quality}})}catch(e){globalThis.__lxError=String(e&&e.message||e);return}
 if(p&&typeof p.then==='function'){p.then(function(r){if(r===undefined||r===null||r==='')globalThis.__lxError='音源无返回（可能不支持该平台或音质）';
   else globalThis.__lxResult=(typeof r==='string')?r:JSON.stringify(r)},
   function(e){globalThis.__lxError=String(e&&e.message||e)})}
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
  evalVoid(context,prelude,"lx-prelude.js")
  val script=File(File(c.filesDir,"lx"),src.file).readText()
  Stage.log(c,"lx exec script ${script.length}")
  evalVoid(context,script,src.file)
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
 private fun call(c:Context,action:String,song:Song,quality:String):String=onJs{callInner(c,action,song,quality)}
 private fun callInner(c:Context,action:String,song:Song,quality:String):String{
  synchronized(lock){
   Stage.log(c,"lx call $action ${song.source} ${song.name}")
   val list=sources(c).filter{it.enabled}
   if(list.isEmpty())throw IllegalStateException("请先在「我的-音源导入」导入落雪音源")
   var lastErr="音源解析失败";val errs=mutableListOf<String>()
   for(src in list){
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
     val deadline=System.currentTimeMillis()+25000
     while(System.currentTimeMillis()<deadline){
      deliver(context);runCatching{evalVoid(context,"__lxTick()","tick.js")};pump(context)
      val r=evalString(context,"globalThis.__lxResult||''")
      if(!r.isNullOrEmpty()){
       // 桌面实测：长青返回的 wy 链接探活 522 死链，若直接采纳会播不了。
       // musicUrl 先探活，死链不采纳，自动换下一个已导入音源。
       if(action=="musicUrl"){val u=extractUrl(r);val code=if(u.startsWith("http"))Net.probe(u) else -1
        if(!(code in 200..399||code==403)){lastErr="链接失效($code)";errs+="${src.name}: 链接失效($code)，换下一个源";break}}
       status="解析成功：${src.name}";return r}
      val e=evalString(context,"globalThis.__lxError||''")
      if(!e.isNullOrEmpty()){lastErr=e;errs+="${src.name}: $e";break}
      Thread.sleep(30)
     }
     if(System.currentTimeMillis()>=deadline){lastErr="音源超时：${src.name}";errs+="${src.name}: 超时25秒（接口无响应或已失效）"}
    }catch(e:Throwable){lastErr=e.message?:"音源异常";errs+="${src.name}: $lastErr";closeCtx()}
   }
   throw IllegalStateException(if(errs.isEmpty())lastErr else errs.joinToString("；"))
  }
 }
 private fun extractUrl(r:String):String{
  if(r.startsWith("http"))return r
  val o=runCatching{JSONObject(r)}.getOrNull()
  return o?.optString("url")?:""}
 fun resolveUrl(c:Context,song:Song,quality:String="320k"):String{
  val errs=mutableListOf<String>()
  // 本平台：请求音质 -> 128k 兜底；链接探活，死链（404/5xx）换下一个
  for(q in listOf(quality,"128k").distinct()){
   try{val u=extractUrl(call(c,"musicUrl",song,q))
    if(u.startsWith("http")){val code=Net.probe(u)
     if(code in 200..399||code==403)return u
     errs+="${song.source}/$q 链接失效($code)"}
    else errs+="${song.source}/$q 未返回链接"
   }catch(e:Exception){errs+=e.message?:"解析失败"}
  }
  // 跨平台兜底：同名同歌手换平台再解析（最多2个）
  val alts=runCatching{MusicApi.search(song.name+" "+song.singer)}.getOrDefault(emptyList())
   .filter{it.source!=song.source&&it.name==song.name}.distinctBy{it.source}.take(2)
  for(alt in alts){
   try{val u=extractUrl(call(c,"musicUrl",alt,"128k"))
    if(u.startsWith("http")){val code=Net.probe(u)
     if(code in 200..399||code==403){status="跨平台解析成功：${alt.source}";return u}
     errs+="${alt.source} 链接失效($code)"}
   }catch(e:Exception){errs+=e.message?:"解析失败"}
  }
  throw IllegalStateException("播放解析失败："+errs.distinct().joinToString("；"))}
 fun lyric(c:Context,song:Song):String{
  val r=runCatching{call(c,"lyric",song,"128k")}.getOrDefault("")
  if(r.contains("["))return r
  val o=runCatching{JSONObject(r)}.getOrNull();return o?.optString("lyric")?:""}
}
