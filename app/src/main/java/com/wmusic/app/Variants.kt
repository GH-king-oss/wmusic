package com.wmusic.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 本地秒播(0.3.316):每键恰2套轮换(不用4-5套),分类每批20首/纯模式每批30首,
 * 同键两套零重合;候选池每类80首(金词不扩,离线生成进快照pools并接线填补)。
 * 每批零重合:上一批全部workKey(持久化)与调用方排除集(电台历史)在选套时
 * 硬排除,被护栏/冷却/排除打掉的位置从候选池填补,绝不拿上一批的歌凑数;
 * 池子填不满就少出,不重复。金池覆盖注入同样须与另一套零重合,否则拒绝。
 * 冷启动:启动即后台加载快照,点击未加载完同步读,不等预热/成品重建。
 * 队首地址钉住区见UrlCache.pinHeads:162键x2套队首预解析后不被LRU挤掉。 */
object VariantStore{
 class Variant(val id:String,val queue:List<Song>){
  @Volatile var lastUsedAt=0L;@Volatile var useCount=0
  val headFp:String get()=queue.firstOrNull()?.let{Reco.workKey(it)}?:""
  val headFps:List<String> get()=queue.take(3).map{Reco.workKey(it)}}
 private val families=java.util.concurrent.ConcurrentHashMap<String,MutableList<Variant>>()
 private val pools=java.util.concurrent.ConcurrentHashMap<String,List<Song>>()
 @Volatile var loaded=false;private set
 @Volatile var fromFallback=false;private set
 private val sessionSalt=System.nanoTime()
 private val sessionSeen=java.util.Collections.synchronizedSet(mutableSetOf<String>())
 // 最近窗口:最近50次点击的队首+前3首指纹+变体ID,持久化跨重启
 private val recentFps=java.util.Collections.synchronizedList(mutableListOf<String>())
 private val recentVarIds=java.util.Collections.synchronizedList(mutableListOf<String>())
 // 上一批全部指纹(零重合硬排除,持久化:杀进程重开点歌也不与上一批重合)
 private val lastBatchFps=java.util.Collections.synchronizedSet(mutableSetOf<String>())
 @Volatile private var recentLoaded=false
 private val nonMusicCats=setOf("ASMR/音效素材","播客/有声内容","白噪音/环境音",
  "儿歌亲子","胎教/孕产","冥想/瑜伽/正念","助眠","戏曲/传统曲艺","音乐视频",
  "搞笑/神曲/恶搞","纯人声/合唱","乐器/翻奏","短视频二创形态","深夜电台")

 private fun loadRecent(c:Context){
  if(recentLoaded)return;recentLoaded=true
  runCatching{val o=JSONObject(Store.getStr(c,"recent_window","{}"))
   val a=o.optJSONArray("fps")?:JSONArray();for(i in 0 until a.length())recentFps+=a.optString(i)
   val b=o.optJSONArray("vars")?:JSONArray();for(i in 0 until b.length())recentVarIds+=b.optString(i)
   val d=o.optJSONArray("last_batch")?:JSONArray()
   for(i in 0 until d.length())lastBatchFps+=d.optString(i)}}
 private fun saveRecent(c:Context){
  runCatching{Store.putStr(c,"recent_window",JSONObject()
   .put("fps",JSONArray(recentFps.takeLast(150)))
   .put("vars",JSONArray(recentVarIds.takeLast(50)))
   .put("last_batch",JSONArray(synchronized(lastBatchFps){lastBatchFps.toList()}))
   .toString())}}
 /** 实际开播的一批记为上一批(只认开播:Player.playListV2新批/换一批/
  * 播完切换时调用);选套/预备都不记,免得没播的批冒充上一批、把真正在播
  * 的上一批从硬排除集顶掉放行重复(0.3.316三次回炉)。 */
 fun noteBatch(c:Context,songs:List<Song>){
  if(songs.isEmpty())return;loadRecent(c)
  synchronized(lastBatchFps){lastBatchFps.clear()
   songs.forEach{lastBatchFps+=Reco.workKey(it)}}
  saveRecent(c)}
 /** 本批补入歌追加记账(0.3.316回炉):appendNew补满/恢复队列/兜底插入的歌
  * 同样是本批已上屏歌,必须并入上一批硬排除集(只追加不覆盖,持久化),
  * 否则下一次点击选套只排开播那几首,补入歌会立刻在下一批重复。 */
 fun extendBatch(c:Context,songs:List<Song>){
  if(songs.isEmpty())return;loadRecent(c)
  synchronized(lastBatchFps){songs.forEach{lastBatchFps+=Reco.workKey(it)}}
  saveRecent(c)}
 fun lastBatch():Set<String> =synchronized(lastBatchFps){lastBatchFps.toSet()}
 /** 带Context读上一批:先确保持久化记账已加载,冷启动成品兜底不读空集放行。 */
 fun lastBatch(c:Context):Set<String>{loadRecent(c);return lastBatch()}
 fun poolSize(cat:String)=pools[cat]?.size?:0
 /** 候选池接线:成品组队/续批候选含每类80首池(旧gold_candidates死文件已删)。 */
 fun poolSongs(c:Context,cat:String):List<Song>{
  if(!loaded)runCatching{load(c)}
  return poolFor(cat)}

 /** 启动后台加载快照(不阻塞首帧/点击);损坏/缺失走隔离种子兜底,不崩。 */
 fun loadAsync(c:Context){
  if(loaded)return;val app=c.applicationContext
  Thread{runCatching{load(app)}.onFailure{Stage.log(app,"variant snapshot fail ${it.message}")}}
   .apply{isDaemon=true;name="variant-load"}.start()}
 @Synchronized fun load(c:Context){
  if(loaded)return;loadRecent(c)
  val ok=runCatching{
   val o=JSONObject(c.assets.open("initial_variants.json").bufferedReader().use{it.readText()})
   require(o.optInt("version") in 1..2){"snapshot version"}
   val sa=o.getJSONArray("songs")
   // 歌曲表数组紧凑编码:[id,name,singer,album,source,duration,cover,qualities,raw,publish]
   val songs=List(sa.length()){i->val row=sa.optJSONArray(i)
    if(row!=null)Song(row.optString(0),row.optString(1),row.optString(2),
     row.optString(3),row.optString(4,"kw"),row.optInt(5),row.optString(6),
     row.optString(7).ifBlank{"128k,320k,flac"},row.optString(8),row.optLong(9))
    else Song.from(sa.getJSONObject(i))}
   val keys=o.getJSONObject("keys");var n=0
   keys.keys().forEach{key->val vs=keys.getJSONArray(key)
    val list=mutableListOf<Variant>()
    for(v in 0 until minOf(2,vs.length())){val q=vs.getJSONArray(v) // 每键只留2套轮换
     val queue=List(q.length()){songs[q.getInt(it)]}
      .filter{it.name.isNotBlank()}.distinctBy{Reco.workKey(it)}
     if(queue.isNotEmpty())list+=Variant("$key#$v",queue)}
    if(list.isNotEmpty()){families[key]=list;n+=list.size}}
   o.optJSONObject("pools")?.let{po->po.keys().forEach{cat->
    val a=po.getJSONArray(cat)
    pools[cat]=List(a.length()){songs[a.getInt(it)]}
     .filter{it.name.isNotBlank()}.distinctBy{Reco.workKey(it)}}}
   require(families.size>=100){"snapshot keys ${families.size}"}
   Stage.log(c,"variant snapshot loaded keys=${families.size} variants=$n pools=${pools.size}")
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

 private fun poolFor(cat:String):List<Song> =
  if(cat.isNotEmpty())pools[cat].orEmpty()
  else pools.entries.filter{it.key !in nonMusicCats}
   .flatMap{it.value}.distinctBy{Reco.workKey(it)}

 /** 点击/续批选一套(内存,只选不造):分类20首/纯模式30首。
  * 硬排除:上一批全部+exclude(电台历史)+护栏+冷却+时长门,零重合一首不重复;
  * 缺口从候选池轮转填补(池序按套次旋转,每次填的歌不一样)。
  * record只记轮换窗口(recent/useCount),绝不记lastBatch:选套结果可能
  * 被连点新点击作废/加载失败未开播,提前记账会顶掉真正在播批的硬排除;
  * lastBatch只认实际开播(Player.playListV2新批/换一批/播完切换)。
  * record=false连轮换窗口也不记(下一批预备)。 */
 fun select(c:Context,cat:String,mode:String,exclude:Set<String> =emptySet(),
  record:Boolean=true):Reco.Result?{
  if(!loaded)runCatching{load(c)} // 冷启动首点同步读快照,不等后台预热
  if(!loaded)return null
  val key="$cat|$mode";val fam=families[key]?:return null
  val target=if(cat.isEmpty())30 else 20
  val quality=Store.getStr(c,"quality","320k")
  val guarded=Brain.guardedWorkKeys(c,mode)
  val banned=guarded+exclude+lastBatch()
  fun ok(s:Song)=!QueueGate.tooShort(s,cat)&&!GoldPool.isCooled(s)&&
   Reco.workKey(s) !in banned
  val pool=poolFor(cat).filter{ok(it)}
  val recentSet=synchronized(recentFps){recentFps.toSet()}
  fun build(v:Variant):List<Song>{
   val base=v.queue.filter{ok(it)}.distinctBy{Reco.workKey(it)}
   if(base.size>=target)return base.take(target)
   val have=base.map{Reco.workKey(it)}.toHashSet()
   // 池填补轮转:起点随套使用次数+会话盐走,两套/多次填补不总填同一批
   val start=if(pool.isEmpty())0 else
    ((v.useCount*7+(sessionSalt and 0x3f).toInt())%pool.size+pool.size)%pool.size
   val rotated=pool.drop(start)+pool.take(start)
   val fill=rotated.filter{Reco.workKey(it) !in have}
    .take(target-base.size)
   return base+fill}
  val usable=fam.map{it to build(it)}.filter{it.second.size>=5}
  if(usable.isEmpty())return null
  fun score(v:Variant,q:List<Song>):Long{
   var s=0L
   s+=(target-q.size)*100_000L // 先保满批,填不满的套垫底
   if(v.headFp in sessionSeen)s+=1_000_000L
   if(v.headFp in recentSet)s+=500_000L
   s+=v.headFps.count{it in recentSet}*10_000L
   if(v.id in recentVarIds)s+=5_000L
   val head=q.firstOrNull()
   if(head==null||UrlCache.get(head,quality)==null)s+=1_000L // headReady优先
   s+=(v.useCount*100L)
   s+=((sessionSalt xor v.id.hashCode().toLong()) and 0x3fL) // tie-break
   return s}
  val (variant,queue0)=usable.minWithOrNull(
   compareBy<Pair<Variant,List<Song>>>({score(it.first,it.second)},{it.first.lastUsedAt}))
   ?:return null
  // 队首已预解析就绪者置首(与成品索引同规则),其余顺序不变;就绪者不在
  // 上一批/排除集内(build已硬排除),置首不破坏零重合
  val head=queue0.take(6).firstOrNull{UrlCache.get(it,quality)!=null&&
   !Player.headRecentlyFailed(it.key)}?:queue0.first()
  val queue=listOf(head)+queue0.filter{it.key!=head.key}
  if(record){
   variant.lastUsedAt=System.currentTimeMillis();variant.useCount++
   sessionSeen.addAll(variant.headFps)
   synchronized(recentFps){recentFps.addAll(variant.headFps)
    while(recentFps.size>150)recentFps.removeAt(0)}
   synchronized(recentVarIds){recentVarIds+=variant.id
    while(recentVarIds.size>50)recentVarIds.removeAt(0)}
   saveRecent(c)} // 只持久化轮换窗口,last_batch原样写回不提前记账
  // 不在此记lastBatch(三次回炉):开播时Player.playListV2才记账
  Stage.log(c,"variant select $key id=${variant.id} head=${head.name} n=${queue.size} fb=$fromFallback record=$record")
  return Reco.Result(queue,queue.associate{it.key to "风格接近"},
   queue.associate{it.key to cat},emptyMap())}

 /** 金池候选覆盖:后台成品组队结果注入为新套,替换最久未用/用得最多者;
  * 与另一套零重合才注入(重合歌先剔除,剔完不足8首拒绝),每键恒2套。 */
 fun cover(cat:String,mode:String,songs:List<Song>){
  if(songs.size<8)return
  val key="$cat|$mode";val fam=families[key]?:return
  synchronized(fam){
   while(fam.size>2)fam.removeAt(fam.lastIndex)
   val victim=fam.minWithOrNull(compareBy<Variant>({-it.useCount},{it.lastUsedAt}))
   val siblingFps=fam.filter{it!==victim}
    .flatMap{v->v.queue.map{Reco.workKey(it)}}.toHashSet()
   val clean=songs.distinctBy{Reco.workKey(it)}
    .filter{Reco.workKey(it) !in siblingFps}
   if(clean.size<8)return
   if(fam.any{it.headFp==Reco.workKey(clean.first())})return
   val fresh=Variant("$key#gold${System.currentTimeMillis()%100000}",clean)
   if(victim!=null&&fam.size>=2)fam[fam.indexOf(victim)]=fresh else fam+=fresh}}
 /** 预解析目标排序(162键x2套队首全覆盖不饿死尾部类):已选分类/主页4类/纯模式
  * 两套队首在前;其余键轮转——先每键第1套队首全覆盖,再第2套。
  * 唯一队首去重保序,全部进UrlCache钉住区。 */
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
  for(vIdx in 0 until 2)restKeys.forEach{k->
   add(families[k]?.getOrNull(vIdx)?.queue?.firstOrNull())}
  return out}
 fun heads():List<Song> =families.values.flatMap{fam->fam.mapNotNull{it.queue.firstOrNull()}}
  .distinctBy{it.key}
}
