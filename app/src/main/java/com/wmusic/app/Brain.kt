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
  if(helper==null){helper=Helper(c.applicationContext);migrate(c,helper!!.writableDatabase)}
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
 @Synchronized fun onPlay(c:Context,s:Song){runCatching{val d=db(c) // 安卓6 SQLite 无 UPSERT，用 IGNORE+UPDATE
  d.execSQL("INSERT OR IGNORE INTO song_stat(key,json,plays,last) VALUES(?,?,0,?)",
   arrayOf(s.key,s.toJson().toString(),System.currentTimeMillis()))
  d.execSQL("UPDATE song_stat SET json=?,plays=plays+1,last=? WHERE key=?",
   arrayOf(s.toJson().toString(),System.currentTimeMillis(),s.key))}}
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
  val scored=list.distinctBy{it.key}.map{it to score(it)}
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
 @Synchronized fun familiarSeed(c:Context,limit:Int=40):List<Song>{
  val out=mutableListOf<Song>();val seen=mutableSetOf<String>()
  fav(c).forEach{if(seen.add(it.key))out+=it}
  runCatching{db(c).rawQuery(
   "SELECT json FROM song_stat ORDER BY completes DESC,plays DESC,last DESC LIMIT 80",null).use{cur->
   while(cur.moveToNext())runCatching{val s=Song.from(JSONObject(cur.getString(0)?:""))
    if(s.name.isNotBlank()&&seen.add(s.key))out+=s}}}
  return out.take(limit)}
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
  val pl=JSONArray();Store.playlists(c).forEach{p->val sa=JSONArray();p.songs.forEach{sa.put(it.toJson())}
   pl.put(JSONObject().put("name",p.name).put("songs",sa))}
  root.put("playlists",pl)
  val heard=JSONArray();Store.heard(c).forEach{heard.put(it.toJson())};root.put("heard",heard)
  root.put("quality",Store.getStr(c,"quality","320k"))
  return root.toString()}
 @Synchronized fun import(c:Context,text:String):String{
  val root=JSONObject(text)
  require(root.optString("app")=="wmusic-brain"){"不是万律归宗AI大脑备份文件"}
  val d=db(c);d.beginTransaction()
  try{
   fun load(table:String,cols:List<String>){val a=root.optJSONArray(table)?:return
    require(a.length()<=20000){"备份数据异常（条数过多）"}
    d.execSQL("DELETE FROM $table")
    for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue
     d.execSQL("INSERT OR REPLACE INTO $table(${cols.joinToString(",")}) VALUES(${cols.joinToString(","){"?"}})",
      cols.map{o.opt(it)?.toString()?:""}.toTypedArray())}}
   load("fav",listOf("key","json","ts"))
   load("song_stat",listOf("key","json","plays","completes","skips","last"))
   load("cat_stat",listOf("name","count","pinned","pin_ts","last"))
   d.setTransactionSuccessful()}finally{d.endTransaction()}
  root.optJSONArray("playlists")?.let{a->if(a.length()<=500)
   Store.setPlaylists(c,List(a.length()){i->val o=a.optJSONObject(i)?:JSONObject();val sa=o.optJSONArray("songs")?:JSONArray()
    Playlist(o.optString("name"),MutableList(minOf(sa.length(),5000)){Song.from(sa.optJSONObject(it)?:JSONObject())})})}
  // 听过/音质一并还原（旧版只导出不还原，是遗漏）
  root.optJSONArray("heard")?.let{a->if(a.length()<=5000)
   Store.setHeard(c,List(minOf(a.length(),200)){Song.from(a.optJSONObject(it)?:JSONObject())})}
  root.optString("quality").takeIf{it in listOf("128k","320k","flac")}?.let{Store.putStr(c,"quality",it)}
  // 收藏同步回旧 prefs 镜像（双保险）
  val favList=fav(c);val fa=JSONArray();favList.forEach{fa.put(it.toJson())}
  c.getSharedPreferences("wmusic",Context.MODE_PRIVATE).edit().putString("fav",fa.toString()).apply()
  return "AI大脑已还原：收藏${favList.size}首 · 记忆${stats(c).size}首 · 歌单${Store.playlists(c).size}个"}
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
