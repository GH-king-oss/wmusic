package com.wmusic.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 本地秒播 V3.0 核心(0.3.315):预置初始变体快照做主路径 + 金池候选覆盖 +
 * 隔离种子兜底。点击只从内存变体族选(零搜索/零DB/零文件),每次打开不一样
 * 靠变体族+sessionSalt+最近窗口过滤+后台覆盖替换,不靠点击时随机。
 * 快照 assets/initial_variants.json(162键,热键K=5普通K=3,歌曲表去重+索引队列);
 * 金池覆盖:后台成品组队(Brain.decide过护栏)结果注入替换最旧变体;
 * 隔离种子 assets/seed_fallback.json 只在快照缺失/损坏时用,不整表出单。
 * 护栏不放宽:选中变体逐首过组队时长门+失败冷却+Brain护栏(不喜欢/早跳/完播)。
 * 未落地(不冒充):首段PCM预解码/双实例预缓冲/AAudio——现ExoPlayer架构,
 * 秒播仍靠队首+备选预解析pin(UrlCache)+首曲短帽,真机数据再议。 */
object VariantStore{
 class Variant(val id:String,val queue:List<Song>){
  @Volatile var lastUsedAt=0L;@Volatile var useCount=0
  val headFp:String get()=queue.firstOrNull()?.let{Reco.workKey(it)}?:""
  val headFps:List<String> get()=queue.take(3).map{Reco.workKey(it)}}
 private val families=java.util.concurrent.ConcurrentHashMap<String,MutableList<Variant>>()
 @Volatile var loaded=false;private set
 @Volatile var fromFallback=false;private set
 private val sessionSalt=System.nanoTime()
 private val sessionSeen=java.util.Collections.synchronizedSet(mutableSetOf<String>())
 // 最近窗口:最近50次点击的队首+前3首指纹+变体ID,持久化跨重启
 private val recentFps=java.util.Collections.synchronizedList(mutableListOf<String>())
 private val recentVarIds=java.util.Collections.synchronizedList(mutableListOf<String>())
 @Volatile private var recentLoaded=false

 private fun loadRecent(c:Context){
  if(recentLoaded)return;recentLoaded=true
  runCatching{val o=JSONObject(Store.getStr(c,"recent_window","{}"))
   val a=o.optJSONArray("fps")?:JSONArray();for(i in 0 until a.length())recentFps+=a.optString(i)
   val b=o.optJSONArray("vars")?:JSONArray();for(i in 0 until b.length())recentVarIds+=b.optString(i)}}
 private fun saveRecent(c:Context){
  runCatching{Store.putStr(c,"recent_window",JSONObject()
   .put("fps",JSONArray(recentFps.takeLast(150)))
   .put("vars",JSONArray(recentVarIds.takeLast(50))).toString())}}

 /** 启动后台加载快照(不阻塞首帧/点击);损坏/缺失走隔离种子兜底,不崩。 */
 fun loadAsync(c:Context){
  if(loaded)return;val app=c.applicationContext
  Thread{runCatching{load(app)}.onFailure{Stage.log(app,"variant snapshot fail ${it.message}")}}
   .apply{isDaemon=true;name="variant-load"}.start()}
 @Synchronized fun load(c:Context){
  if(loaded)return;loadRecent(c)
  val ok=runCatching{
   val o=JSONObject(c.assets.open("initial_variants.json").bufferedReader().use{it.readText()})
   require(o.optInt("version")==1){"snapshot version"}
   val sa=o.getJSONArray("songs")
   val songs=List(sa.length()){Song.from(sa.getJSONObject(it))}
   val keys=o.getJSONObject("keys");var n=0
   keys.keys().forEach{key->val vs=keys.getJSONArray(key)
    val list=mutableListOf<Variant>()
    for(v in 0 until vs.length()){val q=vs.getJSONArray(v)
     val queue=List(q.length()){songs[q.getInt(it)]}
      .filter{it.name.isNotBlank()}
     if(queue.isNotEmpty())list+=Variant("$key#$v",queue)}
    if(list.isNotEmpty()){families[key]=list;n+=list.size}}
   require(families.size>=100){"snapshot keys ${families.size}"}
   Stage.log(c,"variant snapshot loaded keys=${families.size} variants=$n")
   true}.getOrDefault(false)
  if(!ok){ // 隔离种子兜底:每类少量合格歌组1套,不整表出单
   fromFallback=true
   runCatching{val o=JSONObject(c.assets.open("seed_fallback.json").bufferedReader().use{it.readText()})
    val cats=o.getJSONObject("cats")
    cats.keys().forEach{cat->val a=cats.getJSONArray(cat)
     val queue=List(a.length()){Song.from(a.getJSONObject(it))}
     if(queue.isNotEmpty())listOf("默认","熟悉","新鲜").forEach{m->
      families["$cat|$m"]=mutableListOf(Variant("$cat|$m#fb",queue))}}
    Stage.log(c,"variant fallback seed keys=${families.size}")}}
  loaded=true}
 fun keyCount()=families.size
 fun variantCount(key:String)=families[key]?.size?:0

 /** 点击选变体(内存,只选不造):队首未在sessionSeen/recentWindow优先,
  * 其次与recent交集最小,再最近最少使用保出单;同档队首已预解析(headReady)
  * 优先,lastUsed最久优先,sessionSalt只做tie-break。选中记session+recent。 */
 fun select(c:Context,cat:String,mode:String):Reco.Result?{
  if(!loaded)runCatching{load(c)} // 冷启动首点同步读快照,不等后台线程
  if(!loaded)return null
  val key="$cat|$mode";val fam=families[key]?:return null
  val quality=Store.getStr(c,"quality","320k")
  val guarded=Brain.guardedWorkKeys(c,mode)
  fun clean(v:Variant)=v.queue.filter{s->
   !QueueGate.tooShort(s,cat)&&!GoldPool.isCooled(s)&&Reco.workKey(s) !in guarded}
  val usable=fam.map{it to clean(it)}.filter{it.second.size>=3}
  if(usable.isEmpty())return null
  val recentSet=synchronized(recentFps){recentFps.toSet()}
  fun score(v:Variant):Long{
   var s=0L
   if(v.headFp in sessionSeen)s+=1_000_000L
   if(v.headFp in recentSet)s+=500_000L
   s+=v.headFps.count{it in recentSet}*10_000L
   if(v.id in recentVarIds)s+=5_000L
   if(UrlCache.get(v.queue.first(),quality)==null)s+=1_000L // headReady优先
   s+=(v.useCount*100L)
   s+=((sessionSalt xor v.id.hashCode().toLong()) and 0x3fL) // tie-break
   return s}
  val (variant,queue0)=usable.minWithOrNull(
   compareBy<Pair<Variant,List<Song>>>({score(it.first)},{it.first.lastUsedAt}))?:return null
  // 队首已预解析就绪者置首(与成品索引同规则),其余顺序不变
  val head=queue0.take(6).firstOrNull{UrlCache.get(it,quality)!=null&&
   !Player.headRecentlyFailed(it.key)}?:queue0.first()
  val queue=listOf(head)+queue0.filter{it.key!=head.key}
  variant.lastUsedAt=System.currentTimeMillis();variant.useCount++
  sessionSeen.addAll(variant.headFps)
  synchronized(recentFps){recentFps.addAll(variant.headFps)
   while(recentFps.size>150)recentFps.removeAt(0)}
  synchronized(recentVarIds){recentVarIds+=variant.id
   while(recentVarIds.size>50)recentVarIds.removeAt(0)}
  saveRecent(c)
  Stage.log(c,"variant select $key id=${variant.id} head=${head.name} n=${queue.size} fb=$fromFallback")
  return Reco.Result(queue,queue.associate{it.key to "风格接近"},
   queue.associate{it.key to cat},emptyMap())}

 /** 金池候选覆盖:后台成品组队结果注入为新变体,替换最久未用/用得最多者;
  * 旧变体保留到新变体就绪(此处同步替换,新队列已组好才进)。 */
 fun cover(cat:String,mode:String,songs:List<Song>){
  if(songs.size<8)return
  val key="$cat|$mode";val fam=families[key]?:return
  val headFp=Reco.workKey(songs.first())
  if(fam.any{it.headFp==headFp})return // 已有同队首变体不重复注入
  val fresh=Variant("$key#gold${System.currentTimeMillis()%100000}",songs)
  synchronized(fam){
   val victim=fam.minWithOrNull(compareBy<Variant>({-it.useCount},{it.lastUsedAt}))
   if(victim!=null&&fam.size>=3)fam[fam.indexOf(victim)]=fresh else fam+=fresh}}
 /** 预解析目标排序(162键全覆盖不排队饿死尾部类):已选分类/主页4类/纯模式
  * 变体队首在前;其余键轮转——先每键第1套队首全覆盖,再第2套,依次类推。
  * 唯一队首约159首,去重保序。 */
 fun headsOrdered(c:Context):List<Song>{
  if(!loaded)runCatching{load(c)}
  val modes=listOf("默认","熟悉","新鲜")
  val home4=listOf("甜美女声","DJ/电音","浪漫情歌","深夜电台")
  val sel=Store.getStr(c,"home_cat","")
  val priKeys=(listOf(sel)+home4).distinct().filter{it.isNotEmpty()}
   .flatMap{cat->modes.map{m->"$cat|$m"}}+modes.map{"|$it"}
  val out=mutableListOf<Song>();val seen=mutableSetOf<String>()
  fun add(s:Song?){if(s!=null&&seen.add(s.key))out+=s}
  priKeys.forEach{k->families[k]?.forEach{v->add(v.queue.firstOrNull())}}
  val restKeys=families.keys.filter{it !in priKeys}.sorted()
  val maxK=restKeys.maxOfOrNull{families[it]?.size?:0}?:0
  for(vIdx in 0 until maxK)restKeys.forEach{k->
   add(families[k]?.getOrNull(vIdx)?.queue?.firstOrNull())}
  return out}
 fun heads():List<Song>=families.values.flatMap{fam->fam.mapNotNull{it.queue.firstOrNull()}}
  .distinctBy{it.key}
}
