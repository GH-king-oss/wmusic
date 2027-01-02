package com.wmusic.app
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * 音乐AI大脑：私有数据库（filesDir 下 SQLite，清缓存/清垃圾不删，卸载才删）。
 * 收藏、听歌记忆（完播/切歌/收藏权重）、分类习惯（常用靠前/置顶）全存这里，
 * SharedPreferences 只留设置与旧数据迁移源。备份/还原导出 JSON 文件。
 */
object Brain{
 private class Helper(c:Context):SQLiteOpenHelper(c,"brain.db",null,1){
  override fun onCreate(db:SQLiteDatabase){
   db.execSQL("CREATE TABLE fav(key TEXT PRIMARY KEY,json TEXT,ts INTEGER)")
   db.execSQL("CREATE TABLE song_stat(key TEXT PRIMARY KEY,json TEXT,plays INTEGER DEFAULT 0,completes INTEGER DEFAULT 0,skips INTEGER DEFAULT 0,last INTEGER DEFAULT 0)")
   db.execSQL("CREATE TABLE cat_stat(name TEXT PRIMARY KEY,count INTEGER DEFAULT 0,pinned INTEGER DEFAULT 0,pin_ts INTEGER DEFAULT 0,last INTEGER DEFAULT 0)")
   db.execSQL("CREATE TABLE kv(k TEXT PRIMARY KEY,v TEXT)")}
  override fun onUpgrade(db:SQLiteDatabase,o:Int,n:Int){}}
 private var helper:Helper?=null
 @Synchronized private fun db(c:Context):SQLiteDatabase{
  if(helper==null){helper=Helper(c.applicationContext);migrate(c,helper!!.writableDatabase);ensureReco(c,helper!!.writableDatabase)}
  return helper!!.writableDatabase}
 // 旧 SharedPreferences 收藏/听过一次性迁入私有库，之后以库为准
 private fun migrate(c:Context,db:SQLiteDatabase){
  runCatching{
   db.rawQuery("SELECT v FROM kv WHERE k='migrated'",null).use{if(it.moveToFirst())return}
   val p=c.getSharedPreferences("wmusic",Context.MODE_PRIVATE)
   val fav=JSONArray(p.getString("fav","[]")?:"[]")
   for(i in 0 until fav.length()){val o=fav.getJSONObject(i);val s=Song.from(o)
    db.execSQL("INSERT OR IGNORE INTO fav(key,json,ts) VALUES(?,?,?)",arrayOf(s.key,o.toString(),System.currentTimeMillis()-i))}
   val heard=JSONArray(p.getString("heard","[]")?:"[]")
   for(i in 0 until heard.length()){val o=heard.getJSONObject(i);val s=Song.from(o)
    db.execSQL("INSERT OR IGNORE INTO song_stat(key,json,plays,last) VALUES(?,?,1,?)",
     arrayOf(s.key,o.toString(),System.currentTimeMillis()-i*1000L))}
   db.execSQL("INSERT OR REPLACE INTO kv(k,v) VALUES('migrated','1')")}}
 // ---- 收藏（私有库）----
 @Synchronized fun fav(c:Context):MutableList<Song>{
  val out=mutableListOf<Song>()
  runCatching{db(c).rawQuery("SELECT json FROM fav ORDER BY ts DESC",null).use{cur->
   while(cur.moveToNext())runCatching{out+=Song.from(JSONObject(cur.getString(0)?:""))}}} ;return out}
 @Synchronized fun setFav(c:Context,l:List<Song>){runCatching{
  val d=db(c);d.beginTransaction()
  try{d.execSQL("DELETE FROM fav")
   l.forEachIndexed{i,s->d.execSQL("INSERT OR REPLACE INTO fav(key,json,ts) VALUES(?,?,?)",
    arrayOf(s.key,s.toJson().toString(),System.currentTimeMillis()-i))}
   d.setTransactionSuccessful()}finally{d.endTransaction()}}}
 // ---- 听歌记忆 ----
 @Synchronized fun onPlay(c:Context,s:Song){if(learningOff(c))return;runCatching{val d=db(c)
  ensureSongRow(d,s)
  d.execSQL("UPDATE song_stat SET json=?,plays=plays+1,last=?,work_key=?,variant_key=?,singer_norm=? WHERE key=?",
   arrayOf(s.toJson().toString(),System.currentTimeMillis(),Reco.workKey(s),Reco.variantKey(s),Reco.singerNorm(s.singer),s.key))}}
 @Synchronized fun onComplete(c:Context,s:Song){runCatching{db(c).execSQL(
  "UPDATE song_stat SET completes=completes+1,last=? WHERE key=?",arrayOf(System.currentTimeMillis(),s.key))}}
 @Synchronized fun onSkip(c:Context,s:Song){runCatching{db(c).execSQL(
  "UPDATE song_stat SET skips=skips+1 WHERE key=?",arrayOf(s.key))}}
 data class Stat(val plays:Int,val completes:Int,val skips:Int,val last:Long)
 @Synchronized fun stats(c:Context):Map<String,Stat>{
  val out=mutableMapOf<String,Stat>()
  runCatching{db(c).rawQuery("SELECT key,plays,completes,skips,last FROM song_stat",null).use{cur->
   while(cur.moveToNext())out[cur.getString(0)]=Stat(cur.getInt(1),cur.getInt(2),cur.getInt(3),cur.getLong(4))}}
  return out}
 @Synchronized fun heardKeys(c:Context):Set<String> = stats(c).keys
 /** 歌手亲和：听得多/完播多/收藏的歌手权重高，切歌多降权 */
 @Synchronized fun singerAffinity(c:Context):Map<String,Double>{
  val out=mutableMapOf<String,Double>()
  runCatching{db(c).rawQuery("SELECT json,plays,completes,skips FROM song_stat",null).use{cur->
   while(cur.moveToNext()){val s=Song.from(JSONObject(cur.getString(0)))
    val w=cur.getInt(1)*1.0+cur.getInt(2)*2.0-cur.getInt(3)*1.5
    if(s.singer.isNotBlank())out[s.singer]=(out[s.singer]?:0.0)+w}}}
  fav(c).forEach{if(it.singer.isNotBlank())out[it.singer]=(out[it.singer]?:0.0)+5.0}
  return out}
 /**
  * 三模式权重（超越汽水：本地画像，不靠云端）：
  * 熟悉=听过/收藏/完播/同歌手强权重，切歌多的压下去；
  * 新鲜=没听过强权重+新歌加成，收藏歌手只留一点防跑偏；
  * 默认=平衡。随机抖动保探索，不被习惯固死。
  */
 fun rank(c:Context,list:List<Song>,mode:String):List<Song>{
  val st=stats(c);val favKeys=fav(c).map{it.key}.toSet();val aff=singerAffinity(c)
  val now=System.currentTimeMillis();val rnd=kotlin.random.Random(now)
  fun score(s:Song):Double{
   val t=st[s.key];val heard=t!=null
   val base=(t?.plays?:0)*1.0+(t?.completes?:0)*2.5-(t?.skips?:0)*3.0
   val singerW=(aff[s.singer]?:0.0).coerceIn(-5.0,20.0)
   val isNew=s.publish>0&&now-s.publish in 0..30L*24*3600*1000
   return when(mode){
    "熟悉"->(if(heard)30.0 else 0.0)+(if(s.key in favKeys)25.0 else 0.0)+base+singerW*1.5+rnd.nextDouble(8.0)
    "新鲜"->(if(heard)-40.0 else 30.0)+(if(isNew)12.0 else 0.0)+singerW*0.3-(t?.skips?:0)*3.0+rnd.nextDouble(18.0)
    else->(if(heard)10.0 else 12.0)+(if(s.key in favKeys)10.0 else 0.0)+base*0.6+singerW*0.8+(if(isNew)5.0 else 0.0)+rnd.nextDouble(14.0)}}
  // 分数只算一次:旧版sortedByDescending每次比较重算随机抖动,比较结果前后矛盾,
  // 熟悉/新鲜排序被随机冲烂(模式不精准根源),还可能触发排序契约异常
  val last=VariantStore.lastBatch(c) // 与decide同规则:上一批零重合硬排除
  val scored=list.filter{Reco.workKey(it) !in last}
   .distinctBy{it.key}.map{it to score(it)}
   .sortedByDescending{it.second}.map{it.first}
  val heardKeys=st.keys
  return when(mode){
   // 新鲜:有足够没听过的就只播没听过的,不混熟歌
   "新鲜"->{val unheard=scored.filter{it.key !in heardKeys}
    if(unheard.size>=10)unheard else scored}
   // 熟悉:听过/收藏的排最前成组,后面才探索,不被榜单新歌冲掉
   "熟悉"->{val known=scored.filter{it.key in heardKeys||it.key in favKeys}
    if(known.size>=5)known+scored.filter{it.key !in heardKeys&&it.key !in favKeys} else scored}
   else->scored}}
 /** 熟悉模式种子:收藏+常听/完播多的歌。榜单池里可能一首熟歌都没有,
  *  不注入种子,熟悉模式就只是榜单随机,进不了相应模式 */
 @Volatile private var familiarCache:Pair<Long,List<Song>>?=null
 @Synchronized fun familiarSeed(c:Context,limit:Int=40):List<Song>{
  val cached=familiarCache
  if(cached!=null&&System.currentTimeMillis()-cached.first<30_000)return cached.second.take(limit)
  val out=mutableListOf<Song>();val seen=mutableSetOf<String>()
  fav(c).forEach{if(seen.add(it.key))out+=it}
  runCatching{db(c).rawQuery(
   "SELECT json FROM song_stat ORDER BY completes DESC,plays DESC,last DESC LIMIT 80",null).use{cur->
   while(cur.moveToNext())runCatching{val s=Song.from(JSONObject(cur.getString(0)?:""))
    if(s.name.isNotBlank()&&seen.add(s.key))out+=s}}}
  familiarCache=System.currentTimeMillis() to out.toList()
  return out.take(limit)}

 // ---- 三模式推荐记忆（0.3.237：只加表加字段，user_version保持1）----
 @Volatile var sessionNoRecord=false
 private fun ensureReco(c:Context,d:SQLiteDatabase){runCatching{
  val cols=mutableSetOf<String>()
  d.rawQuery("PRAGMA table_info(song_stat)",null).use{cur->while(cur.moveToNext())cols+=cur.getString(1)}
  listOf("work_key TEXT","variant_key TEXT","singer_norm TEXT","early_skips INTEGER DEFAULT 0",
   "early_level INTEGER DEFAULT 0","last_early_skip INTEGER DEFAULT 0","early_guard_until INTEGER DEFAULT 0",
   "dislike_until INTEGER DEFAULT 0","late_guard_until INTEGER DEFAULT 0","exposures INTEGER DEFAULT 0",
   "last_exposure INTEGER DEFAULT 0","last_complete INTEGER DEFAULT 0","listen_ms INTEGER DEFAULT 0")
   .forEach{def->if(def.substringBefore(' ') !in cols)d.execSQL("ALTER TABLE song_stat ADD COLUMN $def")}
  d.execSQL("CREATE INDEX IF NOT EXISTS idx_song_work ON song_stat(work_key)")
  d.execSQL("CREATE INDEX IF NOT EXISTS idx_song_singer ON song_stat(singer_norm)")
  d.execSQL("CREATE TABLE IF NOT EXISTS play_event(id INTEGER PRIMARY KEY AUTOINCREMENT,work_key TEXT,song_key TEXT,event TEXT,position_ms INTEGER,duration_ms INTEGER,listen_ratio REAL,mode TEXT,category TEXT,slot TEXT,channel TEXT,queue_pos INTEGER,ts INTEGER)")
  d.execSQL("CREATE INDEX IF NOT EXISTS idx_event_ts ON play_event(ts)")
  d.execSQL("CREATE TABLE IF NOT EXISTS singer_aff(singer_norm TEXT PRIMARY KEY,score REAL DEFAULT 0,completes INTEGER DEFAULT 0,early_skips INTEGER DEFAULT 0,last INTEGER DEFAULT 0)")
  d.execSQL("CREATE TABLE IF NOT EXISTS cat_aff(name TEXT PRIMARY KEY,score REAL DEFAULT 0,completes INTEGER DEFAULT 0,early_skips INTEGER DEFAULT 0,last INTEGER DEFAULT 0)")
  d.execSQL("CREATE TABLE IF NOT EXISTS user_block(kind TEXT,target TEXT,until INTEGER,created INTEGER,PRIMARY KEY(kind,target))")
  d.execSQL("CREATE TABLE IF NOT EXISTS reco_delete_mark(kind TEXT,target TEXT,created INTEGER,PRIMARY KEY(kind,target))")
  // 回填归一键（分批上限，旧数据不编造时长/完播时间）
  d.rawQuery("SELECT key,json FROM song_stat WHERE work_key IS NULL OR work_key='' LIMIT 5000",null).use{cur->
   while(cur.moveToNext())runCatching{val song=Song.from(JSONObject(cur.getString(1)?:""))
    d.execSQL("UPDATE song_stat SET work_key=?,variant_key=?,singer_norm=? WHERE key=?",
     arrayOf(Reco.workKey(song),Reco.variantKey(song),Reco.singerNorm(song.singer),cur.getString(0)))}}}}
 fun recoEnabled(c:Context)=Store.getStr(c,"reco_v2","1")!="0"
 fun exploreLevel(c:Context)="平衡" // 探索强度属第二阶段，第一阶段固定平衡
 fun setExploreLevel(c:Context,v:String)=Store.putStr(c,"explore_level",v)
 fun pauseLearning(c:Context)=Store.getStr(c,"pause_learning","0")=="1"
 fun setPauseLearning(c:Context,v:Boolean)=Store.putStr(c,"pause_learning",if(v)"1" else "0")
 fun timeLearning(c:Context)=false // 时段学习属第三阶段，第一阶段关闭
 fun setTimeLearning(c:Context,v:Boolean)=Store.putStr(c,"time_learning",if(v)"1" else "0")
 fun learningOff(c:Context)=pauseLearning(c)||sessionNoRecord
 @Synchronized fun nextSeed(c:Context,key:String):Long{
  val cur=runCatching{db(c).rawQuery("SELECT v FROM kv WHERE k=?",arrayOf("seed_$key")).use{
   if(it.moveToFirst())it.getString(0)?.toLongOrNull()?:0L else 0L}}.getOrDefault(0L)
  val next=if(cur<0||cur>1000000)1L else cur+1
  runCatching{db(c).execSQL("INSERT OR REPLACE INTO kv(k,v) VALUES(?,?)",arrayOf("seed_$key",next.toString()))}
  return next}
 private fun ensureSongRow(d:SQLiteDatabase,s:Song){
  d.execSQL("INSERT OR IGNORE INTO song_stat(key,json,plays,last,work_key,variant_key,singer_norm) VALUES(?,?,0,?,?,?,?)",
   arrayOf(s.key,s.toJson().toString(),System.currentTimeMillis(),Reco.workKey(s),Reco.variantKey(s),Reco.singerNorm(s.singer)))}
 private fun event(c:Context,s:Song,ev:String,pos:Long=0,dur:Long=0,mode:String="",cat:String="",slot:String="",channel:String="",qpos:Int=-1){
  if(learningOff(c))return
  runCatching{db(c).execSQL("INSERT INTO play_event(work_key,song_key,event,position_ms,duration_ms,listen_ratio,mode,category,slot,channel,queue_pos,ts) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
   arrayOf(Reco.workKey(s),s.key,ev,pos,dur,if(dur>0)pos.toDouble()/dur else 0.0,mode,cat,slot,channel,qpos,System.currentTimeMillis()))
   db(c).execSQL("DELETE FROM play_event WHERE id NOT IN (SELECT id FROM play_event ORDER BY id DESC LIMIT 30000)")}}
 private fun affAdd(c:Context,s:Song,cat:String,singerDelta:Double,catDelta:Double,complete:Boolean=false,early:Boolean=false){
  if(learningOff(c))return;val d=db(c);val now=System.currentTimeMillis();val sn=Reco.singerNorm(s.singer)
  if(sn.isNotEmpty()&&singerDelta!=0.0){d.execSQL("INSERT OR IGNORE INTO singer_aff(singer_norm,score,last) VALUES(?,0,?)",arrayOf(sn,now))
   d.execSQL("UPDATE singer_aff SET score=score+?,completes=completes+?,early_skips=early_skips+?,last=? WHERE singer_norm=?",
    arrayOf(singerDelta,if(complete)1 else 0,if(early)1 else 0,now,sn))}
  if(cat.isNotEmpty()&&catDelta!=0.0){d.execSQL("INSERT OR IGNORE INTO cat_aff(name,score,last) VALUES(?,0,?)",arrayOf(cat,now))
   d.execSQL("UPDATE cat_aff SET score=score+?,completes=completes+?,early_skips=early_skips+?,last=? WHERE name=?",
    arrayOf(catDelta,if(complete)1 else 0,if(early)1 else 0,now,cat))}}
 @Synchronized fun recordStart(c:Context,s:Song,mode:String,cat:String,slot:String){
  if(learningOff(c))return;runCatching{val d=db(c);ensureSongRow(d,s)
   d.execSQL("UPDATE song_stat SET json=?,work_key=?,variant_key=?,singer_norm=? WHERE key=?",
    arrayOf(s.toJson().toString(),Reco.workKey(s),Reco.variantKey(s),Reco.singerNorm(s.singer),s.key))}
  event(c,s,"start",0,0,mode,cat,slot)}
 @Synchronized fun addListen(c:Context,s:Song,ms:Long){
  if(learningOff(c)||ms<=0)return;runCatching{val d=db(c);ensureSongRow(d,s)
   d.execSQL("UPDATE song_stat SET listen_ms=COALESCE(listen_ms,0)+? WHERE work_key=?",arrayOf(ms,Reco.workKey(s)))
   val today=java.text.SimpleDateFormat("yyyyMMdd").format(java.util.Date())
   val k="listen_today_$today";val cur=Store.getStr(c,k,"0").toLongOrNull()?:0
   Store.putStr(c,k,(cur+ms).toString())}}
 @Synchronized fun recordComplete(c:Context,s:Song,mode:String,cat:String){
  if(learningOff(c))return;runCatching{val d=db(c);ensureSongRow(d,s);val now=System.currentTimeMillis()
   d.execSQL("UPDATE song_stat SET last_complete=?,early_skips=0,early_level=0,early_guard_until=0 WHERE work_key=?",arrayOf(now,Reco.workKey(s)))}
  affAdd(c,s,cat,1.0,0.5,complete=true);event(c,s,"complete",0,0,mode,cat);invalidateDecideCache()}
 @Synchronized fun recordFav(c:Context,s:Song,cat:String){if(learningOff(c))return
  runCatching{val d=db(c);ensureSongRow(d,s)
   d.execSQL("UPDATE song_stat SET early_skips=0,early_level=0,early_guard_until=0 WHERE work_key=?",arrayOf(Reco.workKey(s)))}
  affAdd(c,s,cat,4.0,2.0);event(c,s,"fav",0,0,"",cat)}
 @Synchronized fun recordDownload(c:Context,s:Song,cat:String){if(!learningOff(c)){affAdd(c,s,cat,2.0,1.0);event(c,s,"download",0,0,"",cat)}}
 @Synchronized fun recordError(c:Context,s:Song){event(c,s,"error")}
 @Synchronized fun recordExposure(c:Context,s:Song,mode:String,cat:String){
  if(learningOff(c))return;runCatching{val d=db(c);ensureSongRow(d,s)
   d.execSQL("UPDATE song_stat SET exposures=COALESCE(exposures,0)+1,last_exposure=? WHERE work_key=?",
    arrayOf(System.currentTimeMillis(),Reco.workKey(s)))};event(c,s,"exposure",0,0,mode,cat)}
 /** 早跳：返回等级；90天没再犯先降一级，完播/收藏/听过60秒由调用方清零 */
 @Synchronized fun recordEarlySkip(c:Context,s:Song,mode:String,cat:String):Int{
  if(learningOff(c))return 0;var level=1;runCatching{val d=db(c);ensureSongRow(d,s);val now=System.currentTimeMillis()
   var oldLevel=0;var lastEarly=0L
   d.rawQuery("SELECT COALESCE(MAX(early_level),0),COALESCE(MAX(last_early_skip),0) FROM song_stat WHERE work_key=?",arrayOf(Reco.workKey(s))).use{
    if(it.moveToFirst()){oldLevel=it.getInt(0);lastEarly=it.getLong(1)}}
   if(lastEarly>0&&now-lastEarly>90L*24*3600*1000)oldLevel=maxOf(0,oldLevel-1)
   level=minOf(4,oldLevel+1)
   d.execSQL("UPDATE song_stat SET early_skips=COALESCE(early_skips,0)+1,early_level=?,last_early_skip=?,early_guard_until=? WHERE work_key=?",
    arrayOf(level,now,now+Reco.earlyGuardDays(level)*24L*3600*1000,Reco.workKey(s)))}
  // 歌手3首不同歌/分类5首才降权
  runCatching{val d=db(c);val since=System.currentTimeMillis()-30L*24*3600*1000
   fun distinctWorks(cond:String,arg:String):Int=d.rawQuery(
    "SELECT COUNT(DISTINCT work_key) FROM play_event WHERE event='early_skip' AND ts>? AND $cond",arrayOf(since.toString(),arg)).use{
    if(it.moveToFirst())it.getInt(0) else 0}
   val sn=Reco.singerNorm(s.singer)
   // 本次事件尚未落盘，distinct+1含本首
   if(sn.isNotEmpty()&&distinctWorks("song_key IN (SELECT key FROM song_stat WHERE singer_norm=?)",sn)+1>=3)affAdd(c,s,"",-1.2,0.0,early=true)
   if(cat.isNotEmpty()&&distinctWorks("category=?",cat)+1>=5)affAdd(c,s,cat,0.0,-0.5,early=true)}
  event(c,s,"early_skip",0,0,mode,cat);invalidateDecideCache();return level}
 @Synchronized fun undoEarlySkip(c:Context,s:Song){runCatching{val d=db(c)
  d.execSQL("UPDATE song_stat SET early_skips=MAX(0,COALESCE(early_skips,0)-1),early_level=MAX(0,COALESCE(early_level,0)-1),early_guard_until=0 WHERE work_key=?",arrayOf(Reco.workKey(s)))
  d.execSQL("DELETE FROM play_event WHERE id=(SELECT MAX(id) FROM play_event WHERE work_key=? AND event='early_skip')",arrayOf(Reco.workKey(s)))}}
 @Synchronized fun clearEarly(c:Context,s:Song){runCatching{db(c).execSQL(
  "UPDATE song_stat SET early_skips=0,early_level=0,early_guard_until=0 WHERE work_key=?",arrayOf(Reco.workKey(s)))}}
 @Synchronized fun recordLateSkip(c:Context,s:Song,mode:String,cat:String,ratio:Double){
  if(learningOff(c))return;runCatching{val d=db(c);ensureSongRow(d,s)
   val days=when{mode=="新鲜"->3+((1-ratio)*11).toInt();mode=="默认"->1+((1-ratio)*2).toInt();else->0}
   if(days>0)d.execSQL("UPDATE song_stat SET late_guard_until=? WHERE work_key=?",
    arrayOf(System.currentTimeMillis()+days*24L*3600*1000,Reco.workKey(s)))}
  affAdd(c,s,cat,-0.2,0.0);event(c,s,"late_skip",0,0,mode,cat);invalidateDecideCache()}
 /** 显式反馈，返回撤销凭据JSON */
 @Synchronized fun feedback(c:Context,s:Song,kind:String,cat:String):String{
  val d=db(c);ensureSongRow(d,s);val now=System.currentTimeMillis();val undo=JSONObject()
  undo.put("kind",kind);undo.put("song",s.toJson());undo.put("cat",cat)
  when(kind){
   "dislike"->{d.execSQL("UPDATE song_stat SET dislike_until=? WHERE work_key=?",arrayOf(now+60L*24*3600*1000,Reco.workKey(s)))
    affAdd(c,s,cat,-2.0,-1.0,early=true)}
   "less_singer"->{val sn=Reco.singerNorm(s.singer);undo.put("target",sn)
    d.execSQL("INSERT OR REPLACE INTO user_block(kind,target,until,created) VALUES('less_singer',?,?,?)",arrayOf(sn,now+30L*24*3600*1000,now))
    affAdd(c,s,"",-3.0,0.0)}
   "less_style"->{val target=cat.ifEmpty{"未分类"};undo.put("target",target)
    d.execSQL("INSERT OR REPLACE INTO user_block(kind,target,until,created) VALUES('less_style',?,?,?)",arrayOf(target,now+30L*24*3600*1000,now))
    if(cat.isNotEmpty())affAdd(c,s,cat,0.0,-3.0)}}
  event(c,s,kind,0,0,"",cat);invalidateDecideCache();return undo.toString()}
 @Synchronized fun undoFeedback(c:Context,undoText:String){runCatching{
  val o=JSONObject(undoText);val s=Song.from(o.getJSONObject("song"));val d=db(c)
  when(o.optString("kind")){
   "dislike"->d.execSQL("UPDATE song_stat SET dislike_until=0 WHERE work_key=?",arrayOf(Reco.workKey(s)))
   "less_singer"->{d.execSQL("DELETE FROM user_block WHERE kind='less_singer' AND target=?",arrayOf(o.optString("target")));affAdd(c,s,"",3.0,0.0)}
   "less_style"->{d.execSQL("DELETE FROM user_block WHERE kind='less_style' AND target=?",arrayOf(o.optString("target")))
    val cat=o.optString("cat");if(cat.isNotEmpty())affAdd(c,s,cat,0.0,3.0)}}
  invalidateDecideCache()}}
 @Synchronized fun memoryMap(c:Context):Map<String,Reco.Memory>{
  val favWorks=fav(c).map{Reco.workKey(it)}.toSet();val out=mutableMapOf<String,Reco.Memory>()
  runCatching{db(c).rawQuery("SELECT work_key,json,plays,completes,last,COALESCE(last_complete,0),COALESCE(early_guard_until,0),COALESCE(dislike_until,0),COALESCE(late_guard_until,0),COALESCE(exposures,0),COALESCE(last_exposure,0),COALESCE(listen_ms,0),COALESCE(early_level,0) FROM song_stat",null).use{cur->
   while(cur.moveToNext()){val song=runCatching{Song.from(JSONObject(cur.getString(1)?:""))}.getOrNull()
    val w=cur.getString(0)?.takeIf{it.isNotEmpty()}?:song?.let{Reco.workKey(it)}?:continue
    val old=out[w]?:Reco.Memory()
    out[w]=Reco.Memory(old.plays+cur.getInt(2),old.completes+cur.getInt(3),maxOf(old.lastPlay,cur.getLong(4)),
     maxOf(old.lastComplete,cur.getLong(5)),maxOf(old.earlyGuardUntil,cur.getLong(6)),
     maxOf(old.dislikeUntil,cur.getLong(7)),maxOf(old.lateGuardUntil,cur.getLong(8)),
     old.exposures+cur.getInt(9),maxOf(old.lastExposure,cur.getLong(10)),w in favWorks,
     old.listenMs+cur.getLong(11),maxOf(old.earlyLevel,cur.getInt(12)))}}}
  favWorks.forEach{w->if(w !in out)out[w]=Reco.Memory(fav=true)}
  return out}
 @Synchronized fun affinityMaps(c:Context):Pair<Map<String,Double>,Map<String,Double>>{
  val singer=mutableMapOf<String,Double>();val cat=mutableMapOf<String,Double>();val now=System.currentTimeMillis()
  // 旧历史派生（立即生效）+新账本（读时衰减）
  singerAffinity(c).forEach{(k,v)->singer[Reco.singerNorm(k)]=(singer[Reco.singerNorm(k)]?:0.0)+v}
  runCatching{db(c).rawQuery("SELECT singer_norm,score,last FROM singer_aff",null).use{cur->
   while(cur.moveToNext()){val decay=Math.pow(0.5,(now-cur.getLong(2)).toDouble()/(38.0*24*3600*1000))
    singer[cur.getString(0)]=(singer[cur.getString(0)]?:0.0)+cur.getDouble(1)*decay}}}
  runCatching{db(c).rawQuery("SELECT name,score,last FROM cat_aff",null).use{cur->
   while(cur.moveToNext()){val decay=Math.pow(0.5,(now-cur.getLong(2)).toDouble()/(75.0*24*3600*1000))
    cat[cur.getString(0)]=cur.getDouble(1)*decay}}}
  runCatching{db(c).rawQuery("SELECT name,count FROM cat_stat",null).use{cur->
   while(cur.moveToNext()){cat[cur.getString(0)]=(cat[cur.getString(0)]?:0.0)+minOf(6,cur.getInt(1))*0.5};Unit}}
  return singer to cat}
 @Synchronized fun blocks(c:Context):Pair<Set<String>,Set<String>>{
  val a=mutableSetOf<String>();val b=mutableSetOf<String>();val now=System.currentTimeMillis()
  runCatching{db(c).rawQuery("SELECT kind,target FROM user_block WHERE until=0 OR until>?",arrayOf(now.toString())).use{cur->
   while(cur.moveToNext())if(cur.getString(0)=="less_singer")a+=cur.getString(1) else b+=cur.getString(1)}}
  return a to b}
 fun timeBucket(hour:Int)=when(hour){in 5..10->"早上";in 11..16->"下午";in 17..22->"晚上";else->"深夜"}
 @Synchronized fun timePrefs(c:Context):Map<String,List<String>>{
  val counts=mutableMapOf<String,MutableMap<String,Int>>()
  runCatching{db(c).rawQuery("SELECT category,ts FROM play_event WHERE category<>'' AND event IN ('start','complete','fav')",null).use{cur->
   while(cur.moveToNext()){val h=java.util.Calendar.getInstance().apply{timeInMillis=cur.getLong(1)}.get(java.util.Calendar.HOUR_OF_DAY)
    val b=timeBucket(h);val m=counts.getOrPut(b){mutableMapOf()};m[cur.getString(0)]=(m[cur.getString(0)]?:0)+1}}}
  return counts.mapValues{it.value.entries.sortedByDescending{e->e.value}.take(3).map{e->e.key}}}
 // 毫秒级索引点击(0.3.307):decide输入(记忆/亲和/屏蔽)缓存30秒,预热时后台填充;
 // 原每次点击全表扫song_stat两遍+逐条JSON解析。显式反馈立即失效缓存,护栏不延迟。
 private class DecideInputs(val mem:Map<String,Reco.Memory>,val sa:Map<String,Double>,
  val ca:Map<String,Double>,val lessS:Set<String>,val lessC:Set<String>,val at:Long)
 @Volatile private var decideCache:DecideInputs?=null
 fun invalidateDecideCache(){decideCache=null}
 @Synchronized fun warmDecideCache(c:Context){decideInputs(c)}
 private fun decideInputs(c:Context):DecideInputs{
  val cur=decideCache
  if(cur!=null&&System.currentTimeMillis()-cur.at<300_000)return cur
  val (sa,ca)=affinityMaps(c);val (lessS,lessC)=blocks(c)
  val fresh=DecideInputs(memoryMap(c),sa,ca,lessS,lessC,System.currentTimeMillis())
  decideCache=fresh;return fresh}
 @Synchronized fun decide(c:Context,cands:List<Reco.Candidate>,mode:String,cat:String,seed:Long,target:Int=100):Reco.Result{
  // 组队时长门(0.3.315):几秒/十几秒片段不收入自动歌单,所有组队路径统一过门
  // 上一批零重合硬排除(0.3.316二次回炉):decide是全部自动组队中央门——点击
  // 兜底(fetchCategory金池/800ms fallback/冷启动实时搜、fetchMode池/熟歌暂定/
  // 网络定版)、成品组队、续批/补满、新歌续拉都经这里,上一批全部workKey
  // 在入口统一剔除,不靠各调用方自觉;填不满少出,绝不拿上一批凑数。
  // 续批时上一批=当前批,同样防补满/下一批与当前批重复。
  val last=VariantStore.lastBatch(c)
  val gated=cands.filter{!QueueGate.tooShort(it.song,it.category.ifEmpty{cat})&&
   Reco.workKey(it.song) !in last}
  if(!recoEnabled(c)){val songs=gated.map{it.song}.distinctBy{Reco.workKey(it)}.take(target)
   return Reco.Result(songs,songs.associate{it.key to "风格接近"},songs.associate{it.key to cat},emptyMap())}
  val inp=decideInputs(c);val sa=inp.sa;val ca=inp.ca;val lessS=inp.lessS;val lessC=inp.lessC
  val prefs=if(timeLearning(c))timePrefs(c) else emptyMap()
  val bucket=timeBucket(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))
  val preferred=prefs[bucket].orEmpty()
  val decided=Reco.decide(gated,mode,cat,exploreLevel(c),inp.mem,sa,ca,lessS,lessC,
   timeBonus={cand->if(cat.isEmpty()&&cand.category in preferred)4.0 else 0.0},
   now=System.currentTimeMillis(),seed=seed,target=target)
  return decided}
 /** 护栏作品指纹(不喜欢/早跳/完播窗口):变体快照选择逐首过滤,护栏不放宽。 */
 /** 听过作品指纹(播放/完播过):后台补新候选排除,不把听过的当新歌补进池。 */
 fun heardWorkKeys(c:Context):Set<String>{
  val inp=decideInputs(c)
  return inp.mem.entries.filter{(_,m)->m.plays>0||m.completes>0}
   .map{it.key}.toSet()}
 fun guardedWorkKeys(c:Context,mode:String):Set<String>{
  val inp=decideInputs(c);val now=System.currentTimeMillis();val day=24L*3600*1000
  return inp.mem.entries.filter{(_,m)->
   m.dislikeUntil>now||m.earlyGuardUntil>now||m.lateGuardUntil>now||
   (mode=="新鲜"&&m.lastComplete>0&&now-m.lastComplete<30*day)||
   (mode=="默认"&&m.lastComplete>0&&now-m.lastComplete<7*day)}.map{it.key}.toSet()}
 data class MemorySummary(val totalListenMs:Long,val todayListenMs:Long,val heardSongs:Int,
  val topSingers:List<Pair<String,Double>>,val topCats:List<Pair<String,Double>>,
  val recent:List<Song>,val disliked:List<Song>,val timePrefs:Map<String,List<String>>)
 @Synchronized fun memorySummary(c:Context):MemorySummary{
  val mem=memoryMap(c);val (sa,ca)=affinityMaps(c)
  val today=java.text.SimpleDateFormat("yyyyMMdd").format(java.util.Date())
  val recent=mutableListOf<Song>();val disliked=mutableListOf<Song>();val now=System.currentTimeMillis()
  runCatching{db(c).rawQuery("SELECT json,last,COALESCE(dislike_until,0) FROM song_stat ORDER BY last DESC LIMIT 200",null).use{cur->
   while(cur.moveToNext())runCatching{val s=Song.from(JSONObject(cur.getString(0)?:""))
    if(recent.size<50&&cur.getLong(1)>0)recent+=s
    if(cur.getLong(2)>now)disliked+=s}}}
  // 歌手显示名：从历史歌曲找回原名
  val names=mutableMapOf<String,String>()
  runCatching{db(c).rawQuery("SELECT json FROM song_stat LIMIT 2000",null).use{cur->
   while(cur.moveToNext())runCatching{val s=Song.from(JSONObject(cur.getString(0)?:""))
    names.putIfAbsent(Reco.singerNorm(s.singer),Reco.mainSinger(s.singer))}}}
  fav(c).forEach{names.putIfAbsent(Reco.singerNorm(it.singer),Reco.mainSinger(it.singer))}
  return MemorySummary(mem.values.sumOf{it.listenMs},Store.getStr(c,"listen_today_$today","0").toLongOrNull()?:0,
   mem.count{it.value.plays>0||it.value.completes>0},
   sa.entries.filter{it.value>0}.sortedByDescending{it.value}.take(30).map{(names[it.key]?:it.key) to it.value},
   ca.entries.filter{it.value>0}.sortedByDescending{it.value}.take(30).map{it.key to it.value},
   recent.distinctBy{Reco.workKey(it)},disliked.distinctBy{Reco.workKey(it)},timePrefs(c))}
 @Synchronized fun deleteSingerMemory(c:Context,displayName:String){runCatching{val d=db(c);val sn=Reco.singerNorm(displayName)
  d.execSQL("DELETE FROM singer_aff WHERE singer_norm=?",arrayOf(sn))
  d.execSQL("INSERT OR REPLACE INTO reco_delete_mark(kind,target,created) VALUES('singer',?,?)",arrayOf(sn,System.currentTimeMillis()))}}
 @Synchronized fun deleteCatMemory(c:Context,name:String){runCatching{val d=db(c)
  d.execSQL("DELETE FROM cat_aff WHERE name=?",arrayOf(name))
  d.execSQL("INSERT OR REPLACE INTO reco_delete_mark(kind,target,created) VALUES('cat',?,?)",arrayOf(name,System.currentTimeMillis()))}}
 @Synchronized fun clearDislike(c:Context,s:Song){runCatching{db(c).execSQL(
  "UPDATE song_stat SET dislike_until=0 WHERE work_key=?",arrayOf(Reco.workKey(s)))}}
 @Synchronized fun clearTimePrefs(c:Context){runCatching{db(c).execSQL(
  "UPDATE play_event SET category='' WHERE event IN ('start','complete','fav')")}}
 // ---- 分类习惯：常用靠前 + 置顶（后置顶插最前）----
 @Synchronized fun onCategory(c:Context,name:String){runCatching{val d=db(c)
  d.execSQL("INSERT OR IGNORE INTO cat_stat(name,count,last) VALUES(?,0,?)",arrayOf(name,System.currentTimeMillis()))
  d.execSQL("UPDATE cat_stat SET count=count+1,last=? WHERE name=?",arrayOf(System.currentTimeMillis(),name))}}
 @Synchronized fun togglePin(c:Context,name:String):Boolean{
  var pinned=false
  runCatching{val d=db(c)
   d.rawQuery("SELECT pinned FROM cat_stat WHERE name=?",arrayOf(name)).use{
    if(it.moveToFirst())pinned=it.getInt(0)==1}
   if(pinned)d.execSQL("UPDATE cat_stat SET pinned=0 WHERE name=?",arrayOf(name))
   else{d.execSQL("INSERT OR IGNORE INTO cat_stat(name,count,pinned,pin_ts) VALUES(?,0,1,?)",
     arrayOf(name,System.currentTimeMillis()))
    d.execSQL("UPDATE cat_stat SET pinned=1,pin_ts=? WHERE name=?",arrayOf(System.currentTimeMillis(),name))}}
  return !pinned}
 @Synchronized fun pinned(c:Context):Set<String>{
  val out=mutableSetOf<String>()
  runCatching{db(c).rawQuery("SELECT name FROM cat_stat WHERE pinned=1",null).use{cur->
   while(cur.moveToNext())out+=cur.getString(0)}};return out}
 /** 排序：置顶（后置顶在前）> 常用次数 > 最近使用 > 原序 */
 @Synchronized fun sortedCats(c:Context,names:List<String>):List<String>{
  data class Row(val count:Int,val pinned:Boolean,val pinTs:Long,val last:Long)
  val rows=mutableMapOf<String,Row>()
  runCatching{db(c).rawQuery("SELECT name,count,pinned,pin_ts,last FROM cat_stat",null).use{cur->
   while(cur.moveToNext())rows[cur.getString(0)]=Row(cur.getInt(1),cur.getInt(2)==1,cur.getLong(3),cur.getLong(4))}}
  return names.withIndex().sortedWith(compareByDescending<IndexedValue<String>>{rows[it.value]?.pinned==true}
   .thenByDescending{rows[it.value]?.pinTs?:0L}
   .thenByDescending{rows[it.value]?.count?:0}
   .thenByDescending{rows[it.value]?.last?:0L}
   .thenBy{it.index}).map{it.value}}
 // ---- AI大脑备份/还原（收藏+记忆+分类习惯+歌单+听过）----
 @Synchronized fun export(c:Context):String{
  val root=JSONObject();root.put("app","wmusic-brain");root.put("version",1)
  root.put("exportedAt",System.currentTimeMillis())
  val d=db(c)
  fun dump(table:String,cols:List<String>):JSONArray{val a=JSONArray()
   d.rawQuery("SELECT ${cols.joinToString(",")} FROM $table",null).use{cur->
    while(cur.moveToNext()){val o=JSONObject();cols.forEachIndexed{i,col->
     o.put(col,when(cur.getType(i)){1->cur.getLong(i);else->cur.getString(i)?:""})};a.put(o)}}
   return a}
  root.put("fav",dump("fav",listOf("key","json","ts")))
  root.put("song_stat",dump("song_stat",listOf("key","json","plays","completes","skips","last")))
  root.put("cat_stat",dump("cat_stat",listOf("name","count","pinned","pin_ts","last")))
  runCatching{root.put("singer_aff",dump("singer_aff",listOf("singer_norm","score","completes","early_skips","last")))}
  runCatching{root.put("cat_aff",dump("cat_aff",listOf("name","score","completes","early_skips","last")))}
  runCatching{root.put("user_block",dump("user_block",listOf("kind","target","until","created")))}
  runCatching{root.put("reco_delete_mark",dump("reco_delete_mark",listOf("kind","target","created")))}
  runCatching{root.put("play_event",dump("play_event",listOf("work_key","song_key","event","position_ms","duration_ms","listen_ratio","mode","category","slot","channel","queue_pos","ts")))}
  val pl=JSONArray();Store.playlists(c).forEach{p->val sa=JSONArray();p.songs.forEach{sa.put(it.toJson())}
   pl.put(JSONObject().put("name",p.name).put("songs",sa))}
  root.put("playlists",pl)
  val heard=JSONArray();Store.heard(c).forEach{heard.put(it.toJson())};root.put("heard",heard)
  root.put("quality",Store.getStr(c,"quality","320k"))
  return root.toString()}
 @Synchronized fun import(c:Context,text:String):String{
  val root=JSONObject(text)
  require(root.optString("app")=="wmusic-brain"){"不是万律归宗AI大脑备份文件"}
  require(root.optInt("version",1)<=2){"备份版本过新，请升级App后再还原"}
  val d=db(c);d.beginTransaction()
  try{
   fun load(table:String,cols:List<String>){val a=root.optJSONArray(table)?:return
    require(a.length()<=20000){"备份数据异常（条数过多）"}
    d.execSQL("DELETE FROM $table")
    for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue
     d.execSQL("INSERT OR REPLACE INTO $table(${cols.joinToString(",")}) VALUES(${cols.joinToString(","){"?"}})",
      cols.map{o.opt(it)?.toString()?:""}.toTypedArray())}}
   load("fav",listOf("key","json","ts"))
   // v1旧备份只有前6列：逐行按现有字段装，缺字段用默认，不硬塞
   val ss=root.optJSONArray("song_stat")
   if(ss!=null){require(ss.length()<=20000){"备份数据异常（条数过多）"};d.execSQL("DELETE FROM song_stat")
    val cols=listOf("key","json","plays","completes","skips","last")
    for(i in 0 until ss.length()){val o=ss.optJSONObject(i)?:continue
     d.execSQL("INSERT OR REPLACE INTO song_stat(${cols.joinToString(",")}) VALUES(${cols.joinToString(","){"?"}})",
      cols.map{o.opt(it)?.toString()?:"0"}.toTypedArray())}}
   load("cat_stat",listOf("name","count","pinned","pin_ts","last"))
   load("singer_aff",listOf("singer_norm","score","completes","early_skips","last"))
   load("cat_aff",listOf("name","score","completes","early_skips","last"))
   load("user_block",listOf("kind","target","until","created"))
   load("reco_delete_mark",listOf("kind","target","created"))
   val pe=root.optJSONArray("play_event")
   if(pe!=null&&pe.length()<=30000){d.execSQL("DELETE FROM play_event")
    val cols=listOf("work_key","song_key","event","position_ms","duration_ms","listen_ratio","mode","category","slot","channel","queue_pos","ts")
    for(i in 0 until pe.length()){val o=pe.optJSONObject(i)?:continue
     d.execSQL("INSERT INTO play_event(${cols.joinToString(",")}) VALUES(${cols.joinToString(","){"?"}})",
      cols.map{o.opt(it)?.toString()?:"0"}.toTypedArray())}}
   d.setTransactionSuccessful()}finally{d.endTransaction()}
  root.optJSONArray("playlists")?.let{a->if(a.length()<=500)
   Store.setPlaylists(c,List(a.length()){i->val o=a.optJSONObject(i)?:JSONObject();val sa=o.optJSONArray("songs")?:JSONArray()
    Playlist(o.optString("name"),MutableList(minOf(sa.length(),5000)){Song.from(sa.optJSONObject(it)?:JSONObject())})})}
  // 听过/音质一并还原（旧版只导出不还原，是遗漏）
  root.optJSONArray("heard")?.let{a->if(a.length()<=5000)
   Store.setHeard(c,List(minOf(a.length(),200)){Song.from(a.optJSONObject(it)?:JSONObject())})}
  root.optString("quality").takeIf{it in listOf("128k","320k","flac","Atmos","Master")}?.let{Store.putStr(c,"quality",it)}
  root.optJSONObject("settings")?.let{st->
   listOf("home_mode","home_cat","explore_level","pause_learning","time_learning","reco_v2").forEach{k->
    if(st.has(k))Store.putStr(c,k,st.optString(k))}
   sessionNoRecord=st.optString("session_no_record")=="1"
   val today=java.text.SimpleDateFormat("yyyyMMdd").format(java.util.Date())
   if(st.has("listen_today"))Store.putStr(c,"listen_today_$today",st.optString("listen_today"))}
  // 收藏同步回旧 prefs 镜像（双保险）
  val favList=fav(c);val fa=JSONArray();favList.forEach{fa.put(it.toJson())}
  c.getSharedPreferences("wmusic",Context.MODE_PRIVATE).edit().putString("fav",fa.toString()).apply()
  return "AI大脑已还原：收藏${favList.size}首 · 记忆${stats(c).size}首 · 歌单${Store.playlists(c).size}个"}
 /** AI大脑六项计数(0.3.313定稿三弹窗共用):收藏/记忆/歌单/分类习惯/听过历史/反馈,真实条数。 */
 @Synchronized fun brainCounts(c:Context):Map<String,Int>{
  val d=db(c);fun n(t:String)=runCatching{
   d.rawQuery("SELECT COUNT(*) FROM $t",null).use{cur->if(cur.moveToFirst())cur.getInt(0) else 0}}.getOrDefault(0)
  val pls=Store.playlists(c)
  return linkedMapOf("fav" to fav(c).size,"memory" to n("song_stat"),
   "playlists" to pls.size,"playlistSongs" to pls.sumOf{it.songs.size},
   "habit" to n("cat_stat"),"history" to n("play_event"),
   "feedback" to (n("user_block")+n("reco_delete_mark")))}
 @Synchronized fun cleanCounts(c:Context):Map<String,Int>{return brainCounts(c)}
 /** 备份文件预览(还原定稿弹窗):不导入只读计数与备份时间,格式不对抛错。 */
 fun preview(text:String):Pair<Long,Map<String,Int>>{
  val root=JSONObject(text)
  require(root.optString("app")=="wmusic-brain"){"不是万律归宗AI大脑备份文件"}
  fun len(k:String)=root.optJSONArray(k)?.length()?:0
  val pls=root.optJSONArray("playlists")
  var plSongs=0;if(pls!=null)for(i in 0 until pls.length())
   plSongs+=pls.optJSONObject(i)?.optJSONArray("songs")?.length()?:0
  return root.optLong("exportedAt") to linkedMapOf("fav" to len("fav"),
   "memory" to len("song_stat"),"playlists" to (pls?.length()?:0),
   "playlistSongs" to plSongs,"habit" to len("cat_stat"),
   "history" to len("play_event"),
   "feedback" to (len("user_block")+len("reco_delete_mark")))}
 /** 逐项清理(定稿六项):只删勾选项;一键总清=六项全选,调用方二次确认。 */
 @Synchronized fun clean(c:Context,cats:Set<String>):Int{
  val before=brainCounts(c).filterKeys{it in cats}.values.sum();val d=db(c)
  d.beginTransaction();try{
   if("fav" in cats)d.execSQL("DELETE FROM fav")
   if("memory" in cats)d.execSQL("DELETE FROM song_stat")
   if("history" in cats||"events" in cats)d.execSQL("DELETE FROM play_event")
   if("habit" in cats){d.execSQL("DELETE FROM cat_stat")
    runCatching{d.execSQL("DELETE FROM cat_aff")};runCatching{d.execSQL("DELETE FROM singer_aff")}}
   if("feedback" in cats){runCatching{d.execSQL("DELETE FROM user_block")}
    runCatching{d.execSQL("DELETE FROM reco_delete_mark")}}
   d.setTransactionSuccessful()}finally{d.endTransaction()}
  if("fav" in cats)Store.setFav(c,emptyList())
  if("playlists" in cats)Store.setPlaylists(c,emptyList())
  if("history" in cats||"events" in cats)Store.setHeard(c,emptyList())
  invalidateDecideCache();return before}
 // ---- 收藏单独备份/还原（与AI大脑全量备份分开，入口在收藏页+我的页）----
 @Synchronized fun exportFavorites(c:Context):String{
  val root=JSONObject();root.put("app","wmusic-favorites");root.put("version",1)
  root.put("exportedAt",System.currentTimeMillis())
  val a=JSONArray();fav(c).forEach{a.put(it.toJson())};root.put("fav",a)
  return root.toString()}
 @Synchronized fun importFavorites(c:Context,text:String):String{
  val root=JSONObject(text)
  val app=root.optString("app")
  require(app=="wmusic-favorites"||app=="wmusic-brain"){"不是万律归宗收藏/AI大脑备份文件"}
  // AI大脑全量备份的 fav 是表行{key,json,ts}，收藏备份的 fav 是歌曲对象，两种都认
  val a=root.optJSONArray("fav")?:JSONArray()
  require(a.length()<=20000){"备份数据异常（条数过多）"}
  val list=mutableListOf<Song>();val seen=mutableSetOf<String>()
  for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue
   val songJson=if(o.has("json"))runCatching{JSONObject(o.optString("json"))}.getOrNull()?:continue else o
   val s=Song.from(songJson);if(s.name.isBlank()||!seen.add(s.key))continue;list+=s}
  Store.setFav(c,list) // 私有库+prefs镜像一起写
  return "收藏已还原：${list.size}首"}
}
