package com.wmusic.app
import java.text.Normalizer
import kotlin.math.*

/** 三模式本地发现系统纯逻辑：归一、配额、槽位打分、组队。无 Android 依赖，可实验室仿真。 */
object Reco{
 data class Candidate(val song:Song,val channel:String="search",val category:String="",val rank:Int=0)
 data class Memory(val plays:Int=0,val completes:Int=0,val lastPlay:Long=0,val lastComplete:Long=0,
  val earlyGuardUntil:Long=0,val dislikeUntil:Long=0,val lateGuardUntil:Long=0,
  val exposures:Int=0,val lastExposure:Long=0,val fav:Boolean=false,val listenMs:Long=0,val earlyLevel:Int=0)
 data class Result(val songs:List<Song>,val reasons:Map<String,String>,val categories:Map<String,String>,val slots:Map<String,String>)
 private val versionWords=listOf("live","dj","remix","伴奏","翻唱","清唱","变速","加速","慢速","现场","演唱会","原版","正式版","完整版","高清","无损")
 fun normText(s:String):String{
  var t=Normalizer.normalize(s,Normalizer.Form.NFKC).lowercase()
  t=t.replace(Regex("[（(\\[【].*?[）)\\]】]")," ")
  versionWords.forEach{t=t.replace(it," ")}
  return t.replace(Regex("[^\\p{L}\\p{N}]+"),"").trim()}
 fun mainSinger(s:String):String=s.split(Regex("(?i)\\s*(/|&|,|，|、|feat\\.?|ft\\.?|with|×|\\+)\\s*"))
  .firstOrNull{it.isNotBlank()}?.trim()?:""
 fun singerNorm(s:String)=normText(mainSinger(s))
 fun workKey(s:Song):String{
  val n=normText(s.name);val a=singerNorm(s.singer)
  return if(n.isEmpty())s.key else "$n|$a"}
 fun variantKey(s:Song):String{
  val t=(s.name+" "+s.album).lowercase()
  val v=versionWords.firstOrNull{t.contains(it)}?:"原版"
  return workKey(s)+"|"+v}
 fun earlyGuardDays(level:Int)=when(level.coerceIn(0,4)){0->0;1->7;2->15;3->30;else->60}
 fun quotas(mode:String,exploreLevel:String):Map<String,Int>{
  val exp=when(exploreLevel){"保守"->listOf(5,5,6,10);"大胆"->listOf(15,15,18,5);else->listOf(10,10,12,5)}
  return when(mode){
   "熟悉"->mapOf("familiar" to 90-exp[1],"rediscover" to 10,"fit" to exp[1]-5,"new" to 5)
   "新鲜"->mapOf("fit" to 82-exp[2]-exp[3],"quality" to 10,"explore" to exp[2],"new" to 8,"anchor" to exp[3])
   else->mapOf("familiar" to 40,"fit" to 48-exp[0],"explore" to exp[0],"new" to 7,"rediscover" to 5)}}
 // 熟悉配额：常听收藏(75/80/70)+久未听10+同类没听过(0/5/10)+新歌5，陌生=exp[1]
 fun decide(cands:List<Candidate>,mode:String,category:String,exploreLevel:String,
  memory:Map<String,Memory>,singerAff:Map<String,Double>,catAff:Map<String,Double>,
  lessSinger:Set<String>,lessCat:Set<String>,timeBonus:(Candidate)->Double,
  now:Long,seed:Long,target:Int):Result{
  val day=24L*3600*1000
  // 三级去重：source:id -> variant -> work，同作品留质量/元数据最优
  val byWork=LinkedHashMap<String,Candidate>()
  for(c in cands){if(c.song.name.isBlank())continue
   val w=workKey(c.song);val old=byWork[w]
   if(old==null||quality(c)>quality(old))byWork[w]=c}
  fun mem(c:Candidate)=memory[workKey(c.song)]?:Memory()
  fun heard(c:Candidate)=mem(c).plays>0||mem(c).completes>0||mem(c).fav
  fun guarded(c:Candidate):Boolean{val m=mem(c)
   if(m.dislikeUntil>now||m.earlyGuardUntil>now||m.lateGuardUntil>now)return true
   if(mode=="新鲜"&&m.lastComplete>0&&now-m.lastComplete<30*day)return true
   if(mode=="默认"&&m.lastComplete>0&&now-m.lastComplete<7*day)return true
   return false}
  // 硬护栏(0.3.309):不喜欢/早跳/晚跳/完播护栏+减少歌手+减少风格一律过滤不进队列,
  // 不再只扣分还能被选上;用户明确点进某分类时该分类不因less_style被滤空(显式选择优先)
  val pool=byWork.values.filter{!guarded(it)&&
   singerNorm(it.song.singer) !in lessSinger&&
   (it.category.isEmpty()||it.category==category||it.category !in lessCat)}
  fun aff(c:Candidate):Double{
   val sa=(singerAff[singerNorm(c.song.singer)]?:0.0)
   val ca=if(c.category.isNotEmpty())catAff[c.category]?:0.0 else 0.0
   val cold=if(singerAff.isEmpty()&&catAff.isEmpty())0.0 else 0.0
   return (0.5+ (sa.coerceIn(-10.0,30.0)/60.0)+(ca.coerceIn(-10.0,30.0)/80.0)+cold).coerceIn(0.0,1.0)}
  fun familiarity(c:Candidate):Double{val m=mem(c)
   var v=0.0;if(m.fav)v+=0.45;v+=min(0.35,m.completes*0.08);v+=min(0.2,m.plays*0.025)
   if(m.lastPlay>0&&now-m.lastPlay>30*day)v+=0.12
   if(m.lastPlay>0&&now-m.lastPlay<day)v-=0.18
   return v.coerceIn(0.0,1.0)}
  fun novelty(c:Candidate):Double{val m=mem(c);if(!heard(c))return 1.0
   val last=max(m.lastComplete,m.lastPlay);if(last<=0)return 0.7
   return (1.0-exp(-(now-last).toDouble()/(45.0*day))).coerceIn(0.0,1.0)}
  fun score(c:Candidate,slot:String):Double{
   val m=mem(c);val a=aff(c);val fam=familiarity(c);val q=quality(c);val nov=novelty(c)
   val recent=if(m.lastPlay>0)exp(-(now-m.lastPlay).toDouble()/(14.0*day)) else 0.0
   val uncertainty=if(heard(c))0.1 else (1.0-abs(a-0.55)*1.4).coerceIn(0.05,1.0)
   val w=when(mode){"熟悉"->doubleArrayOf(30.0,40.0,10.0,0.0,15.0,5.0)
    "新鲜"->doubleArrayOf(30.0,0.0,20.0,30.0,5.0,15.0)
    else->doubleArrayOf(30.0,20.0,15.0,15.0,10.0,10.0)}
   var s=w[0]*a+w[1]*fam+w[2]*q+w[3]*nov+w[4]*recent+w[5]*uncertainty
   if(slot=="explore")s+=18*uncertainty+(if(exploreLevel=="大胆")8*(1-a) else if(exploreLevel=="保守")10*a else 0.0)
   if(singerNorm(c.song.singer) in lessSinger)s-=35
   if(c.category in lessCat)s-=25
   if(m.lastExposure>0&&now-m.lastExposure<day&&m.plays==0)s-=4.0*min(3,m.exposures)
   s+=timeBonus(c).coerceIn(-5.0,8.0)
   // 确定性小抖动：同种子可复现，不同批次有变化
   val h=(workKey(c.song).hashCode().toLong() xor seed)%1000
   s+=abs(h)/1000.0*2.5
   return s}
  fun isNew(c:Candidate)=c.song.publish>0&&now-c.song.publish in 0..30*day
  fun slotOf(c:Candidate):String{
   val m=mem(c)
   return when(mode){
    "熟悉"->when{heard(c)&&m.lastPlay>0&&now-m.lastPlay>30*day&&!m.fav->"rediscover"
     heard(c)->"familiar";isNew(c)->"new";else->"fit"}
    "新鲜"->when{heard(c)->"anchor";isNew(c)->"new"
     c.channel=="explore"||aff(c)<0.42->"explore"
     c.channel=="chart"&&quality(c)>=0.72->"quality";else->"fit"}
    else->when{heard(c)&&m.lastPlay>0&&now-m.lastPlay>30*day->"rediscover"
     heard(c)->"familiar";isNew(c)->"new"
     c.channel=="explore"||aff(c)<0.40->"explore";else->"fit"}}}
  val quota=quotas(mode,exploreLevel).toMutableMap()
  val scale=target/100.0
  quota.keys.toList().forEach{quota[it]=max(0,(quota[it]!!*scale).roundToInt())}
  // 舍入修正到 target（只调主力槽）
  val mainSlot=when(mode){"熟悉"->"familiar";"新鲜"->"fit";else->"fit"}
  quota[mainSlot]=(quota[mainSlot]?:0)+(target-quota.values.sum())
  val grouped=pool.groupBy{slotOf(it)}.mapValues{(slot,list)->list.sortedByDescending{score(it,slot)}}
  val chosen=mutableListOf<Pair<Candidate,String>>();val used=mutableSetOf<String>()
  val singerCap=when(mode){"熟悉"->12;"新鲜"->6;else->8}
  val singerCount=mutableMapOf<String,Int>()
  fun tryAdd(c:Candidate,slot:String,cap:Boolean=true):Boolean{
   val w=workKey(c.song);if(w in used)return false
   val sn=singerNorm(c.song.singer)
   if(cap&&sn.isNotEmpty()&&(singerCount[sn]?:0)>=singerCap)return false
   used+=w;chosen+=c to slot;singerCount[sn]=(singerCount[sn]?:0)+1;return true}
  // 槽位互斥顺序：锚点/熟悉 -> 新歌 -> 探索 -> 高质量/重发现 -> 合口味
  for(slot in listOf("anchor","familiar","new","explore","quality","rediscover","fit")){
   var need=quota[slot]?:0
   for(c in grouped[slot].orEmpty()){if(need<=0)break;if(tryAdd(c,slot))need--}}
  // 槽位不足由主力/合口味补；新鲜绝不拿护栏内或超锚点配额的熟歌补，熟悉陌生不超上限
  if(chosen.size<target){
   val familiarCount=chosen.count{heard(it.first)}
   val strangerCap=when(mode){"熟悉"->(quota["fit"]?:0)+(quota["new"]?:0);"新鲜"->target-(quota["anchor"]?:0);else->target}
   var strangers=chosen.count{!heard(it.first)}
   val rest=pool.filter{workKey(it.song) !in used}.sortedByDescending{score(it,slotOf(it))}
   for(c in rest){if(chosen.size>=target)break
    val slot=slotOf(c)
    if(mode=="新鲜"&&heard(c))continue
    if(mode=="熟悉"&&!heard(c)&&strangers>=strangerCap&&familiarCount>=target-strangerCap)continue
    if(tryAdd(c,slot)){if(!heard(c))strangers++}}
   // 歌手上限导致不足时放宽上限补齐（护栏/串类/新鲜熟歌仍不放松）
   if(chosen.size<target)for(c in rest){if(chosen.size>=target)break
    if(mode=="新鲜"&&heard(c))continue
    tryAdd(c,slotOf(c),cap=false)}}
  val arranged=arrange(chosen,mode)
  fun reason(c:Candidate,slot:String):String{
   val m=mem(c)
   return when{
    slot=="new"->"新歌速递";slot=="explore"->"探索推荐";slot=="rediscover"->"许久未听"
    slot=="quality"->"热门推荐"
    (singerAff[singerNorm(c.song.singer)]?:0.0)>=8.0->"喜欢歌手"
    m.fav->"收藏同类"
    c.category.isNotEmpty()&&(catAff[c.category]?:0.0)>=4.0->"常听这类"
    slot=="anchor"||slot=="familiar"->"常听这类"
    else->"风格接近"}}
  return Result(arranged.map{it.first.song},
   arranged.associate{it.first.song.key to reason(it.first,it.second)},
   arranged.associate{it.first.song.key to it.first.category.ifEmpty{category}},
   arranged.associate{it.first.song.key to it.second})}
 private fun quality(c:Candidate):Double{
  var q=0.45
  if(c.channel=="chart")q+=0.30*(1.0-min(1.0,c.rank/100.0))
  if(c.channel=="new")q+=0.12
  if(c.song.cover.isNotEmpty())q+=0.06
  if(c.song.album.isNotEmpty())q+=0.04
  if(c.song.duration in 90..600)q+=0.08
  if(c.song.duration in 1..59||c.song.duration>900)q-=0.18
  val t=(c.song.name+c.song.album).lowercase()
  if(Regex("伴奏|纯音乐版|铃声|片段").containsMatchIn(t))q-=0.12
  return q.coerceIn(0.0,1.0)}
 private fun arrange(chosen:List<Pair<Candidate,String>>,mode:String):List<Pair<Candidate,String>>{
  if(chosen.size<=2)return chosen
  val remaining=chosen.toMutableList();val out=mutableListOf<Pair<Candidate,String>>()
  val total=chosen.size
  fun slotCount(slot:String)=out.count{it.second==slot}
  fun allowed(p:Pair<Candidate,String>):Boolean{
   val pos=out.size;val slot=p.second
   if(mode=="新鲜"&&pos<10&&slot=="anchor")return false
   if(pos<10&&slot=="explore"&&slotCount("explore")>=1)return false
   if(mode=="熟悉"&&pos<10&&slot !in setOf("familiar","rediscover")&&slotCount("familiar")+slotCount("rediscover")<9)return false
   if(mode=="新鲜"&&pos<10&&slot!="fit"&&slotCount("fit")<8)return false
   return true}
  while(remaining.isNotEmpty()){
   val pos=out.size
   // 理想槽位比例：选当前最欠缺的槽位，散布而非整段堆叠
   val ideal=chosen.groupingBy{it.second}.eachCount()
   val candidates=remaining.filter{allowed(it)}.ifEmpty{remaining}
   val pick=candidates.maxWithOrNull(compareBy<Pair<Candidate,String>>{
     val deficit=(ideal[it.second]?:0).toDouble()/total*(pos+1)-slotCount(it.second)
     var v=deficit
     if(out.lastOrNull()?.first?.let{c->singerNorm(c.song.singer)}==singerNorm(it.first.song.singer))v-=2.0
     if(out.takeLast(3).count{x->x.first.category.isNotEmpty()&&x.first.category==it.first.category}>=3)v-=1.0
     v}.thenBy{-remaining.indexOf(it)})!!
   remaining.remove(pick);out+=pick}
  return out}
 /** 早跳分类：返回 ignore/trial/early/late/complete */
 fun classifySkip(listenedMs:Long,durationMs:Long,recent:List<Long>):String{
  if(listenedMs<=3000)return "ignore"
  val ratio=if(durationMs>0)listenedMs.toDouble()/durationMs else 0.0
  if(ratio>=0.90)return "complete"
  val seq=(recent+listenedMs).takeLast(3)
  if(seq.size==3&&seq.all{it in 10000..20000})return "trial"
  return if(listenedMs<=15000)"early" else "late"}
}
