package com.wmusic.app
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.graphics.Color as AndroidColor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import kotlin.math.*

val LyricFont=FontFamily(Font(R.font.lyric,FontWeight.Black))
// 标题字体:思源宋体Heavy子集(GB2312全字+符号,OFL1.1免费商用可嵌入,许可assets/title-font-LICENSE.txt,内部名Wmusic Title)
// 原图标题为宋体粗体:横细竖粗、衬线尖锐;方正清刻本悦宋更接近但商用嵌入须方正授权,未嵌入
val TitleFont=FontFamily(Font(R.font.title,FontWeight.Black))
// 右倾斜:字顶向右倒。真机截图基线斜升证明[0,1]是y随x剪切(整行斜),须用[1,0]才是x随y剪切(字顶右倒约6°)
fun Modifier.rightLean()=drawWithContent{withTransform({transform(Matrix().apply{this[1,0]=-0.11f});translate(size.height*0.11f,0f)}){this@drawWithContent.drawContent()}}
// 至臻母带开关小图标:标准对称三尖皇冠,三尖圆点+冠身+底线,替代♛符号
@Composable fun CrownDiamondIcon(color:Color,modifier:Modifier=Modifier){
 Canvas(modifier){
  val w=size.width;val h=size.height;val sw=w*.07f
  fun p(x:Float,y:Float)=Offset(w*x,h*y)
  // 三个尖顶上的圆点,左右严格对称,中尖最高
  drawCircle(color,w*.055f,p(.16f,.24f))
  drawCircle(color,w*.06f,p(.50f,.13f))
  drawCircle(color,w*.055f,p(.84f,.24f))
  // 标准皇冠冠身:左尖-左谷-中尖-右谷-右尖-底边
  val crown=Path().apply{moveTo(w*.12f,h*.78f);lineTo(w*.16f,h*.34f);lineTo(w*.35f,h*.56f)
   lineTo(w*.50f,h*.24f);lineTo(w*.65f,h*.56f);lineTo(w*.84f,h*.34f);lineTo(w*.88f,h*.78f);close()}
  drawPath(crown,color,style=androidx.compose.ui.graphics.drawscope.Stroke(width=sw,
   join=androidx.compose.ui.graphics.StrokeJoin.Round,cap=androidx.compose.ui.graphics.StrokeCap.Round))
  // 冠身中央小钻石
  val dia=Path().apply{moveTo(w*.5f,h*.58f);lineTo(w*.56f,h*.66f);lineTo(w*.5f,h*.74f);lineTo(w*.44f,h*.66f);close()}
  drawPath(dia,color)
  // 冠底细线
  drawLine(color,p(.18f,.90f),p(.82f,.90f),strokeWidth=sw*.85f,cap=androidx.compose.ui.graphics.StrokeCap.Round)}}
// 勾选圆与底图圆同心同径同色,不另加光晕/暗盘(突兀根源),调用方按底图实测传宽高:
// 模式底图(home_top 1260x802)圆63x53px=屏宽5.0%x图高6.6%,选中奶油实心盘#ECD3A7+深棕勾,未选半透细环;
// 音效底图(fx_panel 936x1856)精选圆32x28px、耳机圆30x30px,选中细金环盖住空心环+金勾,内透底图;
// 分类无底图圆,默认16dp金环。环外径=传入宽高,不内缩
@Composable fun SelectBadge(selected:Boolean,modifier:Modifier=Modifier,bw:Dp=16.dp,bh:Dp=16.dp,cream:Boolean=false){
 Canvas(modifier.size(bw,bh)){
  val w=size.width;val h=size.height;val c=Offset(w/2f,h/2f)
  val sw=min(w,h)*.13f // 环线宽:盖住底图空心环(~0.8dp)又不粗
  fun oval(brush:Brush,inset:Float=0f,stroke:Float=0f){
   val tl=Offset(inset,inset);val sz=androidx.compose.ui.geometry.Size(w-inset*2,h-inset*2)
   if(stroke>0f)drawOval(brush,tl,sz,style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))
   else drawOval(brush,tl,sz)}
  fun tick(color:Color,width:Float){
   val p=Path().apply{moveTo(c.x-w*.20f,c.y+h*.01f);lineTo(c.x-w*.06f,c.y+h*.17f);lineTo(c.x+w*.23f,c.y-h*.19f)}
   drawPath(p,color,style=androidx.compose.ui.graphics.drawscope.Stroke(width,cap=StrokeCap.Round,join=StrokeJoin.Round))}
  if(cream){
   if(selected){ // 奶油盘与底图默认卡选中圆同色同径,正好盖住空心环
    oval(Brush.radialGradient(listOf(Color(0xFFFEF1C8),Color(0xFFECD3A7),Color(0xFFE2C48E)),center=c,radius=max(w,h)/2f))
    tick(Color(0xFF71542C),min(w,h)*.11f)
   }else{ // 未选:半透白细环+内 faint 环,与底图熟悉/新鲜空心圆一致
    oval(Brush.linearGradient(listOf(Color.White.copy(.55f),Color.White.copy(.30f))),sw/2f,sw*.8f)
    oval(Brush.linearGradient(listOf(Color.White.copy(.22f),Color.White.copy(.10f))),min(w,h)*.10f,sw*.55f)}
  }else if(selected){
   // 细金环:色取底图选中环#E9C87E,线宽盖住底图灰环,不留双环;内不填,透底图
   oval(Brush.linearGradient(listOf(Color(0xFFFFE9B0),Color(0xFFE9C87E),Color(0xFFD9A441)),
    start=Offset(0f,0f),end=Offset(w,h)),sw/2f,sw)
   tick(Color(0xFFFFE9B0),min(w,h)*.12f)
  }else{
   // 未选:灰金细环#6E6A5E,与底图空心环同色,内透底图
   oval(Brush.linearGradient(listOf(Color(0xFF8A8474),Color(0xFF6E6A5E))),sw/2f,sw*.75f)}}}
val Bg=Color(0xFF050510);val Pink=Color(0xFFFF4FD8);val Cyan=Color(0xFF35D6FF);val Card=Color(0xFF171233);val Gold=Color(0xFFFFC95C)
val Categories get()=MusicCats.map{it.name} // 53一级分类（279子目录见 Categories.kt）
enum class Tab(val label:String,val icon:String){HOME("主页","⌂"),DOWNLOAD("下载","↓"),PLAY("播放","▶"),FAV("收藏","♥"),MINE("我的","◉")}
enum class Overlay{NONE,SEARCH,CHART,PLAYLISTS,SOURCES}

class MainActivity:ComponentActivity(){
 override fun onCreate(b:Bundle?){super.onCreate(b)
  // 沉浸式垫底:窗口铺满到物理底边,状态/导航栏透明;否则系统预留导航栏区,胶囊下方留一整块黑空间(真机反馈)
  enableEdgeToEdge(statusBarStyle=SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
   navigationBarStyle=SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
  val prev=Thread.getDefaultUncaughtExceptionHandler()
  Thread.setDefaultUncaughtExceptionHandler{th,e->runCatching{java.io.File(filesDir,"crash.log").writeText(
   java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())+"\n"+android.util.Log.getStackTraceString(e))};prev?.uncaughtException(th,e)}
  // 秒进:窗口底先刷深色(启动窗退出到首帧之间不再闪白),首帧直接出主页;
  // Player.init(读存档+DNS预热+音源引擎预热)与通知权限延到首帧后,不堵冷启动
  // (点歌路径playList/prefetch自带init,首帧后立刻点也不会缺初始化)
  window.decorView.setBackgroundColor(0xFF050510.toInt())
  VariantStore.loadAsync(this) // 冷启动秒播:变体快照与首帧并行加载,点击不等预热
  setContent{App()}
  android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
   runCatching{Player.init(this@MainActivity)}},300)
  android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
   if(Build.VERSION.SDK_INT>=33)runCatching{requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),1)}},1500)}}

@Composable fun StarfieldBg(){
 Canvas(Modifier.fillMaxSize()){for(i in 0 until 220){
  val x=((i*173)%1000)/1000f*size.width;val y=((i*311)%1000)/1000f*size.height
  drawCircle(if(i%3==0)Pink else if(i%3==1)Cyan else Color.White,1f+(i%3),Offset(x,y),alpha=0.25f+(i%5)*0.12f)}}}

@Composable fun SearchGlyph(sz:androidx.compose.ui.unit.Dp=21.dp){Canvas(Modifier.size(sz)){
 val w=size.width;val h=size.height;val sw=w*0.09f
 drawCircle(Color.White,w*0.33f,Offset(w*0.42f,h*0.42f),
  style=androidx.compose.ui.graphics.drawscope.Stroke(sw))
 drawLine(Color.White,Offset(w*0.66f,h*0.66f),Offset(w*0.90f,h*0.90f),sw*1.15f,StrokeCap.Round)}}
@Composable fun MicGlyph(sz:androidx.compose.ui.unit.Dp=21.dp){Canvas(Modifier.size(sz)){
 val w=size.width;val h=size.height;val sw=w*0.07f
 val stroke=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round)
 // 定稿麦克风：白色描边胶囊 + U 形托架 + 竖杆底座
 drawRoundRect(Color.White,Offset(w*0.38f,h*0.06f),androidx.compose.ui.geometry.Size(w*0.24f,h*0.50f),
  androidx.compose.ui.geometry.CornerRadius(w*0.14f,w*0.14f),style=stroke)
 drawArc(Color.White,15f,150f,false,Offset(w*0.20f,h*0.28f),
  androidx.compose.ui.geometry.Size(w*0.60f,h*0.52f),style=stroke)
 drawLine(Color.White,Offset(w*0.50f,h*0.80f),Offset(w*0.50f,h*0.92f),sw,StrokeCap.Round)
 drawLine(Color.White,Offset(w*0.34f,h*0.94f),Offset(w*0.66f,h*0.94f),sw,StrokeCap.Round)}}

/** 三模式候选五路：榜单轮换/新歌/搜索长尾/常听歌手/分类探索；种子持久化，严格守类不串类。 */
object RadioEngine{
 private val chartIds=listOf("3778678","19723756","3779629","2884035","991319590","10520166","5059642708","71384707","5059661515","5059633707","2250011882","3001835560")
 fun strictCatFilter(cat:String,list:List<Song>):List<Song>{
  val djOk=cat in setOf("DJ/电音","抖音","动感健身","快乐时光","短视频二创形态")
  val kidOk=cat=="儿歌亲子";val operaOk=cat=="戏曲/传统曲艺"
  val talkOk=cat in setOf("深夜电台","播客/有声内容","搞笑/神曲/恶搞","助眠","冥想/瑜伽/正念","胎教/孕产")
  val base=list.filter{song->val t=song.name+" "+song.singer+" "+song.album
   (djOk||!Regex("(?i)DJ|Remix|串烧|夜店|酒吧").containsMatchIn(t))&&
   (kidOk||cat=="胎教/孕产"||!Regex("儿歌|宝宝|摇篮曲|胎教").containsMatchIn(t))&&
   (operaOk||!Regex("京剧|豫剧|越剧|黄梅戏|评剧|秦腔").containsMatchIn(t))&&
   (talkOk||!Regex("相声|小品|评书|有声书|故事会|电台节目|脱口秀").containsMatchIn(t))}
  val pos:((Song)->Boolean)?=when(cat){
   "欧美"->{x->Regex("[A-Za-z]{3,}").containsMatchIn(x.name+" "+x.singer)}
   "K-Pop/韩流"->{x->Regex("[\\uAC00-\\uD7A3]|[A-Za-z]{3,}").containsMatchIn(x.name+" "+x.singer)}
   "日系/日语"->{x->Regex("[\\u3040-\\u30FF]|[A-Za-z]{3,}").containsMatchIn(x.name+" "+x.singer)}
   "儿歌亲子"->{x->Regex("儿歌|宝宝|儿童|亲子|动画|童谣|摇篮|早教").containsMatchIn(x.name+x.album)}
   "白噪音/环境音"->{x->Regex("雨|海浪|溪|森林|篝火|白噪音|环境|风扇|空调|城市|自然").containsMatchIn(x.name+x.album)}
   "ASMR/音效素材"->{x->Regex("(?i)ASMR|助眠|触发|敲击|耳语|音效").containsMatchIn(x.name+x.album)}
   "胎教/孕产"->{x->Regex("胎教|宝宝|婴儿|孕|莫扎特|安抚|自然").containsMatchIn(x.name+x.album)}
   "播客/有声内容"->{x->Regex("播客|有声|相声|评书|广播剧|谈话|故事").containsMatchIn(x.name+x.album)}
   else->null}
  if(pos!=null){val hit=base.filter(pos);if(hit.size>=8)return hit}
  return base}
 // 选歌秒出(0.3.277,照搜索流式优化):旧版need=220/260候选根本凑不满(分类5路x30=150上限),
 // 且种子每次递增几乎永远走9000ms慢档=每次为你选歌等满预算。改够量即播:首批回来够fastNeed
 // 且已等满fastMs立即起播,不等最慢一路;不足100首由Player后台补满(fillCurrentBatch)续拉。
 private fun parallel(tasks:List<()->List<Reco.Candidate>>,budgetMs:Long,need:Int,fastNeed:Int=36,fastMs:Long=1000,
  onFirst:(List<Reco.Candidate>)->Unit={}):List<Reco.Candidate>{
  if(tasks.isEmpty())return emptyList()
  val ex=java.util.concurrent.Executors.newFixedThreadPool(minOf(8,tasks.size))
  val cs=java.util.concurrent.ExecutorCompletionService<List<Reco.Candidate>>(ex)
  try{val futs=tasks.map{t->cs.submit(java.util.concurrent.Callable<List<Reco.Candidate>>{runCatching{t()}.getOrDefault(emptyList())})}
   val t0=System.currentTimeMillis();val deadline=t0+budgetMs;val raw=mutableListOf<Reco.Candidate>();var done=0;var firstFired=false
   while(done<futs.size){
    val distinct=raw.distinctBy{Reco.workKey(it.song)}.size
    if(distinct>=need)break
    if(done>=1&&distinct>=fastNeed&&System.currentTimeMillis()-t0>=fastMs)break
    val left=deadline-System.currentTimeMillis();if(left<=0)break
    val f=runCatching{cs.poll(minOf(left,200L),java.util.concurrent.TimeUnit.MILLISECONDS)}.getOrNull()?:continue
    done++;raw+=runCatching{f.get()}.getOrDefault(emptyList())
    if(!firstFired&&raw.isNotEmpty()){firstFired=true
     runCatching{onFirst(raw.toList())}}} // 首路回来即暂定首歌预解析,与剩余选歌重叠
   futs.forEach{it.cancel(true)};return raw}
  finally{ex.shutdownNow()}}
 // 选歌预热(0.3.295金池):启动后台造主页4分类gold_pool+first_track_index,点击只读索引秒出;不全量预热
 private val prewarmed=java.util.concurrent.atomic.AtomicBoolean(false)
 fun prewarm(){
  val ctx=RadioStations.appCtxRef?:return
  if(!prewarmed.compareAndSet(false,true))return
  GoldPool.load(ctx)
  Thread{while(true){runCatching{Brain.warmDecideCache(ctx)};runCatching{Thread.sleep(25000)}}}.apply{isDaemon=true;name="brain-warm"}.start() // decide输入预填充+周期刷新,点击毫秒级
  chartIds.take(5).forEach{id->Thread{runCatching{MusicApi.chart(id,3000)}}
   .apply{isDaemon=true;name="chart-prewarm"}.start()}
  // 0.3.314本地秒播:成品歌单索引常驻(分类x模式+模式,后台重建)+队首/备选
  // 提前解析锁定实际队首;点击O(1)取成品队列,零搜索零IO。金池只在20秒后
  // 后台补主页4类供续批,其余分类点击后延时造池,不挡首曲出声。
  GoldPool.seedLoad(ctx)
  VariantStore.loadAsync(ctx) // V3.0初始变体快照后台加载,点击只选不造
  Player.preResolveSeedIndex(ctx)
  val home4=listOf("甜美女声","DJ/电音","浪漫情歌","深夜电台")
  Thread{Thread.sleep(20000)
   home4.forEach{cat->GoldPool.buildAsync(ctx,cat,::strictCatFilter)}}
   .apply{isDaemon=true;name="gold-home4"}.start()}
 // 先出量级(第2次实验室定版):分类先出20/模式先出30,候选够1.3倍即定版,
 // 首路回来暂定首3首预解析重叠,定版暂定置首,后台补满100配额按定版。
 const val FIRST_CAT=20;const val FIRST_MODE=30
 // 0.3.294慢分类(图书馆/快乐时光7-8秒)根因:选歌不慢(4子目录产量足,首路30首即够26门槛),
 // 慢在首歌:场景词搜出的多是酷我/酷狗场景合集曲(安静纯音/书舒有声等伪歌手),首选平台
 // 解析慢/失败->跨平台同名同歌手搜不到->回首选兜底重竞速,串行烧满。修法只换首歌:
 // 队列内容/配额不变,首歌从暂定+前8首里挑预期解析成本最低的(平台真实延迟账+
 // 场景合集曲惩罚),其余顺序不动;快分类首歌本就便宜,基本不换。
 private val sceneRe=Regex("纯音乐|氛围|有声|工作室|歌单|BGM|背景音乐|专注|阅读|自习|暖场|合集|大全|铃声|伴奏")
 fun resolveCost(ctx:android.content.Context,song:Song):Double{
  var cost=ResolveLedger.platformScore(ctx,song.source)
  if(sceneRe.containsMatchIn(song.name+" "+song.singer))cost+=2500.0
  if(song.duration>0&&song.duration !in 90..600)cost+=1200.0
  if(song.duration<=0)cost+=600.0
  if(song.name.length>18)cost+=800.0
  if(song.cover.isEmpty())cost+=300.0
  return cost}
 private fun frontProvisional(result:Reco.Result,prov:List<Song>,cat:String,
  ctx:android.content.Context?=null):Reco.Result{
  if(result.songs.isEmpty())return result
  if(prov.isEmpty()&&ctx==null)return result
  // 首歌只能从decide结果内选,不把被护栏剔除的歌塞回队首(不喜欢/新鲜完播护栏不绕过)
  val head=if(ctx!=null)
   result.songs.take(8).minByOrNull{resolveCost(ctx,it)}?:result.songs.first()
  else prov.firstOrNull{p->result.songs.any{it.key==p.key}}?:result.songs.first()
  val rest=result.songs.filter{it.key!=head.key}
  val songs=(listOf(head)+rest).take(maxOf(result.songs.size,1))
  return Reco.Result(songs,
   result.reasons+(head.key to (result.reasons[head.key]?:"风格接近")),
   result.categories+(head.key to (result.categories[head.key]?:cat)),
   result.slots+(head.key to (result.slots[head.key]?:"fit")))}
 // ===== 0.3.314 成品歌单索引常驻(本地秒播完整方案,全新) =====
 // 后台预先把每个 分类x模式 / 纯模式 的成品队列组好常驻内存(候选=包内种子
 // 索引+本地金池+熟歌,过Brain.decide护栏/配额,不绕过不喜欢/减少歌手/风格);
 // 队首在组队时锁定(已缓存优先,否则前8首解析成本最低),备选=队列第2/3首
 // (优先不同音源/低成本),预解析目标与实际队首严格同一批歌。点击只做
 // ConcurrentHashMap O(1)定位+内存过滤,零搜索/零文件IO/零DB/零decide,毫秒出单;
 // 后台每5分钟重建成品+补预解析,续批走原refill后台补队列,不挡首曲。
 private val finished=java.util.concurrent.ConcurrentHashMap<String,Reco.Result>()
 private val finishedBuildLock=Object()
 private val clickCounters=java.util.concurrent.ConcurrentHashMap<String,java.util.concurrent.atomic.AtomicLong>()
 @Volatile var finishedBuiltAt=0L;private set
 /** 点击批次号走内存计数,不再点歌时写DB取种子(零IO);续批仍用持久种子。 */
 fun clickBatch(key:String):Long=
  clickCounters.getOrPut(key){java.util.concurrent.atomic.AtomicLong(0)}.incrementAndGet()
 private fun finishedKey(cat:String,mode:String)="$cat|$mode"
 private fun lockHead(ctx:android.content.Context,result:Reco.Result):Reco.Result{
  if(result.songs.isEmpty())return result
  val quality=Store.getStr(ctx,"quality","320k")
  val head=result.songs.firstOrNull{UrlCache.get(it,quality)!=null&&!Player.headRecentlyFailed(it.key)}
   ?:result.songs.take(8).filter{!Player.headRecentlyFailed(it.key)}
     .minByOrNull{resolveCost(ctx,it)}
   ?:result.songs.first()
  val backups=result.songs.take(10).filter{it.key!=head.key}
   .sortedWith(compareBy({s:Song->if(s.source==head.source)1 else 0},
    {s:Song->resolveCost(ctx,s)})).take(2)
  val rest=result.songs.filter{s->s.key!=head.key&&backups.none{it.key==s.key}}
  return Reco.Result(listOf(head)+backups+rest,result.reasons,result.categories,result.slots)}
 private fun buildFinishedOne(ctx:android.content.Context,cat:String,mode:String):Reco.Result?{
  val key=finishedKey(cat,mode)
  synchronized(finishedBuildLock){
   val cands=if(cat.isNotEmpty()){
    val seed=GoldPool.seedSongs(ctx,cat)
    (seed.mapIndexed{r,song->Reco.Candidate(song,"search",cat,r)}+
     VariantStore.poolSongs(ctx,cat).mapIndexed{r,song->
      Reco.Candidate(song,"search",cat,r)}+
     GoldPool.candidates(ctx,cat)).distinctBy{it.song.key}
   }else{
    val seed=GoldPool.seedModeSongs(ctx)
     .shuffled(kotlin.random.Random(mode.hashCode().toLong()*1000003L))
    val familiar=if(mode=="新鲜")emptyList() else Brain.familiarSeed(ctx,40)
     .mapIndexed{r,song->Reco.Candidate(song,"familiar","",r)}
    (seed.mapIndexed{r,(c,song)->Reco.Candidate(song,"search",c,r)}+
     VariantStore.poolSongs(ctx,"").mapIndexed{r,song->
      Reco.Candidate(song,"search","",r)}+
     familiar+GoldPool.allCandidates(ctx)).distinctBy{it.song.key}}
   if(cands.isEmpty())return null
   val result=Brain.decide(ctx,cands,mode,cat,
    seed=(cat+mode).hashCode().toLong()*1000003L,
    target=if(cat.isNotEmpty())FIRST_CAT else FIRST_MODE)
   if(result.songs.isEmpty())return null
   val locked=lockHead(ctx,result);finished[key]=locked
   VariantStore.cover(cat,mode,locked.songs) // V3.0金池候选覆盖初始快照变体
   return locked}}
 /** 后台重建全部成品队列:已选分类/主页4类x三模式与纯模式优先,其余分类随后。 */
 fun rebuildFinished(ctx:android.content.Context){
  val t0=System.currentTimeMillis();var built=0
  val modes=listOf("默认","熟悉","新鲜")
  val home4=listOf("甜美女声","DJ/电音","浪漫情歌","深夜电台")
  val sel=Store.getStr(ctx,"home_cat","")
  val cats=MusicCats.map{it.name}
  val pri=(listOf(sel)+home4).distinct().filter{it in cats}
  pri.forEach{cat->modes.forEach{m->if(buildFinishedOne(ctx,cat,m)!=null)built++}}
  modes.forEach{m->if(buildFinishedOne(ctx,"",m)!=null)built++}
  cats.filter{it !in pri}.forEach{cat->modes.forEach{m->
   if(buildFinishedOne(ctx,cat,m)!=null)built++}}
  finishedBuiltAt=System.currentTimeMillis()
  Stage.log(ctx,"finished index built n=$built/${finished.size} ms=${finishedBuiltAt-t0}")}
 /** 预解析目标=成品队列队首+备选(顺序:优先分类三模式/纯模式在前,其余分类
  * 默认队首+备选、再其它模式队首),与点击实际队首严格对齐。 */
 fun finishedHeads(ctx:android.content.Context):List<Song>{
  val modes=listOf("默认","熟悉","新鲜")
  val home4=listOf("甜美女声","DJ/电音","浪漫情歌","深夜电台")
  val sel=Store.getStr(ctx,"home_cat","")
  val cats=MusicCats.map{it.name}
  val pri=(listOf(sel)+home4).distinct().filter{it in cats}
  val rest=cats.filter{it !in pri}
  val out=mutableListOf<Song>()
  pri.forEach{cat->modes.forEach{m->finished[finishedKey(cat,m)]?.songs?.take(3)?.let{out+=it}}}
  modes.forEach{m->finished[finishedKey("",m)]?.songs?.take(3)?.let{out+=it}}
  rest.forEach{cat->finished[finishedKey(cat,"默认")]?.songs?.take(3)?.let{out+=it}}
  rest.forEach{cat->listOf("熟悉","新鲜").forEach{m->
   finished[finishedKey(cat,m)]?.songs?.firstOrNull()?.let{out+=it}}}
  out+=VariantStore.headsOrdered(ctx) // V3.0变体队首162键轮转全覆盖预解析pin
  return out.distinctBy{it.key}}
 /** 点击取成品队列:O(1)定位,零搜索零IO。队首优先在前6首里轮换已预解析
  * 就绪者(地址缓存命中);无就绪者用锁定的成品队首(预解析目标同一首),
  * 刚失败的跳过。整队随队首轮换,备选即队首后两首。成品未建好时只建本键
  * (本地候选decide,仍零搜索),建不出返回null落回金池/fallback路径。 */
 fun fetchFinished(ctx:android.content.Context,cat:String,mode:String):Reco.Result?{
  val base=finished[finishedKey(cat,mode)]?:buildFinishedOne(ctx,cat,mode)?:return null
  // 成品兜底与变体选套同一护栏(0.3.316回炉):上一批零重合+不喜欢/早跳/完播
  // 护栏+冷却+时长门,成品建好后新产生的护栏也逐首过滤,不放行被护栏的歌。
  val last=VariantStore.lastBatch(ctx)
  val guarded=Brain.guardedWorkKeys(ctx,mode)
  val songs=base.songs.filter{!GoldPool.isCooled(it)&&!QueueGate.tooShort(it,cat)&&
   Reco.workKey(it) !in last&&Reco.workKey(it) !in guarded}
   .distinctBy{Reco.workKey(it)}
  if(songs.size<5)return null // 与上一批零重合,过滤后不够量不硬凑重复歌
  if(songs.isEmpty())return null
  val quality=Store.getStr(ctx,"quality","320k")
  val seg=songs.take(6)
  val ready=seg.filter{UrlCache.get(it,quality)!=null&&!Player.headRecentlyFailed(it.key)}
  val n=clickBatch("fin_${cat}_$mode")
  val head=if(ready.isNotEmpty())ready[(n%ready.size).toInt()]
   else seg.firstOrNull{!Player.headRecentlyFailed(it.key)}?:songs.first()
  val idx=songs.indexOfFirst{it.key==head.key}.coerceAtLeast(0)
  val queue=songs.drop(idx)+songs.take(idx)
  return Reco.Result(queue,base.reasons,base.categories,base.slots)}
 fun fetchCategory(ctx:android.content.Context,cat:String,batch:Long,mode:String,
  onProvisional:(List<Song>)->Unit={},seedFirst:Boolean=false):Reco.Result{
  // 点击短路(0.3.314成品索引):O(1)取常驻成品队列,零搜索零IO毫秒出单;
  // 队首+备选提前解析锁定同一批歌。续批(seedFirst=false)走原池/decide。
  if(seedFirst){
   val t0=System.currentTimeMillis()
   // V3.0主路径:内存变体族选一套(每次不同,session/recent过滤),零搜索零IO
   val variant=VariantStore.select(ctx,cat,mode)
   if(variant!=null&&variant.songs.isNotEmpty()){
    onProvisional(variant.songs.take(3))
    Thread{Thread.sleep(10000);GoldPool.buildAsync(ctx,cat,::strictCatFilter)}
     .apply{isDaemon=true;name="gold-cat-later"}.start()
    Stage.log(ctx,"variant hit cat=$cat mode=$mode head=${variant.songs.first().name} ms=${System.currentTimeMillis()-t0}")
    return variant}
   val decided=fetchFinished(ctx,cat,mode)
   if(decided!=null&&decided.songs.isNotEmpty()){
    onProvisional(decided.songs.take(3))
    Thread{Thread.sleep(10000);GoldPool.buildAsync(ctx,cat,::strictCatFilter)}
     .apply{isDaemon=true;name="gold-cat-later"}.start()
    Stage.log(ctx,"finished hit cat=$cat mode=$mode batch=$batch head=${decided.songs.first().name} ms=${System.currentTimeMillis()-t0}")
    return decided}}
  // 0.3.295金池秒播:点击只读本地first_track_index+gold_pool,不实时搜平台;
  // 索引命中本地组队(<500ms),过期后台刷新;未命中后台造池并等800ms硬超时,
  // 超时走fallback链(相似分类金池->全局热歌/熟歌),不把搜索慢线拖进点击。
  val t0=System.currentTimeMillis()
  fun fromPool():Reco.Result?{
   val idx=GoldPool.first(ctx,cat,mode)
   val poolC=GoldPool.candidates(ctx,cat)
   // 0.3.307:首条索引命中即起播组队(索引4首并入候选),不因池<8等800ms
   val cands=if(poolC.size>=8)poolC else
    (idx.mapIndexed{r,song->Reco.Candidate(song,"search",cat,r)}+poolC)
     .distinctBy{it.song.key}
   if(cands.isEmpty())return null
   val last=VariantStore.lastBatch(ctx)
   val prov=(idx+cands.take(8).map{it.song})
    .filter{Reco.workKey(it) !in last}.distinctBy{it.key}
    .sortedBy{resolveCost(ctx,it)}.take(3) // 暂定预解析也不碰上一批歌
   if(prov.isNotEmpty())onProvisional(prov)
   val result=Brain.decide(ctx,cands,mode,cat,seed=batch*1000003L+cat.hashCode(),target=FIRST_CAT)
   if(result.songs.isEmpty())return null // 护栏全滤空:落到urgent/fallback,不报加载失败
   Stage.log(ctx,"first-track hit cat=$cat mode=$mode pool=${cands.size} ms=${System.currentTimeMillis()-t0}")
   return frontProvisional(result,prov,cat,ctx)}
  fromPool()?.let{
   if(GoldPool.indexAgeMs(ctx,cat,mode)>GoldPool.FRESH_MS)
    GoldPool.buildAsync(ctx,cat,::strictCatFilter)
   return it}
  GoldPool.buildAsync(ctx,cat,::strictCatFilter,force=true,firstSubOnly=true) // 点击插队先出索引
  GoldPool.buildAsync(ctx,cat,::strictCatFilter) // 整池随后排队补齐
  while(System.currentTimeMillis()-t0<800){
   Thread.sleep(50)
   fromPool()?.let{return it}}
  // 800ms硬超时fallback:相似分类金池热歌优先,其次全局热歌榜/本地熟歌;后台造池继续,续批回金池
  val fb=GoldPool.fallbackSongs(ctx,cat,30)
  val global=if(fb.size>=8)fb else (fb+runCatching{MusicApi.chart("3778678",800)}
   .getOrDefault(emptyList()).take(30)+Brain.familiarSeed(ctx,20))
   .distinctBy{Reco.workKey(it)}
  if(global.isNotEmpty()){
   val last=VariantStore.lastBatch(ctx)
   val prov=global.filter{Reco.workKey(it) !in last}
    .sortedBy{resolveCost(ctx,it)}.take(3);onProvisional(prov)
   val cands=global.mapIndexed{r,song->Reco.Candidate(song,"chart",cat,r)}
   val result=Brain.decide(ctx,cands,mode,cat,seed=batch*1000003L+cat.hashCode(),target=FIRST_CAT)
   Stage.log(ctx,"first-track fallback cat=$cat mode=$mode n=${global.size} ms=${System.currentTimeMillis()-t0}")
   // decide已硬排除上一批:全被滤空不返回空批凑数,落下面冷启动实时搜真新歌
   if(result.songs.isNotEmpty())return frontProvisional(result,prov,cat,ctx)}
  // 全无兜底(首次冷启动且无网/无池):最后一路金词实时搜,不用旧关键词
  val mc=MusicCats.firstOrNull{it.name==cat}?:return Reco.Result(emptyList(),emptyMap(),emptyMap(),emptyMap())
  val ordered=mc.subs.sortedBy{when(it.pri){"P0"->0;"P1"->1;else->2}}
  val picked=List(minOf(5,ordered.size)){ordered[((batch*4).toInt()+it)%ordered.size]}
  val tasks=picked.mapIndexed{idx,sub->{
   val key=GoldPool.words(cat,sub.name)[(batch%5).toInt()]
   strictCatFilter(cat,MusicApi.search(key,1,timeoutMs=3500,minResults=12).take(30))
    .mapIndexed{r,song->Reco.Candidate(song,if(idx>=3)"explore" else "search",cat,r)}}}
  var prov=emptyList<Song>()
  val raw=parallel(tasks,3500,26,fastNeed=26,fastMs=0,onFirst={partial->
   prov=runCatching{Brain.decide(ctx,partial,mode,cat,
    seed=batch*1000003L+cat.hashCode(),target=8).songs
    .sortedBy{resolveCost(ctx,it)}.take(3)}.getOrDefault(emptyList())
   if(prov.isNotEmpty())onProvisional(prov)})
  val result=Brain.decide(ctx,raw,mode,cat,seed=batch*1000003L+cat.hashCode(),target=FIRST_CAT)
  Stage.log(ctx,"first-track cold-live cat=$cat ms=${System.currentTimeMillis()-t0}")
  return frontProvisional(result,prov,cat,ctx)}
 fun fetchMode(ctx:android.content.Context,mode:String,batch:Long,
  onProvisional:(List<Song>)->Unit={},seedFirst:Boolean=false):Reco.Result{
  // 模式点击短路(0.3.314成品索引):O(1)取常驻成品队列,零搜索零IO毫秒出单;
  // 熟歌候选在后台组队时已注入(新鲜不注入),点击不再读DB/decide;续批走原路径。
  if(seedFirst){
   val t0=System.currentTimeMillis()
   val variant=VariantStore.select(ctx,"",mode)
   if(variant!=null&&variant.songs.isNotEmpty()){
    onProvisional(variant.songs.take(3))
    Stage.log(ctx,"variant mode hit mode=$mode head=${variant.songs.first().name} ms=${System.currentTimeMillis()-t0}")
    return variant}
   val decided=fetchFinished(ctx,"",mode)
   if(decided!=null&&decided.songs.isNotEmpty()){
    onProvisional(decided.songs.take(3))
    Stage.log(ctx,"finished mode hit mode=$mode batch=$batch head=${decided.songs.first().name} ms=${System.currentTimeMillis()-t0}")
    return decided}}
  // 金池/首条索引够量时三模式点击本地组队毫秒出,不等网络;不足才走原多路(搜索词全换金词)
  val poolCands=(GoldPool.allCandidates(ctx)+GoldPool.indexCandidates(ctx))
   .distinctBy{it.song.key}
  if(poolCands.distinctBy{Reco.workKey(it.song)}.size>=24){ // 0.3.307门槛48->24,熟歌种子补量,模式点击不等造满池
   val last=VariantStore.lastBatch(ctx)
   val prov0=poolCands.take(8).map{it.song}
    .filter{Reco.workKey(it) !in last}.sortedBy{resolveCost(ctx,it)}.take(3)
   if(prov0.isNotEmpty())onProvisional(prov0)
   val cands=if(mode=="熟悉"||mode=="默认")poolCands+Brain.familiarSeed(ctx,80)
    .mapIndexed{r,song->Reco.Candidate(song,"familiar","",r)} else poolCands
   val result=Brain.decide(ctx,cands,mode,"",seed=batch*1000003L+mode.hashCode(),target=FIRST_MODE)
   Stage.log(ctx,"first-track mode-pool mode=$mode pool=${poolCands.size}")
   // decide硬排除上一批后滤空:不返回空批,落下面网络多路拉真新歌
   if(result.songs.isNotEmpty())return frontProvisional(result,prov0,"",ctx)}
  var prov=emptyList<Song>()
  // 熟悉/默认:本地熟歌种子零网络先暂定预解析,网络候选回来再定版置首
  if(mode=="熟悉"||mode=="默认"){
   prov=runCatching{Brain.decide(ctx,
    Brain.familiarSeed(ctx,80).mapIndexed{r,song->Reco.Candidate(song,"familiar","",r)},
    mode,"",seed=batch*1000003L+mode.hashCode(),target=3).songs}.getOrDefault(emptyList())
   if(prov.isNotEmpty())onProvisional(prov)}
  val tasks=mutableListOf<()->List<Reco.Candidate>>()
  // 榜单轮换
  List(4){chartIds[((batch*4+it)%chartIds.size).toInt()]}.forEach{id->tasks+={
   MusicApi.chart(id,3000).mapIndexed{r,song->Reco.Candidate(song,"chart","",r)}}}
  // 新歌
  tasks+={MusicApi.chart("3779629",3000).mapIndexed{r,song->Reco.Candidate(song,"new","",r)}}
  tasks+={MusicApi.search("新歌",(batch%5+1).toInt(),timeoutMs=5000,minResults=24)
   .mapIndexed{r,song->Reco.Candidate(song,"new","",r)}}
  // 搜索长尾：53分类子目录轮换
  val cats=MusicCats
  List(4){cats[((batch*4+it*13)%cats.size).toInt()]}.forEach{mc->
   val sub=mc.subs[(batch%mc.subs.size).toInt()]
   tasks+={strictCatFilter(mc.name,MusicApi.search(GoldPool.words(mc.name,sub.name)[(batch%5).toInt()],1,timeoutMs=3500,minResults=12).take(30))
    .mapIndexed{r,song->Reco.Candidate(song,"search",mc.name,r)}}}
  // 常听歌手其他歌
  val topSingers=Brain.memorySummary(ctx).topSingers.take(3).map{it.first}
  topSingers.forEach{name->tasks+={MusicApi.search(name,(batch%3+1).toInt(),timeoutMs=5000,minResults=18)
   .mapIndexed{r,song->Reco.Candidate(song,"singer","",r)}}}
  // 分类探索：低亲和分类抽1个
  val exploreCat=cats[((batch*7+11)%cats.size).toInt()]
  tasks+={strictCatFilter(exploreCat.name,MusicApi.search(GoldPool.words(exploreCat.name,exploreCat.subs.first().name)[0],1,timeoutMs=3500,minResults=12).take(30))
   .mapIndexed{r,song->Reco.Candidate(song,"explore",exploreCat.name,r)}}
  val raw=parallel(tasks,4000,39,fastNeed=39,fastMs=0,onFirst={partial->
   if(prov.isEmpty()){
    prov=runCatching{Brain.decide(ctx,partial,mode,"",
     seed=batch*1000003L+mode.hashCode(),target=3).songs}.getOrDefault(emptyList())
    if(prov.isNotEmpty())onProvisional(prov)}}).toMutableList()
  raw+=poolCands
  if(mode=="熟悉"||mode=="默认")raw+=Brain.familiarSeed(ctx,80)
   .mapIndexed{r,song->Reco.Candidate(song,"familiar","",r)}
  val result=Brain.decide(ctx,raw,mode,"",seed=batch*1000003L+mode.hashCode(),target=FIRST_MODE)
  return frontProvisional(result,prov,"")}
}

@Composable fun App(){
 val ctx=LocalContext.current
 var tab by remember{mutableStateOf(Tab.HOME)}
 var overlay by remember{mutableStateOf(Overlay.NONE)}
 var mineReturn by remember{mutableStateOf(false)}
 var playReturn by remember{mutableStateOf("home")} // 播放页从哪进回哪:搜索进回搜索历史置顶页,收藏/下载/榜单/歌单同理
 var toast by remember{mutableStateOf("")}
 // 五页预加载(0.3.254):首帧后IO备齐收藏/下载/歌单数据+三页大卡图,点导航进页只读缓存不再现查现解码
 LaunchedEffect(Unit){delay(600);withContext(Dispatchers.IO){
  runCatching{Store.preload(ctx)}
  launch{delay(800);runCatching{RadioEngine.prewarm()}} // 首帧后尽快预热索引,不抢首帧
  listOf(R.drawable.fav_top,R.drawable.down_top,R.drawable.fx_panel).forEach{
   runCatching{ResImageCache.get(ctx,it)}}}}
 BackHandler(enabled=overlay!=Overlay.NONE||tab==Tab.MINE||tab==Tab.FAV||tab==Tab.DOWNLOAD){if(overlay!=Overlay.NONE)overlay=Overlay.NONE else{tab=Tab.HOME;mineReturn=false}} // 我的/收藏/下载系统返回秒显示主页不退出App;二级页返回上一页(音源/歌单回我的,搜索/榜单回主页)
 fun showToast(s:String){toast=s;Toast.makeText(ctx,s,Toast.LENGTH_SHORT).show()}
 // 整页铺满到物理底边,底部导航浮在页面之上:原导航样子不变、素材背景透明,
 // 页面背景/卡片透过玻璃胶囊显示,星尘光轨特效叠在导航与背景图最上层,不再有一块黑底托着导航
 // 主页不加statusBarsPadding:home_top背景图延伸到状态栏后面(状态栏透明显示背景图,不再一整条深色);
 // 其它页保留statusBarsPadding,布局不变
 Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12082E),Bg))).imePadding()){
  StarfieldBg()
  Box(Modifier.fillMaxSize().then(if(overlay==Overlay.NONE&&(tab==Tab.HOME||tab==Tab.FAV||tab==Tab.DOWNLOAD))Modifier else Modifier.statusBarsPadding())){ // 主页/收藏/下载大卡背景延伸状态栏无缝
   when{
    overlay==Overlay.SEARCH->SearchPage(onBack={overlay=Overlay.NONE},showToast=::showToast,goPlay={playReturn="search";overlay=Overlay.NONE;tab=Tab.PLAY})
    overlay==Overlay.CHART->ChartPage(showToast=::showToast,goPlay={playReturn="chart";overlay=Overlay.NONE;tab=Tab.PLAY})
    overlay==Overlay.PLAYLISTS->PlaylistsPage(showToast=::showToast,goPlay={playReturn="playlists";overlay=Overlay.NONE;tab=Tab.PLAY})
    overlay==Overlay.SOURCES->SourcesPage(showToast=::showToast)
    tab==Tab.HOME->HomePage(openSearch={SearchState.autoKeyboard=true;SearchState.reset=true;SearchState.scroll=0;overlay=Overlay.SEARCH},openChart={overlay=Overlay.CHART},showToast=::showToast,goPlay={playReturn="home";tab=Tab.PLAY})
    tab==Tab.DOWNLOAD->LibraryPage(true,::showToast){playReturn="download";tab=Tab.PLAY}
    tab==Tab.FAV->LibraryPage(false,::showToast){playReturn="fav";tab=Tab.PLAY}
    tab==Tab.PLAY->PlayPage(::showToast){when(playReturn){
     "search"->{tab=Tab.HOME;overlay=Overlay.SEARCH}
     "chart"->{tab=Tab.HOME;overlay=Overlay.CHART}
     "playlists"->{tab=Tab.MINE;overlay=Overlay.PLAYLISTS}
     "download"->tab=Tab.DOWNLOAD
     "fav"->tab=Tab.FAV
     "mine"->tab=Tab.MINE
     else->tab=Tab.HOME}}
    tab==Tab.MINE->MinePage(openPlaylists={overlay=Overlay.PLAYLISTS},openSources={overlay=Overlay.SOURCES},openFav={mineReturn=true;tab=Tab.FAV},openDownload={mineReturn=true;tab=Tab.DOWNLOAD},showToast=::showToast)
   }
  }
  if(Player.error.isNotEmpty()&&tab!=Tab.PLAY)Text(Player.error,color=Color(0xFFFF7A7A),fontSize=14.sp,
   modifier=Modifier.align(Alignment.BottomStart).padding(start=20.dp,end=20.dp,bottom=132.dp))
  val scope=rememberCoroutineScope()
  // 搜索页键盘打开时隐藏底部导航:根布局imePadding会把导航顶到键盘上方压住输入框/搜索历史
  val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)
  val keyboardOpen=imeBottom>0
  // 播放页不显示底栏;任意页键盘打开隐藏底栏(搜索/收藏/下载同),关键盘自动恢复
  if(!(overlay==Overlay.NONE&&tab==Tab.PLAY)&&!keyboardOpen)
  Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()){StarBar(if(overlay==Overlay.SEARCH)null else tab){t->
   if(t==Tab.PLAY)playReturn=when(overlay){Overlay.SEARCH->"search";Overlay.CHART->"chart";Overlay.PLAYLISTS->"playlists";else->when(tab){Tab.DOWNLOAD->"download";Tab.FAV->"fav";Tab.MINE->"mine";else->"home"}}
   overlay=Overlay.NONE;mineReturn=false;tab=t
   // 点中央播放进播放页自动播放:有当前歌暂停中直接续播(以前自动播,旧版只切页不播)
   if(t==Tab.PLAY&&Player.current!=null&&!Player.playing&&!Player.loading)Player.toggle()
   // 主页直接点播放=随机播放（没选分类、没在播时取热歌池随机）
   if(t==Tab.PLAY&&Player.current==null){
    val (saved,savedIdx,savedType)=Player.savedQueue(ctx)
    val savedMode=Store.getStr(ctx,"saved_mode",Store.getStr(ctx,"home_mode","默认"))
    val savedCat=Store.getStr(ctx,"saved_cat",Store.getStr(ctx,"home_cat",""))
    if(saved.isNotEmpty()){
     // 中央播放续上次队列/位置；电台队列恢复续拉上下文。restore=true显式
     // 标记恢复(idx=0也整批保留不覆盖记账,不靠idx猜,三次回炉)
     Player.resumePosMs=Store.getStr(ctx,"saved_pos","0").toLongOrNull()?:0;Player.playListV2(ctx,saved,savedIdx.coerceIn(0,saved.size-1),
      if(savedType=="radio")radioRefillFn(ctx,savedMode,savedCat) else null,
      savedType,Player.savedReasons(ctx),Player.savedCats(ctx),emptyMap(),savedMode,savedCat,restore=true)
    }else{
     // 无历史才默认模式（尊重已选分类）
     val m=Store.getStr(ctx,"home_mode","默认");val cat=Store.getStr(ctx,"home_cat","")
     Player.beginPending(m+"模式");scope.launch{
      val result=withContext(Dispatchers.IO){runCatching{
       if(cat.isEmpty())RadioEngine.fetchMode(ctx,m,RadioEngine.clickBatch("mode_$m"),{Player.preResolveProvisional(ctx,it)},seedFirst=true)
       else RadioEngine.fetchCategory(ctx,cat,RadioEngine.clickBatch("cat_$cat"),m,{Player.preResolveProvisional(ctx,it)},seedFirst=true)}.getOrNull()}
      if(result!=null&&result.songs.isNotEmpty())
       Player.playListV2(ctx,result.songs,0,refill=radioRefillFn(ctx,m,cat),type="radio",
        reasons=result.reasons,catMap=result.categories,slots=result.slots,modeName=m,category=cat)
      else{Player.loading=false;Player.pendingLabel="";showToast("加载失败，检查网络")}}}} }}
}

}
@Composable fun NavGlyph(t:Tab,color:Color,filled:Boolean){
 Canvas(Modifier.size(27.dp)){
  val w=size.width;val h=size.height;val sw=w*0.085f
  val stroke=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round,join=StrokeJoin.Round)
  when(t){
   Tab.HOME->{
    val path=Path().apply{
     moveTo(w*0.50f,h*0.10f);lineTo(w*0.88f,h*0.43f);lineTo(w*0.78f,h*0.43f)
     lineTo(w*0.78f,h*0.88f);lineTo(w*0.60f,h*0.88f);lineTo(w*0.60f,h*0.62f)
     lineTo(w*0.40f,h*0.62f);lineTo(w*0.40f,h*0.88f);lineTo(w*0.22f,h*0.88f)
     lineTo(w*0.22f,h*0.43f);lineTo(w*0.12f,h*0.43f);close()}
    if(filled)drawPath(path,color) else drawPath(path,color,style=stroke)}
   Tab.DOWNLOAD->{
    drawLine(color,Offset(w*0.50f,h*0.10f),Offset(w*0.50f,h*0.62f),sw,StrokeCap.Round)
    drawLine(color,Offset(w*0.28f,h*0.42f),Offset(w*0.50f,h*0.64f),sw,StrokeCap.Round)
    drawLine(color,Offset(w*0.72f,h*0.42f),Offset(w*0.50f,h*0.64f),sw,StrokeCap.Round)
    drawLine(color,Offset(w*0.16f,h*0.82f),Offset(w*0.84f,h*0.82f),sw,StrokeCap.Round)}
   Tab.FAV->{
    val path=Path().apply{
     moveTo(w*0.50f,h*0.86f)
     cubicTo(w*0.12f,h*0.62f,w*0.08f,h*0.38f,w*0.24f,h*0.22f)
     cubicTo(w*0.36f,h*0.10f,w*0.50f,h*0.18f,w*0.50f,h*0.30f)
     cubicTo(w*0.50f,h*0.18f,w*0.64f,h*0.10f,w*0.76f,h*0.22f)
     cubicTo(w*0.92f,h*0.38f,w*0.88f,h*0.62f,w*0.50f,h*0.86f);close()}
    if(filled)drawPath(path,color) else drawPath(path,color,style=stroke)}
   Tab.MINE->{
    drawCircle(color,w*0.17f,Offset(w*0.50f,h*0.30f),style=if(filled)androidx.compose.ui.graphics.drawscope.Fill else stroke)
    val path=Path().apply{
     moveTo(w*0.14f,h*0.90f)
     cubicTo(w*0.18f,h*0.66f,w*0.34f,h*0.56f,w*0.50f,h*0.56f)
     cubicTo(w*0.66f,h*0.56f,w*0.82f,h*0.66f,w*0.86f,h*0.90f);close()}
    if(filled)drawPath(path,color) else drawPath(path,color,style=stroke)}
   Tab.PLAY->{}
  }
 }
}

// 底栏定稿第二版「弹跳星尘」：选中弹跳放大+星尘爆发+光轨环绕，中央播放弹跳更高双光轨；每键不同音高星光点击音
object NavSound{
 // 星光音真机无声根源:旧版走USAGE_ASSISTANCE_SONIFICATION提示音通道,触摸音/通知音量关时被系统静音,
 // 且只有0.22秒单音快速衰减。改走USAGE_MEDIA媒体通道(跟随听歌音量),按定稿演示音实测做0.6秒星光琶音:
 // 演示峰值0.41/单次约0.7秒,此处峰值归一0.42,五键不同音高,缓冲预合成缓存点击即响不等合成
 private val cache=java.util.concurrent.ConcurrentHashMap<Tab,ShortArray>()
 private fun synth(t:Tab):ShortArray=cache.getOrPut(t){
  val base=when(t){Tab.HOME->880.0;Tab.DOWNLOAD->1046.5;Tab.PLAY->1318.5;Tab.FAV->1568.0;Tab.MINE->1174.7}
  val sr=44100;val n=(sr*0.60).toInt();val mix=DoubleArray(n*2)
  // 基音->五度->八度->高八度星光上行,左右声道交替微偏,原滋原味弹跳星尘音
  val notes=listOf(Triple(1.0,0.00,0.50),Triple(1.5,0.06,0.34),Triple(2.0,0.12,0.26),Triple(3.0,0.18,0.14))
  for((idx,note) in notes.withIndex()){
   val f=base*note.first;val on=(note.second*sr).toInt();val amp=note.third
   val panL=if(idx%2==0)1.0 else 0.72;val panR=if(idx%2==0)0.72 else 1.0
   for(i in on until n){val tt=(i-on).toDouble()/sr;val env=exp(-tt*9.0)*(1.0-exp(-tt*220.0))
    val v=(sin(2*PI*f*tt)*0.78+sin(2*PI*f*2*tt)*0.22)*amp*env
    mix[i*2]+=v*panL;mix[i*2+1]+=v*panR}}
  var peak=0.0;for(v in mix)peak=max(peak,abs(v))
  val gain=if(peak>0)0.42/peak else 0.0
  ShortArray(mix.size){(mix[it]*gain*32767).toInt().coerceIn(-32767,32767).toShort()}}
 fun play(t:Tab){Thread{runCatching{ // 合成+播放移后台,点击不堵主线程
  val buf=synth(t);val frames=buf.size/2
  val at=android.media.AudioTrack.Builder()
   .setAudioAttributes(android.media.AudioAttributes.Builder()
    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
   .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(44100)
    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build())
   .setBufferSizeInBytes(buf.size*2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build()
  if(at.state!=android.media.AudioTrack.STATE_INITIALIZED){at.release();error("nav sound init")}
  val done=java.util.concurrent.atomic.AtomicBoolean(false)
  fun finish(){if(done.compareAndSet(false,true))runCatching{at.stop();at.release()}}
  at.setNotificationMarkerPosition(frames)
  at.setPlaybackPositionUpdateListener(object:android.media.AudioTrack.OnPlaybackPositionUpdateListener{
   override fun onMarkerReached(track:android.media.AudioTrack?){finish()}
   override fun onPeriodicNotification(track:android.media.AudioTrack?){}})
  at.write(buf,0,buf.size);at.setVolume(1f);at.play()
  // 标记回调兜底释放,不堵点击线程/下一键声音
  android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({finish()},900)
 }}.apply{isDaemon=true;name="nav-sound"}.start()}
}

@Composable fun StardustBurst(sel:Boolean,seed:Int){
 val prog=remember{Animatable(1f)}
 LaunchedEffect(sel){if(sel){prog.snapTo(0f);prog.animateTo(1f,tween(680,easing=FastOutSlowInEasing))}}
 if(prog.value<1f)Canvas(Modifier.size(74.dp)){
  val c=center;val p=prog.value
  for(i in 0 until 16){
   val ang=(seed*37+i*137.5)*PI/180.0
   val dist=(14+((i*29+seed*13)%22))*p*1.7f
   val x=c.x+(cos(ang)*dist*2.2f).toFloat();val y=c.y+(sin(ang)*dist*1.5f).toFloat()-p*10f
   val a=(1f-p).coerceIn(0f,1f)
   val col=if(i%3==0)Color(0xFFFF9EC7) else if(i%3==1)Color(0xFF7AD6FF) else Color(0xFFFFE29E)
   drawCircle(col.copy(alpha=a),radius=(2.6f-(i%3)*0.6f)*(1f-p*0.5f),center=Offset(x,y))
   if(i%4==0){val r=5f*(1f-p*0.4f)
    drawLine(col.copy(alpha=a),Offset(x-r,y),Offset(x+r,y),1.6f,StrokeCap.Round)
    drawLine(col.copy(alpha=a),Offset(x,y-r),Offset(x,y+r),1.6f,StrokeCap.Round)}}}
}

@Composable fun OrbitRing(sel:Boolean,double:Boolean=false){
 if(!sel)return
 val tr=rememberInfiniteTransition(label="orbit")
 val rot by tr.animateFloat(0f,360f,infiniteRepeatable(tween(2600,easing=LinearEasing)),label="rot")
 Canvas(Modifier.size(if(double)76.dp else 62.dp)){
  val w=size.width;val h=size.height*0.52f;val tl=Offset(2f,(size.height-h)/2)
  drawArc(Color(0xFFFF7AC6).copy(.85f),rot,110f,false,tl,androidx.compose.ui.geometry.Size(w-4,h),
   style=androidx.compose.ui.graphics.drawscope.Stroke(2.2f,cap=StrokeCap.Round))
  drawArc(Color(0xFF4A9BFF).copy(.8f),rot+180f,110f,false,tl,androidx.compose.ui.geometry.Size(w-4,h),
   style=androidx.compose.ui.graphics.drawscope.Stroke(2.2f,cap=StrokeCap.Round))
  if(double){
   val h2=size.height*0.72f;val tl2=Offset(6f,(size.height-h2)/2)
   drawArc(Color(0xFFFFE29E).copy(.7f),-rot,90f,false,tl2,androidx.compose.ui.geometry.Size(w-12,h2),
    style=androidx.compose.ui.graphics.drawscope.Stroke(1.8f,cap=StrokeCap.Round))
   drawArc(Color(0xFFB9A8FF).copy(.7f),-rot+180f,90f,false,tl2,androidx.compose.ui.geometry.Size(w-12,h2),
    style=androidx.compose.ui.graphics.drawscope.Stroke(1.8f,cap=StrokeCap.Round))}}
}


// 底栏帧预解码缓存(0.3.243性能优化,视觉/节奏照旧):16帧后台一次解码并缩到屏宽缓存,循环只换图不重复解码1600宽原图
object NavFrameCache{
 private val map=LinkedHashMap<Int,ImageBitmap>(20,0.75f,true) // 只驻当前态,上限18帧
 @Synchronized fun get(ctx:android.content.Context,res:Int,targetW:Int):ImageBitmap{
  map[res]?.let{return it}
  // 磁盘缓存:首次解码缩放后存App缓存目录,以后打开直接读缓存不重复解码原图;文件名带versionCode,版本变化自动失效
  val ver=runCatching{ctx.packageManager.getPackageInfo(ctx.packageName,0).longVersionCode}.getOrDefault(0L)
  val dir=java.io.File(ctx.cacheDir,"navframes").apply{mkdirs()}
  val file=java.io.File(dir,"v${ver}_${res}_$targetW.png")
  val cached=if(file.exists()&&file.length()>0)runCatching{BitmapFactory.decodeFile(file.absolutePath)}.getOrNull() else null
  val bmp=cached?:run{
   val full=BitmapFactory.decodeResource(ctx.resources,res)
   val scaled=if(full.width>targetW&&targetW>0)
    Bitmap.createScaledBitmap(full,targetW,full.height*targetW/full.width,true).also{if(it!==full)full.recycle()}
   else full
   runCatching{file.outputStream().use{scaled.compress(Bitmap.CompressFormat.PNG,100,it)}}
   scaled}
  val ib=bmp.asImageBitmap();map[res]=ib;while(map.size>18)map.remove(map.keys.first())
  return ib}} // 只驻当前态16帧+余2,禁止80帧全驻内存

// 大卡图后台解码缓存(0.3.254):painterResource在进页首帧主线程解码大图=点收藏/下载/我的卡一下主因之一;
// 主页图启动时已解码缓存所以回主页不卡。改IO预解码进内存,进页直接贴图。
object ResImageCache{
 private val map=java.util.concurrent.ConcurrentHashMap<Int,ImageBitmap>()
 fun peek(res:Int):ImageBitmap?=map[res]
 @Synchronized fun get(ctx:android.content.Context,res:Int):ImageBitmap?{
  map[res]?.let{return it}
  val bmp=runCatching{BitmapFactory.decodeResource(ctx.resources,res)}.getOrNull()?:return null
  val ib=bmp.asImageBitmap();map[res]=ib;return ib}}
@Composable fun AsyncResImage(res:Int,modifier:Modifier,contentScale:ContentScale=ContentScale.Crop){
 val ctx=LocalContext.current
 var bmp by remember(res){mutableStateOf(ResImageCache.peek(res))}
 LaunchedEffect(res){if(bmp==null)bmp=withContext(Dispatchers.IO){ResImageCache.get(ctx,res)}}
 // 图标/背景绝不紫占位:缓存未就绪直接painterResource原图(309搜索/我的图标丢失根因)
 if(bmp!=null)Image(bmp!!,null,modifier,contentScale=contentScale)
 else Image(painterResource(res),null,modifier,contentScale=contentScale)}

@Composable fun StarBar(cur:Tab?,on:(Tab)->Unit){
 // 底部导航与定稿视频一模一样:不手绘,直接嵌入视频原帧(720x330裁切后2倍高清1440x660,边缘羽化融入底色)。
 // 源素材原帧重做(0.3.149):每态16帧密帧顺序播放(75ms/帧=原视频节奏,不再8帧往返跳帧,动画精致顺滑);
 // 柔和抠透:暗紫雾背景透明、胶囊玻璃半透不挡画面,星尘/光轨/图标原色保留不增亮不过曝(旧版增亮致高光死白/星尘块状);
 // 1600x733高清(宽于真机屏),Alpha平滑量化控体积,80帧共约12.7MB。
 // 比例按原帧330/720,胶囊区占位、弹起图标向上叠内容区(不裁切、不拉伸);五透明点击区超链接五页。
 // 除播放外点击秒跳转秒显示指定页面不等动画,播放11帧播满后跳转;目标态原帧动画+星光音照旧播放;播放页不显示底栏(调用方控制)
 // 2026-12-27定稿时长:主页16帧原速75ms=1.2秒满帧;下载/收藏/我的16帧压缩1秒(62.5ms/帧);播放11帧原速75ms=0.825秒
 var pending by remember{mutableStateOf<Tab?>(null)}
 var burst by remember{mutableIntStateOf(0)}
 var frame by remember{mutableIntStateOf(0)}
 val scope=rememberCoroutineScope()
 val shown=pending?:cur?:Tab.HOME
 val frames=when(shown){
  Tab.HOME->listOf(R.drawable.nav_home_0,R.drawable.nav_home_1,R.drawable.nav_home_2,R.drawable.nav_home_3,R.drawable.nav_home_4,R.drawable.nav_home_5,R.drawable.nav_home_6,R.drawable.nav_home_7,
   R.drawable.nav_home_8,R.drawable.nav_home_9,R.drawable.nav_home_10,R.drawable.nav_home_11,R.drawable.nav_home_12,R.drawable.nav_home_13,R.drawable.nav_home_14,R.drawable.nav_home_15)
  Tab.DOWNLOAD->listOf(R.drawable.nav_download_0,R.drawable.nav_download_1,R.drawable.nav_download_2,R.drawable.nav_download_3,R.drawable.nav_download_4,R.drawable.nav_download_5,R.drawable.nav_download_6,R.drawable.nav_download_7,
   R.drawable.nav_download_8,R.drawable.nav_download_9,R.drawable.nav_download_10,R.drawable.nav_download_11,R.drawable.nav_download_12,R.drawable.nav_download_13,R.drawable.nav_download_14,R.drawable.nav_download_15)
  Tab.PLAY->listOf(R.drawable.nav_play_0,R.drawable.nav_play_1,R.drawable.nav_play_2,R.drawable.nav_play_3,R.drawable.nav_play_4,R.drawable.nav_play_5,R.drawable.nav_play_6,R.drawable.nav_play_7,
   R.drawable.nav_play_8,R.drawable.nav_play_9,R.drawable.nav_play_10,R.drawable.nav_play_11,R.drawable.nav_play_12,R.drawable.nav_play_13,R.drawable.nav_play_14,R.drawable.nav_play_15)
  Tab.FAV->listOf(R.drawable.nav_fav_0,R.drawable.nav_fav_1,R.drawable.nav_fav_2,R.drawable.nav_fav_3,R.drawable.nav_fav_4,R.drawable.nav_fav_5,R.drawable.nav_fav_6,R.drawable.nav_fav_7,
   R.drawable.nav_fav_8,R.drawable.nav_fav_9,R.drawable.nav_fav_10,R.drawable.nav_fav_11,R.drawable.nav_fav_12,R.drawable.nav_fav_13,R.drawable.nav_fav_14,R.drawable.nav_fav_15)
  Tab.MINE->listOf(R.drawable.nav_mine_0,R.drawable.nav_mine_1,R.drawable.nav_mine_2,R.drawable.nav_mine_3,R.drawable.nav_mine_4,R.drawable.nav_mine_5,R.drawable.nav_mine_6,R.drawable.nav_mine_7,
   R.drawable.nav_mine_8,R.drawable.nav_mine_9,R.drawable.nav_mine_10,R.drawable.nav_mine_11,R.drawable.nav_mine_12,R.drawable.nav_mine_13,R.drawable.nav_mine_14,R.drawable.nav_mine_15)}
 val ctx=LocalContext.current
 var bitmaps by remember{mutableStateOf<Pair<Tab,List<ImageBitmap>>?>(null)}
 LaunchedEffect(shown){val w=ctx.resources.displayMetrics.widthPixels
  bitmaps=null // 先释放旧态16帧再解新态,峰值只驻一态
  bitmaps=shown to withContext(Dispatchers.IO){frames.map{NavFrameCache.get(ctx,it,w)}}}
 // 定稿帧数/总时长:主页16帧1200ms,下载/收藏/我的16帧1000ms,播放11帧825ms
 val frameCount=if(shown==Tab.PLAY)11 else 16
 val totalMs=when(shown){Tab.HOME->1200L;Tab.PLAY->825L;else->1000L}
 LaunchedEffect(shown,burst){frame=0
  while(true){ // 1秒压缩态62/63ms交替,16帧合计正好1000ms;其余原速75ms
   delay(if(totalMs==1000L){if(frame%2==0)62L else 63L}else 75L)
   frame=(frame+1)%frameCount}}
 fun tap(t:Tab){NavSound.play(t);pending=t;burst++;val gen=burst
  if(t!=Tab.PLAY)on(t) // 除播放外秒跳转:不等动画,立即显示指定页面
  val waitMs=when(t){Tab.HOME->1200L;Tab.PLAY->825L;else->1000L}
  scope.launch{delay(waitMs);if(t==Tab.PLAY&&burst==gen)on(t);if(burst==gen)pending=null}} // 播放11帧播满825ms后跳转;其余动画照旧播满,连点秒切旧计时不误清
 BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=4.dp).zIndex(2f)){ // zIndex:弹起星尘光轨叠内容区之上不被裁/盖
  val barW=maxWidth;val barH=barW*330f/720f
  val popH=barH*112f/330f // 胶囊上方弹起区,叠内容区显示不占位
  Box(Modifier.fillMaxWidth().height(barH-popH)){
   val bm=bitmaps?.takeIf{it.first==shown}?.second
   if(bm!=null)Image(bm[frame],null,
    // requiredSize绕过父Box高度约束:普通size会被压到胶囊区高度,整图纵向压扁变形(真机播放圆变椭圆)
    Modifier.offset(y=-popH).requiredSize(width=barW,height=barH)
     .alpha(if(cur==null&&pending==null)0.55f else 1f), // 搜索页无选中:整栏压暗
    contentScale=ContentScale.FillBounds)
   else Image(painterResource(frames[frame]),null,
    Modifier.offset(y=-popH).requiredSize(width=barW,height=barH)
     .alpha(if(cur==null&&pending==null)0.55f else 1f),
    contentScale=ContentScale.FillBounds)
   // 弹起图标本身可点(重播该态动画)
   val centers=listOf(0.139f,0.333f,0.500f,0.681f,0.868f)
   Box(Modifier.offset(x=barW*centers[shown.ordinal]-barW*0.10f,y=-popH)
    .size(width=barW*0.20f,height=popH).clickable{tap(shown)})
   // 五个透明点击区超链接:主页/下载/播放/收藏/我的
   Row(Modifier.fillMaxSize()){
    Tab.values().forEach{t->
     Box(Modifier.weight(1f).fillMaxHeight().clickable{tap(t)})}}}}
}

@Composable fun Title(t:String,s:String=""){Column(Modifier.padding(20.dp,14.dp)){
 Text(t,color=Color.White,fontSize=34.sp,fontWeight=FontWeight.Bold)
 if(s.isNotEmpty())Text(s,color=Cyan,fontSize=16.sp)}}

@Composable fun SongRow(song:Song,index:Int=-1,trailing:@Composable (()->Unit)?=null,onClick:()->Unit){
 val isCur=Player.current?.key==song.key
 Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=5.dp)
  .background(if(isCur)Color(0xFF2A1160) else Card,RoundedCornerShape(20.dp))
  .border(if(isCur)1.dp else 0.dp,if(isCur)Pink else Color.Transparent,RoundedCornerShape(20.dp))
  .clickable{onClick()}.padding(14.dp),verticalAlignment=Alignment.CenterVertically){
  if(index>=0)Text("${index+1}",color=if(index<3)Gold else Cyan,fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.width(36.dp))
  CoverImage(song.cover,Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),song)
  Spacer(Modifier.width(12.dp))
  Column(Modifier.weight(1f)){
   Text(song.name,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
   Text(song.singer,color=Color(0xFFB9A8FF),fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
   Text("♪ ${if(song.duration>0)fmt(song.duration*1000L) else "--:--"}  ·  ${srcLabel(song.source)}",color=Color(0xFF9A8ACD),fontSize=12.sp)}
  Spacer(Modifier.width(8.dp))
  Box(Modifier.size(40.dp).clip(CircleShape).background(Pink.copy(.18f),CircleShape).border(1.dp,Pink,CircleShape),contentAlignment=Alignment.Center){
   Text(if(isCur&&Player.playing)"❚❚" else "▶",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}
  trailing?.invoke()
 }
}
// 平台名自动识别:JS声明什么平台显示什么(含咪咕/汽水/电台等未知平台),默认名只兜底
fun srcLabel(s:String)=PlatformRegistry.label(s)
fun fmt(ms:Long):String{val s=(ms/1000).toInt();return "%d:%02d".format(s/60,s%60)}
// 封面双档(第2次分仓):大图512px/12MiB(播放页) + 小图150px/12MiB(列表),
// 字节封顶LRU;旧版120张不限字节理论120MiB。磁盘层80MB杀进程不重下。
class CoverLru(private val capBytes:Int){
 private val map=LinkedHashMap<String,androidx.compose.ui.graphics.ImageBitmap>(32,0.75f,true)
 private fun bytes(b:androidx.compose.ui.graphics.ImageBitmap)=
  runCatching{b.asAndroidBitmap().byteCount}.getOrDefault(b.width*b.height*4)
 @Synchronized operator fun get(k:String)=map[k]
 @Synchronized fun contains(k:String)=map.containsKey(k)
 @Synchronized operator fun set(k:String,v:androidx.compose.ui.graphics.ImageBitmap){
  map[k]=v
  while(map.values.sumOf{bytes(it)}>capBytes&&map.size>1)map.remove(map.keys.first())}
 @Synchronized fun clear(){map.clear()}
 @Synchronized fun totalBytes()=map.values.sumOf{bytes(it)}}
val coverCache=CoverLru(MemoryBudget.COVER_LARGE)
val coverCacheSmall=CoverLru(MemoryBudget.COVER_SMALL)
fun clearCoverCaches(){coverCache.clear();coverCacheSmall.clear()
 synchronized(coverUrlCache){coverUrlCache.clear()}}
fun decodeCover(bytes:ByteArray,maxPx:Int):androidx.compose.ui.graphics.ImageBitmap?{
 val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
 android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
 var sample=1;while(bounds.outWidth/sample>maxPx||bounds.outHeight/sample>maxPx)sample*=2
 return android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,
  android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})?.asImageBitmap()}
fun loadCoverBytes(url:String,large:Boolean):ByteArray{
 DiskCache.coverBytes(url)?.let{return it}
 // 网易picUrl多为http://p*.music.126.net,升https更稳;已有?时param用&拼,旧版拼出双?加载失败占位
 fun sized(u:String)=if(u.contains("music.126.net")&&!u.contains("param="))
  u+(if(u.contains("?"))"&" else "?")+(if(large)"param=500y500" else "param=200y200") else u
 val https=if(url.startsWith("http://"))"https://"+url.removePrefix("http://") else url
 val b=runCatching{Net.bytes(sized(https),max=2_000_000,timeoutMs=6000,readTimeoutMs=8000)}
  .getOrElse{Net.bytes(sized(url),max=2_000_000,timeoutMs=6000,readTimeoutMs=8000)} // https失败回原协议重试一次
 if(large)DiskCache.putCover(url,b) // 磁盘只存大图原字节,小图由大图采样
 return b}
val coverUrlCache=object:LinkedHashMap<String,String>(32,0.75f,true){
 override fun removeEldestEntry(e:MutableMap.MutableEntry<String,String>)=size>300}
// 封面并发限流:搜索结果几十行同时补封面(酷我还要跨源搜索)形成网络风暴,抢搜索与点播解析带宽=搜索慢/加载中主因之一
val coverFillSemaphore=java.util.concurrent.Semaphore(3)
val coverDlSemaphore=java.util.concurrent.Semaphore(6)
val coverFailCache=object:LinkedHashMap<String,Long>(64,0.75f,true){
 override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Long>)=size>300}
fun coverRecentlyFailed(key:String)=synchronized(coverFailCache){
 // 负缓存只压60秒:旧版5分钟,播放忙时一次补图超时,队列整批占位5分钟不重试
 val t=coverFailCache[key]?:0L;System.currentTimeMillis()-t<60*1000L}
fun cachedCoverUrl(key:String):String=synchronized(coverUrlCache){coverUrlCache[key]}
 ?:DiskCache.coverUrl(key)?.takeIf{MusicApi.validCover(it)}
  ?.also{u->synchronized(coverUrlCache){coverUrlCache[key]=u}}?:""
fun rememberCoverUrl(key:String,url:String){
 synchronized(coverUrlCache){coverUrlCache[key]=url};DiskCache.putCoverUrl(key,url)}
// 封面进内存:预取下一首封面位图+URL,切歌立马呈现不等网络(与歌词LRU同级120张)
fun prefetchCoverMemory(song:Song){
 var u=if(MusicApi.validCover(song.cover))song.cover else cachedCoverUrl(song.key)
 if(u.isEmpty()&&!coverRecentlyFailed(song.key)){
  if(!coverFillSemaphore.tryAcquire())return // 补图忙就跳过,播放页CoverImage会自己补,不排队抢带宽
  try{u=runCatching{MusicApi.cover(song)}.getOrDefault("")}finally{coverFillSemaphore.release()}
  if(u.isNotEmpty())rememberCoverUrl(song.key,u)} // 预取失败不写负缓存,队列行打开时还能自己补
 if(u.isEmpty()||coverCache.contains(u))return
 if(!coverDlSemaphore.tryAcquire())return
 try{runCatching{decodeCover(loadCoverBytes(u,true),512)?.also{coverCache[u]=it}}}
  finally{coverDlSemaphore.release()}}
@Composable fun CoverImage(url:String,modifier:Modifier,song:Song?=null){
 // 封面为空（酷狗搜索/酷我榜单无字段）时自动补图，列表封面饱满显示不留占位
 var realUrl by remember(url,song?.key){mutableStateOf(
  if(MusicApi.validCover(url))url else song?.let{synchronized(coverUrlCache){coverUrlCache[it.key]}}?:"")} // 组合期只读内存,落盘读在下面IO
 LaunchedEffect(song?.key){val s=song
  if(s!=null&&realUrl.isEmpty()&&!coverRecentlyFailed(s.key)){
   // 限流排队移IO阻塞等待:旧版每行主线程delay轮询,几十行同时轮询重组=列表页卡
   val u=withContext(Dispatchers.IO){coverFillSemaphore.acquire()
    try{cachedCoverUrl(s.key).ifEmpty{runCatching{MusicApi.cover(s)}.getOrDefault("")}}
    finally{coverFillSemaphore.release()}}
   if(u.isNotEmpty()){rememberCoverUrl(s.key,u);realUrl=u}
   else synchronized(coverFailCache){coverFailCache[s.key]=System.currentTimeMillis()}}}
 var bmp by remember(realUrl){mutableStateOf(coverCacheSmall[realUrl])}
 LaunchedEffect(realUrl){if(realUrl.isNotEmpty()&&bmp==null){
  val url=realUrl
  // 下载/解码失败隔1.2秒重试一次:旧版失败即占位到底,队列开着永不重试
  repeat(2){attempt->
   bmp=withContext(Dispatchers.IO){coverDlSemaphore.acquire();try{runCatching{
    decodeCover(loadCoverBytes(url,false),150)?.also{coverCacheSmall[url]=it}
   }.getOrNull()}finally{coverDlSemaphore.release()}}
   if(bmp!=null)return@LaunchedEffect
   if(attempt==0)delay(1200)}}}
 Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF2A1160),Color(0xFF4A0E4E)))),contentAlignment=Alignment.Center){
  if(bmp!=null)Image(bmp!!,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
  else Text("♪",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Bold)}}
fun radioRefillFn(ctx:android.content.Context,mode:String,cat:String):()->Reco.Result{
 val app=ctx.applicationContext
 return {val seed=Brain.nextSeed(app,if(cat.isEmpty())"mode_$mode" else "cat_$cat")
  if(cat.isEmpty())RadioEngine.fetchMode(app,mode,seed) else RadioEngine.fetchCategory(app,cat,seed,mode)}}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun HomePage(openSearch:()->Unit,openChart:()->Unit,showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 // 电台取歌协程不能绑HomePage:点模式/分类立即goPlay切页,rememberCoroutineScope随主页销毁被取消,
 // 取歌还没回来就被杀=点了不出歌(真机根源)。用独立作用域,切页后继续取歌起播
 val radioScope=remember{CoroutineScope(SupervisorJob()+Dispatchers.Main)}
 var mode by remember{mutableStateOf(Store.getStr(ctx,"home_mode","默认").takeIf{it in listOf("默认","熟悉","新鲜")} ?:"默认")} // 切页回来模式不丢,模式+分类精准
 var newSongs by remember{mutableStateOf<List<Song>>(emptyList())}
 var newPage by remember{mutableIntStateOf(0)}
 var loading by remember{mutableStateOf(false)}
 var showAllCat by remember{mutableStateOf(false)}
 var selectedCat by remember{mutableStateOf(Store.getStr(ctx,"home_cat",""))} // 单击只选择不跳页,双击才播放(防误跳定版);切页保留选择
 var catTick by remember{mutableIntStateOf(0)} // 分类排序刷新（置顶/常用）
 val pickGen=remember{java.util.concurrent.atomic.AtomicInteger(0)} // 连点分类/模式只认最后一次
 LaunchedEffect(Unit){loading=true
  // 新歌速递：按上线日期(publishTime)倒序，池50首，10首/页
  newSongs=withContext(Dispatchers.IO){runCatching{MusicApi.chart("3779629")
   .sortedByDescending{it.publish}.take(50)}.getOrDefault(emptyList())};loading=false}
 // 搜索词只用GoldPool 5金词,旧分类关键词已删
 // 分类严格过滤:只用本分类子目录关键词,不混榜单/其它分类;每路只取平台相关性前15(尾部必串分类);
 // 强标记串类剔除(DJ/儿歌/戏曲/相声等只许本类),非歌曲(节目/故事/有声)只许电台播客类
 fun strictCatFilter(cat:String,list:List<Song>):List<Song>{
  val djOk=cat in setOf("DJ/电音","抖音","动感健身","快乐时光","短视频二创形态")
  val kidOk=cat=="儿歌亲子";val operaOk=cat=="戏曲/传统曲艺"
  val talkOk=cat in setOf("深夜电台","播客/有声内容","搞笑/神曲/恶搞","助眠","冥想/瑜伽/正念","胎教/孕产")
  val base=list.filter{song->val t=song.name+" "+song.singer+" "+song.album
   (djOk||!Regex("(?i)DJ|Remix|串烧|夜店|酒吧").containsMatchIn(t))&&
   (kidOk||cat=="胎教/孕产"||!Regex("儿歌|宝宝|摇篮曲|胎教").containsMatchIn(t))&&
   (operaOk||!Regex("京剧|豫剧|越剧|黄梅戏|评剧|秦腔").containsMatchIn(t))&&
   (talkOk||!Regex("相声|小品|评书|有声书|故事会|电台节目|脱口秀").containsMatchIn(t))}
  // 强类目正向过滤(语言/形态可判的才加):命中够8首才启用,不足回退base防播空
  val pos:((Song)->Boolean)?=when(cat){
   "欧美"->{s->Regex("[A-Za-z]{3,}").containsMatchIn(s.name+" "+s.singer)}
   "K-Pop/韩流"->{s->Regex("[\\uAC00-\\uD7A3]|[A-Za-z]{3,}").containsMatchIn(s.name+" "+s.singer)}
   "日系/日语"->{s->Regex("[\\u3040-\\u30FF]|[A-Za-z]{3,}").containsMatchIn(s.name+" "+s.singer)}
   "儿歌亲子"->{s->Regex("儿歌|宝宝|儿童|亲子|动画|童谣|摇篮|早教").containsMatchIn(s.name+s.album)}
   "白噪音/环境音"->{s->Regex("雨|海浪|溪|森林|篝火|白噪音|环境|风扇|空调|城市|自然").containsMatchIn(s.name+s.album)}
   "ASMR/音效素材"->{s->Regex("(?i)ASMR|助眠|触发|敲击|耳语|音效").containsMatchIn(s.name+s.album)}
   "胎教/孕产"->{s->Regex("胎教|宝宝|婴儿|孕|莫扎特|安抚|自然").containsMatchIn(s.name+s.album)}
   "播客/有声内容"->{s->Regex("播客|有声|相声|评书|广播剧|谈话|故事").containsMatchIn(s.name+s.album)}
   else->null}
  if(pos!=null){val hit=base.filter(pos);if(hit.size>=8)return hit}
  return base}
 // 分类一批:子目录按批轮换(P0优先)+搜索翻页,续拉永远是本分类新歌;模式只在分类内排序,不加外类歌
 fun fetchCategoryBatch(cat:String,batch:Int,m:String,onFirst:(List<Song>)->Unit={}):List<Song>{
  val mc=MusicCats.firstOrNull{it.name==cat}?:return emptyList()
  val ordered=mc.subs.sortedBy{when(it.pri){"P0"->0;"P1"->1;else->2}}
  if(ordered.isEmpty())return emptyList()
  val picked=List(minOf(3,ordered.size)){ordered[(batch*3+it)%ordered.size]}
  // 搜索的是歌曲不是歌单:去掉歌单/歌曲/节目等泛词,否则搜到标题带这些词的串类歌
  val keys=picked.map{GoldPool.words(cat,it.name)[batch%5]}
  val page=batch/2+1
  val ex=java.util.concurrent.Executors.newFixedThreadPool(4)
  val cs=java.util.concurrent.ExecutorCompletionService<List<Song>>(ex)
  try{
   // 竞速够量即播:首批4.5秒/28首,续批9秒/36首;旧版等齐全部最坏12秒才起播
   val budget=if(batch==0)4500L else 9000L;val need=if(batch==0)28 else 36
   val futs=keys.map{k->cs.submit(java.util.concurrent.Callable<List<Song>>{MusicApi.search(k,page,timeoutMs=budget,minResults=18).take(20)})}+
    if(cat=="抖音"&&batch==0)listOf(cs.submit(java.util.concurrent.Callable<List<Song>>{MusicApi.chart("2250011882",3500).take(30)})) else emptyList()
   val deadline=System.currentTimeMillis()+budget;val raw=mutableListOf<Song>();var done=0;var firstFired=false
   while(done<futs.size&&raw.distinctBy{it.name+"|"+it.singer}.size<need){
    val left=deadline-System.currentTimeMillis();if(left<=0)break
    val f=runCatching{cs.poll(left,java.util.concurrent.TimeUnit.MILLISECONDS)}.getOrNull()?:break
    done++;raw+=runCatching{f.get()}.getOrDefault(emptyList())
    if(!firstFired&&raw.isNotEmpty()){firstFired=true
     runCatching{onFirst(raw.toList())}}} // 首路回来即暂定首歌预解析,与剩余选歌重叠
   futs.forEach{it.cancel(true)}
   return Brain.rank(ctx,strictCatFilter(cat,raw.distinctBy{it.name+"|"+it.singer}),m)}
  finally{ex.shutdownNow()}}
 fun playCategory(catIn:String){val cat=if(catIn=="DJ")"DJ/电音" else catIn
  val m=mode;val gen=pickGen.incrementAndGet();Store.putStr(ctx,"home_mode",m)
  Player.beginPending(m+" · "+cat);goPlay()
  radioScope.launch{
   val result=withContext(Dispatchers.IO){runCatching{
    var r=RadioEngine.fetchCategory(ctx,cat,RadioEngine.clickBatch("cat_$cat"),m,{Player.preResolveProvisional(ctx,it)},seedFirst=true)
    if(r.songs.isEmpty())r=RadioEngine.fetchCategory(ctx,cat,RadioEngine.clickBatch("cat_$cat"),m,{Player.preResolveProvisional(ctx,it)})
    r}.getOrNull()}
   radioScope.launch(Dispatchers.IO){runCatching{Brain.onCategory(ctx,cat)}} // 分类亲和记录移出点击链路,后台记
   catTick++
   if(gen!=pickGen.get())return@launch
   if(result==null||result.songs.isEmpty()){Player.loading=false;Player.pendingLabel=""
    showToast("分类加载失败，检查网络")}
   else Player.playListV2(ctx,result.songs,0,refill=radioRefillFn(ctx,m,cat),
    type="radio",reasons=result.reasons,catMap=result.categories,slots=result.slots,modeName=m,category=cat)}}
 fun playMode(m:String){mode=m;Store.putStr(ctx,"home_mode",m)
  val cat=selectedCat
  if(cat.isNotEmpty()){playCategory(cat);return} // 已选分类时点模式=新模式+原分类
  val gen=pickGen.incrementAndGet();Player.beginPending(m+"模式");goPlay();radioScope.launch{
   val result=withContext(Dispatchers.IO){runCatching{
    var r=RadioEngine.fetchMode(ctx,m,RadioEngine.clickBatch("mode_$m"),{Player.preResolveProvisional(ctx,it)},seedFirst=true)
    if(r.songs.isEmpty())r=RadioEngine.fetchMode(ctx,m,RadioEngine.clickBatch("mode_$m"),{Player.preResolveProvisional(ctx,it)})
    r}.getOrNull()}
   if(gen!=pickGen.get())return@launch
   if(result==null||result.songs.isEmpty()){Player.loading=false;Player.pendingLabel=""
    showToast("加载失败，检查网络")}
   else Player.playListV2(ctx,result.songs,0,refill=radioRefillFn(ctx,m,""),
    type="radio",reasons=result.reasons,catMap=result.categories,slots=result.slots,modeName=m,category="")}}
 fun onCategoryClick(c:String){
  val sel=if(c=="DJ")"DJ/电音" else c
  if(selectedCat==sel){ // 再点已选分类取消回全库，当前歌不切断，下一批全库
   selectedCat="";Store.putStr(ctx,"home_cat","")
   Player.updateRadioContext(mode,"",radioRefillFn(ctx,mode,""))
   showToast("已取消分类，下一批全库播放")}
  else{selectedCat=sel;Store.putStr(ctx,"home_cat",sel);playCategory(c)}}
 val catSub=mapOf("甜美女声" to "温柔治愈 每一句都心动","DJ" to "节奏现场 尽享律动","浪漫情歌" to "把爱意 唱进耳朵里","深夜电台" to "慢下来 陪你入眠",
  "KTV必点" to "开口就唱 全场合唱","粤语" to "经典粤韵 情怀满满","快乐时光" to "开心一刻 扫走烦恼",
  "抖音" to "热门神曲 刷到停不下","Chill放松" to "慢下来 享受此刻","图书馆" to "安静专注 陪你读书",
  "深夜EMO" to "夜深了 懂你的情绪","助眠" to "轻声入梦 安稳好眠","动感健身" to "燃起来 跟上节奏",
  "洗澡" to "哼着歌 放松一下","电音" to "电子浪潮 嗨翻全场","音乐视频" to "视听盛宴 精彩呈现",
  "好运" to "好运连连 心想事成","通勤必听" to "路上时光 刚刚好","怀旧老歌" to "岁月金曲 回忆杀",
  "国风" to "东方韵律 国潮当道","欧美" to "全球热单 潮流前线","说唱" to "节奏押韵 态度拉满","轻音乐" to "纯净旋律 舒缓身心")
 val homeCats=listOf("甜美女声","DJ","浪漫情歌","深夜电台")
 val catGrad=listOf(listOf(Color(0xFF7A1E5E),Color(0xFF2A1160)),listOf(Color(0xFF1E2A7A),Color(0xFF4A0E4E)),
  listOf(Color(0xFF5E1E3A),Color(0xFF1A0E3A)),listOf(Color(0xFF0E3A4A),Color(0xFF12082E)),
  listOf(Color(0xFF4A2A00),Color(0xFF2A1160)),listOf(Color(0xFF0E4A2A),Color(0xFF12082E)))
 val baseCats=MusicCats.map{it.name}.filterNot{it in listOf("甜美女声","DJ/电音","浪漫情歌","深夜电台")} // 展开只列其余49类:主页4类已在上方,不重复;基础txt顺序(置顶/常用再靠前)
 var orderedCats by remember{mutableStateOf(baseCats)}
 var pinnedSet by remember{mutableStateOf<Set<String>>(emptySet())}
 LaunchedEffect(catTick){val r=withContext(Dispatchers.IO){runCatching{
  Brain.sortedCats(ctx,baseCats) to Brain.pinned(ctx)}.getOrNull()}
  if(r!=null){orderedCats=r.first;pinnedSet=r.second}}
 LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){ // 透明底:根背景星空透过导航玻璃显示;底部留白让末项能滚出导航上方
  // 主图百分百复制：定稿图 1000502532 整幅裁入（头图+搜索+听歌模式），透明点击区叠在原位置
  item{BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1260f/972f)){
    Image(painterResource(R.drawable.home_top),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
    val W=maxWidth;val H=maxHeight
    // 点击区按定稿图1260x802实测:排行榜925,72-1225,188 搜索35,262-1225,352 模式卡y490-790
    Box(Modifier.offset(x=W*0.729f,y=H*0.210f).size(W*0.243f,H*0.119f).clickable{openChart()})
    Box(Modifier.offset(x=W*0.029f,y=H*0.403f).size(W*0.942f,H*0.095f).clickable{openSearch()})
    // 三模式同大满贴(0.3.278参照图282x230/926):图2没选中/图3选中发光+勾选烘入;紧裁去黑边,框比例与图660x500完全一致不拉伸,卡区星云背景无黑边;
    // 熟悉/新鲜无「当前」标签,选中发光+勾选
    listOf(Triple("默认",0.0292f,R.drawable.mode_default_sel to R.drawable.mode_default_unsel),
     Triple("熟悉",0.3477f,R.drawable.mode_familiar_sel to R.drawable.mode_familiar_unsel),
     Triple("新鲜",0.6663f,R.drawable.mode_fresh_sel to R.drawable.mode_fresh_unsel)).forEach{(m,fx,imgs)->
     Box(Modifier.offset(x=W*fx,y=H*0.647f).size(W*0.3045f,H*0.322f)
      .clickable{playMode(m)}){
      Image(painterResource(if(mode==m)imgs.first else imgs.second),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
     }}}}
  // 分类整幅裁入：标题+四张照片卡与定稿图一模一样，透明点击区
  item{BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1260f/757f)){
    Image(painterResource(R.drawable.home_cats),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
    val W=maxWidth;val H=maxHeight
    // 点击区按定稿图926x556实测:卡x35/642宽585 y122/433高296,全部右上
    Box(Modifier.offset(x=W*0.850f,y=H*0.030f).size(W*0.130f,H*0.090f).clickable{showAllCat=!showAllCat})
    listOf("甜美女声" to (0.029f to 0.160f),"DJ" to (0.509f to 0.160f),
     "浪漫情歌" to (0.029f to 0.583f),"深夜电台" to (0.509f to 0.583f)).forEach{(c,pos)->
     val selCat=if(c=="DJ")"DJ/电音" else c
     // 选框与底图卡框完全对齐:同偏移同尺寸,圆角11dp按底图卡角实测约36px/1260宽,边框1.5dp内贴卡框
     Box(Modifier.offset(x=W*pos.first,y=H*pos.second).size(W*0.462f,H*0.403f)
      .clip(RoundedCornerShape(11.dp))
      .then(if(selectedCat==selCat)Modifier.border(1.5.dp,Gold,RoundedCornerShape(11.dp)) else Modifier)
      .clickable{onCategoryClick(c)}){ // 点分类立即模式+分类出歌
      if(selectedCat==selCat)SelectBadge(true,Modifier.align(Alignment.TopEnd).padding(end=6.dp,top=6.dp))}}}}
  // 全部展开：只列其余49分类（主页4类不重复），txt基础顺序，定稿图整卡，大小间距按首页4卡；单击选择/双击播放/长按置顶；
  // 排序=置顶(后置顶插最前)>常用次数>最近；长按置顶/取消
  if(showAllCat){
   itemsIndexed(orderedCats.chunked(2)){ri,row->
   // 展开卡照首页四卡布局:左距.028W/卡宽.464W/列距行距.016W/卡比例528x1044同首页,全按屏宽比例不写死dp
   BoxWithConstraints(Modifier.fillMaxWidth()){val W=maxWidth;val cardW=W*0.464f;val cardH=cardW*(528f/1044f) // 卡高与首页四卡同比例585x296,49张素材已统一1044x528,整卡覆盖不拉伸
   Row(Modifier.padding(start=W*0.028f,top=if(ri==0)0.dp else W*0.016f),horizontalArrangement=Arrangement.spacedBy(W*0.016f)){ // 行距=列距统一;首行贴主页图下边距(图内已留白)避免衔接间距翻倍,上下间距与主页一致不挤(0.3.280)
    row.forEach{c->
     val idx=MusicCats.indexOfFirst{it.name==c}+1
     val bgId=remember(c){ctx.resources.getIdentifier("catbg_%02d".format(idx),"drawable",ctx.packageName)}
     Box(Modifier.width(cardW).height(cardH).clip(RoundedCornerShape(11.dp)) // 圆角同首页四卡11dp,选框与卡框同尺寸完全对齐
      .border(if(selectedCat==c)1.5.dp else 1.dp,if(selectedCat==c)Gold else Color.White.copy(.2f),RoundedCornerShape(11.dp))
      .combinedClickable(onClick={onCategoryClick(c)},onLongClick={ // 点分类立即出歌,长按置顶
       val nowPinned=Brain.togglePin(ctx,c);catTick++
       showToast(if(nowPinned)"已置顶 $c" else "已取消置顶 $c")})) {
      // 49定稿图整卡使用：卡内文字/小图标/箭头已在定稿图上，代码不叠加不乱裁
      if(bgId!=0)Image(painterResource(bgId),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) // 等比裁切铺满:原图覆盖不拉伸不变形
      if(c in pinnedSet)Text("置顶",color=Color(0xFF3A2A00),fontSize=10.sp,fontWeight=FontWeight.Bold,modifier=Modifier.align(Alignment.TopEnd).padding(end=if(selectedCat==c)27.dp else 6.dp,top=6.dp).background(Gold,RoundedCornerShape(50)).padding(horizontal=7.dp,vertical=2.dp))
      if(selectedCat==c)SelectBadge(true,Modifier.align(Alignment.TopEnd).padding(end=6.dp,top=6.dp))}}
    if(row.size==1)Spacer(Modifier.width(cardW))}}}}
  // 新歌速递：按图做，10首/页，换一批显示下一批未显示的，最后一批后回到第一批
  item{Spacer(Modifier.height(12.dp))
   Row(Modifier.padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
    Text("新歌速递",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
    Spacer(Modifier.width(10.dp));Text("NEW RELEASES",color=Color(0xFFB8A888),fontSize=10.sp,letterSpacing=2.sp,modifier=Modifier.weight(1f))
    Text("换一批  ›",color=Color(0xFFE8DCC0),fontSize=13.sp,modifier=Modifier.clickable{
     val pages=maxOf(1,(newSongs.size+9)/10);newPage=(newPage+1)%pages})}
   if(loading)Text("加载中…",color=Gold,modifier=Modifier.padding(horizontal=14.dp,vertical=6.dp))
   Spacer(Modifier.height(8.dp))}
  // 按图：每首独立深色卡，封面/歌名歌手/NEW(上线7天内)/时长m:ss/金圈播放，无爱心
  itemsIndexed(newSongs.drop(newPage*10).take(10)){i,song->
   val isNew=song.publish>0&&System.currentTimeMillis()-song.publish in 0..7L*24*3600*1000
   Row(Modifier.padding(horizontal=11.dp,vertical=4.dp).fillMaxWidth()
    .background(Color(0xFF17142E),RoundedCornerShape(16.dp))
    // 主页点歌=汽水式无限续播:点中首先播,其余新歌洗牌跟上,续拉新歌搜索翻页+榜单轮换无限追加,不管列表/随机模式都不限首数(旧版无refill只有50首循环)
    .clickable{val pg=java.util.concurrent.atomic.AtomicInteger(0)
     // 点中首歌是用户明确选择保留;自动跟上的新歌尾巴同样硬排除上一批零重合
     Player.playListV2(ctx,listOf(song)+newSongs.filter{it.key!=song.key&&
      !QueueGate.tooShort(it)&&Reco.workKey(it) !in VariantStore.lastBatch(ctx)},0,refill={
      val b=pg.incrementAndGet()
      val r=runCatching{MusicApi.search(if(b%3==0)"热歌" else "新歌",b,timeoutMs=9000,minResults=24)}.getOrDefault(emptyList())
       .ifEmpty{runCatching{MusicApi.chart(listOf("3779629","3778678","19723756","2884035")[b%4],5000)}.getOrDefault(emptyList())}
      Brain.decide(ctx,r.mapIndexed{idx,x->Reco.Candidate(x,"new","",idx)},mode,"",seed=b.toLong())},
      type="radio",reasons=mapOf(song.key to "新歌速递"),catMap=emptyMap(),slots=emptyMap(),modeName=mode,category="");goPlay()}
    .padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
    CoverImage(song.cover,Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)),song)
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)){
     Text(song.name,color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
     Text(song.singer,color=Color(0xFFB8AA96),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
    if(isNew){Box(Modifier.background(Brush.linearGradient(listOf(Color(0xFFE8B45A),Color(0xFF9A6420))),RoundedCornerShape(6.dp))
      .padding(horizontal=7.dp,vertical=2.dp)){Text("NEW",color=Color(0xFF2A1A00),fontSize=10.sp,fontWeight=FontWeight.Bold)}
     Spacer(Modifier.width(10.dp))}
    Text(if(song.duration>0)"${song.duration/60}:%02d".format(song.duration%60) else "--:--",
     color=Color(0xFFD8CBB2),fontSize=13.sp)
    Spacer(Modifier.width(12.dp))
    Box(Modifier.size(38.dp).border(1.dp,Gold,CircleShape),contentAlignment=Alignment.Center){
     Text("▶",color=Color(0xFFFFE3A3),fontSize=14.sp)}}}
  item{Spacer(Modifier.height(18.dp))}
 }
}
@Composable fun ChartPage(showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current
 // 定稿图：第一排音源切换（全部/网易云/QQ/酷狗/酷我，有数据才显示），第二排该源排行类目（目录自动识别）
 var srcIdx by remember{mutableIntStateOf(1)} // 默认网易云
 var chartIdx by remember{mutableIntStateOf(0)}
 var songs by remember{mutableStateOf<List<Song>>(emptyList())}
 var loading by remember{mutableStateOf(false)}
 val commonCats=listOf("热歌榜","新歌榜","飙升榜","电音榜","说唱榜")
 // 平台列表定版:固定网易云/QQ音乐/酷狗音乐/酷我音乐/电台在前,后面仅带子目录(charts/topLists/categories)的声明平台自动加,无子目录不加只参加搜索
 var platforms by remember{mutableStateOf<List<PlatformInfo>>(
  MusicApi.chartSources.map{(code,name,charts)->PlatformInfo(code,name,charts)})} // 内置兜底先显示,JS声明后合并,不变空
 LaunchedEffect(Unit){val declared=withContext(Dispatchers.IO){
  runCatching{PlatformRegistry.chartPlatforms(ctx)}.getOrDefault(emptyList())}
  if(declared.isNotEmpty())platforms=declared} // 异常保留内置四平台兜底,不覆盖成空
 var catalog by remember{mutableStateOf<List<Pair<String,String>>>(MusicApi.chartSources[0].third)}
 val srcLabels=listOf("全部")+platforms.map{it.name}
 LaunchedEffect(srcIdx,platforms){chartIdx=0
  if(srcIdx==0){catalog=commonCats.map{it to it}}
  else{val src=platforms.getOrNull(srcIdx-1)?:return@LaunchedEffect;catalog=src.charts
   val cat=withContext(Dispatchers.IO){runCatching{MusicApi.chartCatalog(ctx,src.code)}.getOrDefault(emptyList())}
   if(cat.isNotEmpty())catalog=cat}}
 var chartGen by remember{mutableIntStateOf(0)}
 LaunchedEffect(srcIdx,catalog,chartIdx,platforms){if(catalog.isEmpty()||platforms.isEmpty())return@LaunchedEffect;loading=true
  val gen=++chartGen
  val catName=catalog[chartIdx.coerceIn(0,catalog.size-1)].first
  songs=withContext(Dispatchers.IO){runCatching{
   if(srcIdx==0){
    // 全部：各源同名类目聚合，去重交错
    val perSource=platforms.filter{it.code!="dt"}.map{src->
     val cat=runCatching{MusicApi.chartCatalog(ctx,src.code)}.getOrDefault(src.charts)
     val hit=cat.firstOrNull{it.first.contains(catName.removeSuffix("榜"))}?:cat.firstOrNull()
     if(hit==null)emptyList() else runCatching{MusicApi.chartByCtx(ctx,src.code,hit.second)}.getOrDefault(emptyList())}
    val merged=mutableListOf<Song>();val seen=mutableSetOf<String>()
    // 排行榜源是多少首是多少:不截断不补齐,各源原数交错去重后全列
    val maxN=perSource.maxOfOrNull{it.size}?:0
    for(i in 0 until maxN)for(list in perSource)if(i<list.size){
     val s=list[i];if(seen.add(s.name+"|"+s.singer))merged+=s}
    merged
   }else{
    val src=platforms[srcIdx-1]
    MusicApi.chartByCtx(ctx,src.code,catalog[chartIdx.coerceIn(0,catalog.size-1)].second)
   }}.getOrDefault(emptyList())}
  if(gen!=chartGen)return@LaunchedEffect // 旧请求不覆盖新榜单
  if(songs.isEmpty())songs=withContext(Dispatchers.IO){
   GoldPool.seedSongs(ctx,"华语流行")+GoldPool.seedSongs(ctx,"抖音")} // 歌曲层兜底不变空(0.3.315错键修复:53类实际类名「抖音」,原「抖音热歌」查无此键恒空)
  loading=false}
 Column{
  Image(painterResource(R.drawable.chart_head),null,Modifier.fillMaxWidth().aspectRatio(1152f/495f),contentScale=ContentScale.FillBounds)
  Spacer(Modifier.height(12.dp))
  // 第一排：音源切换
  Row(Modifier.padding(horizontal=16.dp).horizontalScroll(rememberScrollState()),
   horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
   Text("音源",color=Color.LightGray,fontSize=14.sp)
   srcLabels.forEachIndexed{i,label->val sel=i==srcIdx
    Box(Modifier.background(if(sel)Brush.linearGradient(listOf(Color(0xFFFFD98A),Gold)) else Brush.linearGradient(listOf(Card,Card)),RoundedCornerShape(16.dp))
     .border(1.dp,if(sel)Gold else Color.White.copy(.2f),RoundedCornerShape(16.dp))
     .clickable{srcIdx=i}.padding(horizontal=16.dp,vertical=9.dp)){
     Text(if(i==0&&sel)"全部 👑" else label,color=if(sel)Color.Black else Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}}}
  Spacer(Modifier.height(12.dp))
  // 第二排：该源排行类目（文字页签，金色下划线选中）
  Row(Modifier.padding(horizontal=16.dp).horizontalScroll(rememberScrollState()),
   horizontalArrangement=Arrangement.spacedBy(22.dp)){
   catalog.forEachIndexed{i,(name,_)->val sel=i==chartIdx
    Column(Modifier.clickable{chartIdx=i},horizontalAlignment=Alignment.CenterHorizontally){
     Text(name,color=if(sel)Color.White else Color.Gray,fontSize=17.sp,fontWeight=if(sel)FontWeight.Bold else FontWeight.Normal)
     Spacer(Modifier.height(4.dp))
     Box(Modifier.width(28.dp).height(3.dp).background(if(sel)Gold else Color.Transparent,RoundedCornerShape(2.dp)))}}}
  Spacer(Modifier.height(8.dp))
  Row(Modifier.padding(horizontal=16.dp)){
   Text("排名",color=Color.Gray,fontSize=12.sp,modifier=Modifier.width(40.dp))
   Text("歌名",color=Color.Gray,fontSize=12.sp,modifier=Modifier.weight(1f))
   Text("音质",color=Color.Gray,fontSize=12.sp,modifier=Modifier.width(62.dp))
   Text("时长",color=Color.Gray,fontSize=12.sp,modifier=Modifier.width(44.dp),textAlign=TextAlign.End)
   if(songs.isNotEmpty())Text("  共${songs.size}首",color=Gold,fontSize=12.sp)}
  if(loading)Text("加载中…",color=Cyan,modifier=Modifier.padding(20.dp))
  LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){itemsIndexed(songs){i,s->
   Row(Modifier.fillMaxWidth().clickable{Player.playListSimple(ctx,songs,i,"chart");goPlay()}
    .padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.width(40.dp),horizontalAlignment=Alignment.CenterHorizontally){
     if(i==0)Text("👑",fontSize=13.sp)
     Text("${i+1}",color=if(i==0)Gold else if(i==1)Color(0xFFE8E8F0) else if(i==2)Color(0xFFE8A87A) else Color.White,
      fontSize=if(i<3)25.sp else 21.sp,fontWeight=FontWeight.Bold)}
    CoverImage(s.cover,Modifier.size(52.dp).clip(RoundedCornerShape(9.dp)),s)
    Spacer(Modifier.width(11.dp))
    Column(Modifier.weight(1f)){
     Text(s.name,color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold,lineHeight=21.sp)
     Text("● ${srcLabel(s.source)} · ${s.singer}",color=Color(0xFFB9A8FF),fontSize=12.sp,lineHeight=15.sp)}
    Spacer(Modifier.width(8.dp))
    Box(Modifier.width(62.dp).border(1.dp,if(s.qualities.contains("flac"))Gold.copy(.8f) else Cyan.copy(.6f),RoundedCornerShape(7.dp))
     .padding(vertical=3.dp),contentAlignment=Alignment.Center){
     Text(if(s.qualities.contains("flac"))"SQ 无损" else "标准",color=if(s.qualities.contains("flac"))Gold else Cyan,fontSize=11.sp)}
    Text(if(s.duration>0)"%d:%02d".format(s.duration/60,s.duration%60) else "--:--",
     color=Color.LightGray,fontSize=13.sp,modifier=Modifier.width(44.dp),textAlign=TextAlign.End)}
   Divider(color=Color.White.copy(.07f),modifier=Modifier.padding(horizontal=16.dp))}}
 }
}

// 搜索页状态跨播放页保留:从搜索进播放,系统返回回搜索历史置顶位置,结果/滚动不丢
object SearchState{
 var query=""
 var results:List<Song> = emptyList()
 var searched=false
 var scroll=0
 var historyY=0
 var autoKeyboard=false // 主页点搜索栏直达:进搜索页自动打开输入法;播放页返回不置位,不弹键盘
 var reset=false // 主页新进搜索=第二次搜索:搜索栏恢复初始值+清上次结果;播放页返回不置位,保留结果
}
@Composable fun SearchPage(onBack:()->Unit,showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 // 第二次搜索(主页新进):搜索栏初始值/无上次结果;播放页返回保留结果与位置
 val freshEntry=remember{val r=SearchState.reset;SearchState.reset=false
  if(r){SearchState.query="";SearchState.results=emptyList();SearchState.searched=false;SearchState.scroll=0};r}
 var query by remember{mutableStateOf(if(freshEntry)"" else SearchState.query)}
 var results by remember{mutableStateOf(if(freshEntry)emptyList() else SearchState.results)}
 var searched by remember{mutableStateOf(if(freshEntry)false else SearchState.searched)}
 val scrollState=rememberScrollState(if(freshEntry)0 else SearchState.scroll)
 var historyY by remember{mutableIntStateOf(SearchState.historyY)}
 LaunchedEffect(scrollState){snapshotFlow{scrollState.value}.collect{SearchState.scroll=it}}
 var loading by remember{mutableStateOf(false)}
 var hot by remember{mutableStateOf<List<Song>>(emptyList())}
 var history by remember{mutableStateOf<List<String>>(Store.history(ctx))}
 val focus=remember{FocusRequester()};val keyboard=LocalSoftwareKeyboardController.current
 LaunchedEffect(Unit){val autoKb=SearchState.autoKeyboard;SearchState.autoKeyboard=false;if(autoKb)launch{repeat(6){delay(if(it==0)120 else 250);runCatching{focus.requestFocus()};keyboard?.show()}}
  hot=withContext(Dispatchers.IO){runCatching{MusicApi.chart("3778678").take(10)}.getOrDefault(emptyList())}
  if(hot.size<10){ // 热榜拉不到用包内种子热歌补满10行,面板不压成空细框
   val seed=withContext(Dispatchers.IO){GoldPool.seedSongs(ctx,"华语流行")}
   hot=(hot+seed).distinctBy{it.name+"|"+it.singer}.take(10)}}
 var searchGen by remember{mutableIntStateOf(0)}
 fun doSearch(q:String){if(q.isBlank())return;query=q;loading=true;searched=true;results=emptyList()
  SearchState.query=q;SearchState.searched=true;SearchState.results=emptyList()
  Store.addHistory(ctx,q);history=Store.history(ctx);keyboard?.hide()
  searchGen+=1;val gen=searchGen;var prefetched=false
  // 跳转竞态修复:旧版80ms animateScrollTo一次,键盘收起/历史chips增高/结果未到时
  // maxScroll不够被钳制或动画被打断=有概率没跳/热门个别没跳。改瞬时scrollTo多时点重试,
  // 首批结果上屏(内容增高)后再校正一次;只认当前gen,旧搜索不抢滚动。
  fun jumpToHistory(){scope.launch{for(d in listOf(0L,120L,350L)){
   delay(d);if(gen!=searchGen)break
   if(historyY>0)runCatching{scrollState.scrollTo((historyY-24).coerceAtLeast(0))}}}}
  jumpToHistory()
  // 流式搜索:首家平台回来立即上屏+预解析前6首(点歌命中缓存秒播),其余平台回来再合并补齐;
  // 旧版等齐四平台最坏10秒才显示、点歌才从零解析一直加载中
  scope.launch{
   withContext(Dispatchers.IO){runCatching{MusicApi.searchStreaming(q){part->
    scope.launch(Dispatchers.Main){if(gen==searchGen){val first=results.isEmpty()
     results=part;SearchState.results=part;loading=false
     if(first)jumpToHistory() // 结果上屏内容增高后校正到历史置顶,防钳制没跳到位
     if(!prefetched){prefetched=true;Player.prefetchSearchResults(ctx,part)}}}}}}
   if(gen==searchGen){loading=false;if(results.isEmpty())showToast("没搜到，换个关键词")}}}
 val voice=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
  val t=r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
  if(!t.isNullOrBlank())doSearch(t)}
 Box{AsyncResImage(R.drawable.search_bg,Modifier.fillMaxSize(),ContentScale.Crop)
 // 按原图1152宽等比适配:所有尺寸=原图像素*屏宽/1152,不拉伸不变形
 BoxWithConstraints(Modifier.fillMaxSize()){val u=maxWidth.value/1152f
  fun px(v:Int)=(v*u).dp
  fun fs(v:Int)=(v*u).sp
 Column(Modifier.fillMaxSize().verticalScroll(scrollState)){
  Spacer(Modifier.height(px(150)))
  Row(Modifier.padding(start=px(35),end=px(45)),verticalAlignment=Alignment.CenterVertically){
   AsyncResImage(R.drawable.search_note,Modifier.size(width=px(260),height=px(190)),ContentScale.Fit)
   Spacer(Modifier.width(px(8)))
   Text("搜索",color=Color.White,fontSize=fs(98),fontWeight=FontWeight.Bold)
   Spacer(Modifier.width(px(22)))
   Text("S E A R C H",color=Color(0xFFB9A8FF),fontSize=fs(30),modifier=Modifier.padding(top=px(42)))}
  Spacer(Modifier.height(px(34)))
  Row(Modifier.padding(horizontal=px(45)).fillMaxWidth().height(px(125))
    .background(Brush.linearGradient(listOf(Color(0xD91E0B5E),Color(0xD93A0B6E))),RoundedCornerShape(px(62)))
    .border(px(3),Brush.linearGradient(listOf(Cyan,Color(0xFF8A4DFF),Pink)),RoundedCornerShape(px(62)))
    .padding(start=px(55),end=px(14)),
    verticalAlignment=Alignment.CenterVertically){
    AsyncResImage(R.drawable.search_magnifier,Modifier.size(width=px(55),height=px(57)),ContentScale.Fit)
    Spacer(Modifier.width(px(38)))
    Box(Modifier.weight(1f)){
     if(query.isEmpty())Text("搜索歌曲、歌手、专辑",color=Color(0xFFC9A8FF),fontSize=fs(50),maxLines=1)
     BasicTextField(value=query,onValueChange={query=it;SearchState.query=it},singleLine=true,
      // 输入法回车=搜索并跳历史置顶(旧版无imeAction,回车无反应)
      keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
      keyboardActions=KeyboardActions(onSearch={doSearch(query)}),
      modifier=Modifier.fillMaxWidth().focusRequester(focus),
      textStyle=TextStyle(color=Color.White,fontSize=fs(50)),
      cursorBrush=Brush.linearGradient(listOf(Cyan,Pink)))}
    Box(Modifier.width(px(2)).height(px(64)).background(Color.White.copy(.25f)))
    Box(Modifier.clip(CircleShape).clickable{
     runCatching{voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN")})}.onFailure{showToast("语音搜索不可用")}}
     .padding(horizontal=px(38),vertical=px(24))){AsyncResImage(R.drawable.search_mic,Modifier.size(width=px(48),height=px(63)),ContentScale.Fit)}
    Box(Modifier.width(px(248)).height(px(91))
     .background(Brush.linearGradient(listOf(Color(0xFF731DFC),Color(0xFFC40EDC),Color(0xFFF737DA))),RoundedCornerShape(px(46)))
     .border(px(2),Color(0xFFFFB8F2).copy(.85f),RoundedCornerShape(px(46)))
     .clickable{doSearch(query)},contentAlignment=Alignment.Center){
     Text("搜索",color=Color.White,fontSize=fs(52),fontWeight=FontWeight.Bold)}}
  Spacer(Modifier.height(px(78)))
  Row(Modifier.padding(start=px(38),end=px(45)),verticalAlignment=Alignment.CenterVertically){
    AsyncResImage(R.drawable.search_flame,Modifier.size(width=px(82),height=px(88)),ContentScale.Fit)
    Spacer(Modifier.width(px(14)))
    Text("热门搜索",color=Color.White,fontSize=fs(66),fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
    Text("换一批 ⟳",color=Color(0xFFD8B8FF),fontSize=fs(46),modifier=Modifier.clickable{hot=hot.shuffled()})}
  Spacer(Modifier.height(px(34)))
  // 热门面板半透明玻璃,透出背景星云(原图面板内有星云流光,不是平底)
  Column(Modifier.padding(horizontal=px(38)).fillMaxWidth()
    .background(Brush.linearGradient(listOf(Color(0x592A0B6E),Color(0x401A0B4E),Color(0x593A0B5E))),RoundedCornerShape(px(36)))
    .border(px(2),Brush.linearGradient(listOf(Cyan.copy(.8f),Color(0xFF8A4DFF),Pink.copy(.9f))),RoundedCornerShape(px(36)))
    .padding(horizontal=px(42),vertical=px(18))){
  (0 until 5).forEach{ri->
   Row(horizontalArrangement=Arrangement.spacedBy(px(40))){
   listOf(ri,ri+5).forEach{idx->val s=hot.getOrNull(idx)
    if(s==null){Spacer(Modifier.weight(1f));return@forEach}
    Row(Modifier.weight(1f).height(px(106)).clickable{doSearch(s.name)},verticalAlignment=Alignment.CenterVertically){
     if(idx<3)Box(Modifier.size(px(58)).background(Brush.linearGradient(
       if(idx==0)listOf(Color(0xFFFF3B7A),Color(0xFFFF5CA8)) else if(idx==1)listOf(Color(0xFFFF8A2A),Color(0xFFFFB03A)) else listOf(Color(0xFF8A4DFF),Color(0xFFB45CFF))),
       RoundedCornerShape(px(14))),contentAlignment=Alignment.Center){
       Text("${idx+1}",color=Color.White,fontWeight=FontWeight.Bold,fontSize=fs(40))}
     else Text("${idx+1}",color=Color(0xFFB45CFF),fontWeight=FontWeight.Bold,fontSize=fs(46),modifier=Modifier.width(px(58)),textAlign=TextAlign.Center)
     Spacer(Modifier.width(px(30)))
     Text(s.name,color=Color.White,fontSize=fs(48),maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
     if(idx==0)AsyncResImage(R.drawable.search_flame,Modifier.size(width=px(44),height=px(46)),ContentScale.Fit)
     if(idx==1)Text("▲热",color=Color(0xFFFF9A2A),fontSize=fs(38),fontWeight=FontWeight.Bold)}}
   }
   if(ri<4)Divider(color=Color.White.copy(.12f))}}
  Spacer(Modifier.height(px(72)))
  Row(Modifier.padding(start=px(48),end=px(52)).onGloballyPositioned{historyY=it.positionInParent().y.toInt();SearchState.historyY=historyY},verticalAlignment=Alignment.CenterVertically){
    Canvas(Modifier.size(px(54)).offset(y=px(5))){val w=size.width;val h=size.height
     drawCircle(Color.White,w*0.44f,Offset(w/2,h/2),style=androidx.compose.ui.graphics.drawscope.Stroke(w*0.07f))
     drawLine(Color.White,Offset(w/2,h/2),Offset(w/2,h*0.28f),w*0.07f,StrokeCap.Round)
     drawLine(Color.White,Offset(w/2,h/2),Offset(w*0.68f,h*0.60f),w*0.07f,StrokeCap.Round)}
    Spacer(Modifier.width(px(24)))
    Text("搜索历史",color=Color.White,fontSize=fs(60),lineHeight=fs(66),fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
    Canvas(Modifier.size(px(52)).offset(y=px(5)).clickable{Store.clearHistory(ctx);history=emptyList()}){
     val w=size.width;val h=size.height;val sw=w*0.07f
     val st=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round)
     drawLine(Color.White,Offset(w*0.14f,h*0.24f),Offset(w*0.86f,h*0.24f),sw,StrokeCap.Round)
     drawLine(Color.White,Offset(w*0.38f,h*0.24f),Offset(w*0.38f,h*0.12f),sw,StrokeCap.Round)
     drawLine(Color.White,Offset(w*0.62f,h*0.24f),Offset(w*0.62f,h*0.12f),sw,StrokeCap.Round)
     drawLine(Color.White,Offset(w*0.38f,h*0.12f),Offset(w*0.62f,h*0.12f),sw,StrokeCap.Round)
     val body=Path().apply{moveTo(w*0.22f,h*0.24f);lineTo(w*0.30f,h*0.90f);lineTo(w*0.70f,h*0.90f);lineTo(w*0.78f,h*0.24f)}
     drawPath(body,Color.White,style=st)
     drawLine(Color.White,Offset(w*0.42f,h*0.40f),Offset(w*0.44f,h*0.74f),sw,StrokeCap.Round)
     drawLine(Color.White,Offset(w*0.58f,h*0.40f),Offset(w*0.56f,h*0.74f),sw,StrokeCap.Round)}}
   Spacer(Modifier.height(px(40)))
   FlowRowChips(history){doSearch(it)}
   Spacer(Modifier.height(px(40)))
  if(searched){
   Row(Modifier.padding(horizontal=px(52),vertical=px(20))){Text(if(loading)"搜索中…" else "歌曲结果 ♪",color=Color.White,fontSize=fs(54),fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));if(!loading)Text("共 ${results.size} 首",color=Color(0xFFB9A8FF),fontSize=fs(38))}
   results.forEachIndexed{i,s->SongRow(s){SearchState.scroll=(historyY-24).coerceAtLeast(0);Player.playListSimple(ctx,results,i);goPlay()}}
  }
  Spacer(Modifier.height(px(440)))
 }}}}

@Composable fun FlowRowChips(items:List<String>,onClick:(String)->Unit){
 BoxWithConstraints(Modifier.fillMaxWidth()){val u=maxWidth.value/1152f;fun px(v:Int)=(v*u).dp
 Column(Modifier.padding(horizontal=px(52))){
  items.chunked(3).forEach{row->Row(horizontalArrangement=Arrangement.spacedBy(px(28)),modifier=Modifier.padding(vertical=px(10))){
   row.forEach{h->Box(Modifier.height(px(92)).background(Brush.linearGradient(listOf(Color(0xCC2A0B6E),Color(0xCC1A0B4E))),RoundedCornerShape(px(46))).border(px(2),Brush.linearGradient(listOf(Cyan.copy(.6f),Pink.copy(.7f))),RoundedCornerShape(px(46))).clickable{onClick(h)}.padding(horizontal=px(48)),contentAlignment=Alignment.Center){
    Text(h,color=Color.White,fontSize=(46*u).sp,maxLines=1)}}}}}}}

@Composable fun LibraryPage(isDownload:Boolean,showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current
 var songs by remember{mutableStateOf<List<Song>>(
  (if(isDownload)Store.downloadsCached() else Store.favCached())?:emptyList())}
 LaunchedEffect(Unit){songs=withContext(Dispatchers.IO){
  if(isDownload)Store.scanDownloads(ctx) else Store.fav(ctx)}}
 var query by remember{mutableStateOf("")}
 var searchFocus by remember{mutableStateOf(false)}
 val libKeyboard=LocalSoftwareKeyboardController.current;val libFocus=androidx.compose.ui.platform.LocalFocusManager.current
 val listState=rememberLazyListState()
 LaunchedEffect(Unit){runCatching{listState.scrollToItem(0)}}
 val searching=searchFocus||query.isNotEmpty()
 LaunchedEffect(searching,query){if(searching)runCatching{listState.scrollToItem(0)}}
 var batch by remember{mutableStateOf(false)};var confirmBatch by remember{mutableStateOf(false)}
 val shown=remember(songs,query){songs.filter{query.isBlank()||it.name.contains(query,true)||it.singer.contains(query,true)}}
 @Composable fun SearchField(){
  TextField(value=query,onValueChange={query=it},
   modifier=Modifier.padding(horizontal=6.dp).fillMaxWidth().height(64.dp)
    .onFocusChanged{searchFocus=it.isFocused},
   keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
   keyboardActions=KeyboardActions(onSearch={libKeyboard?.hide();if(query.isBlank())libFocus.clearFocus()}), // 空字搜索键失焦回大卡默认态
   placeholder={Text(if(isDownload)"搜索下载的音乐" else "搜索收藏的音乐",color=Color.Gray)},singleLine=true,
   trailingIcon={if(query.isNotEmpty())Text("✕",color=Color.Gray,fontSize=18.sp,
    modifier=Modifier.clickable{query="";libFocus.clearFocus()}.padding(8.dp))},
   shape=RoundedCornerShape(12.dp),colors=TextFieldDefaults.colors(focusedContainerColor=Color(0xFF1B123D),unfocusedContainerColor=Color(0xFF1B123D),focusedTextColor=Color.White,unfocusedTextColor=Color.White,
    focusedIndicatorColor=Pink,unfocusedIndicatorColor=Color.Transparent))}
 Column{
  // SearchField固定slot:只隐藏大卡/加状态栏inset,搜索框节点不重建,首点焦点键盘不丢
  if(searching)Spacer(Modifier.statusBarsPadding()) else Spacer(Modifier.height(0.dp))
  BoxWithConstraints(Modifier.fillMaxWidth()){
   val u=maxWidth.value/1076f
   Box(Modifier.fillMaxWidth().height(if(searching)0.dp else (792f*u).dp)){
    if(!searching){
     AsyncResImage(if(isDownload)R.drawable.down_top else R.drawable.fav_top,
      Modifier.fillMaxSize(),ContentScale.FillBounds) // 两页同高且不裁图
     Text("${songs.size} 首",color=Color(0xFFF0B4FF),fontSize=(46*u).sp,
      modifier=Modifier.offset(x=(62*u).dp,y=(420*u).dp))
     if(isDownload)Box(Modifier.align(Alignment.TopEnd)
      .offset(x=(-6*u).dp,y=(34*u).dp).size((120*u).dp).clickable{batch=!batch})}}}
  if(!searching)Spacer(Modifier.height(8.dp));SearchField();Spacer(Modifier.height(8.dp)) // 搜索态搜索框贴状态栏下零间隙,两页同距;默认大卡贴顶后8dp同距
  if(batch&&isDownload)Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Button(onClick={confirmBatch=true}){Text("批量删除全部")}
   OutlinedButton(onClick={batch=false}){Text("取消")}}
  if(confirmBatch)AlertDialog(onDismissRequest={confirmBatch=false},
   containerColor=Color(0xFF1B0F45),title={Text("删除全部下载？",color=Color.White)},
   text={Text("将删除全部 ${songs.size} 首下载歌曲，不可恢复。",color=Color(0xFFD8CCFF))},
   confirmButton={TextButton(onClick={confirmBatch=false;val all=songs;songs=emptyList();batch=false
    Thread{all.forEach{Store.deleteDownload(ctx,it)};Store.setDownloads(ctx,emptyList())}.start()
    showToast("已批量删除")}){Text("确认删除",color=Pink)}},
   dismissButton={TextButton(onClick={confirmBatch=false}){Text("取消",color=Cyan)}})
  if(shown.isEmpty())Text("暂无歌曲",color=Color.Gray,fontSize=18.sp,modifier=Modifier.padding(24.dp))
  LazyColumn(state=listState,contentPadding=PaddingValues(bottom=148.dp)){
   items(shown,key={it.key}){s->SongRow(s,trailing={
    Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
     songs=songs.filter{it.key!=s.key}
     val rest=songs;Thread{if(isDownload){Store.deleteDownload(ctx,s);Store.setDownloads(ctx,rest)}
      else Store.setFav(ctx,rest)}.start()
     showToast("已移除")}.padding(start=10.dp))}){
   Player.playListSimple(ctx,shown,shown.indexOf(s));goPlay()}}}}
}

@Composable fun PlaylistsPage(showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current
 var lists by remember{mutableStateOf<List<Playlist>>(Store.playlistsCached()?:emptyList())}
 LaunchedEffect(Unit){lists=withContext(Dispatchers.IO){Store.playlists(ctx)}}
 var openIdx by remember{mutableIntStateOf(-1)}
 var newName by remember{mutableStateOf("")}
 var showNew by remember{mutableStateOf(false)}
 if(openIdx in lists.indices){
  val pl=lists[openIdx]
  Column{Row(verticalAlignment=Alignment.CenterVertically){
    Text("‹",color=Cyan,fontSize=34.sp,modifier=Modifier.clickable{openIdx=-1}.padding(horizontal=16.dp))
    Title(pl.name,"${pl.songs.size} 首")}
   if(pl.songs.isEmpty())Text("歌单是空的，播放页点＋加入",color=Color.Gray,modifier=Modifier.padding(24.dp))
   LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){items(pl.songs){s->SongRow(s,trailing={
     Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
      pl.songs.removeAll{it.key==s.key};Store.setPlaylists(ctx,lists);lists=Store.playlists(ctx)}.padding(start=10.dp))}){
    Player.playListSimple(ctx,pl.songs,pl.songs.indexOf(s));goPlay()}}}}
  return}
 Column{
  Row(Modifier.padding(start=16.dp,end=16.dp,top=14.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){
    Text("我的歌单 ✦",color=Color.White,fontSize=27.sp,fontWeight=FontWeight.Bold)
    Text("共 ${lists.size} 个歌单 · ${lists.sumOf{it.songs.size}} 首歌曲",color=Color(0xFFB9A8FF),fontSize=13.sp)}
   Text("⌕",color=Color.White,fontSize=24.sp);Spacer(Modifier.width(16.dp));Text("⚙",color=Color.White,fontSize=20.sp)}
  Spacer(Modifier.height(12.dp))
  Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
   listOf("全部","自建","收藏","最近").forEachIndexed{i,t->
    Box(Modifier.background(if(i==0)Brush.linearGradient(listOf(Pink,Color(0xFF8A4DFF))) else Brush.linearGradient(listOf(Color(0xFF1A1440),Color(0xFF1A1440))),RoundedCornerShape(20.dp))
     .border(1.dp,if(i==0)Pink else Color.White.copy(.25f),RoundedCornerShape(20.dp)).padding(horizontal=18.dp,vertical=7.dp)){
     Text(t,color=Color.White,fontSize=14.sp,fontWeight=if(i==0)FontWeight.Bold else FontWeight.Normal)}}}
  Spacer(Modifier.height(14.dp))
  Box(Modifier.padding(horizontal=14.dp).fillMaxWidth().aspectRatio(917f/208f).clip(RoundedCornerShape(20.dp))
   .border(1.dp,Pink.copy(.6f),RoundedCornerShape(20.dp)).clickable{showNew=true}){
   Image(painterResource(R.drawable.playlist_new),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)}
  Spacer(Modifier.height(10.dp))
  LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){itemsIndexed(lists){i,pl->
   Row(Modifier.padding(horizontal=16.dp,vertical=6.dp).fillMaxWidth().background(Card,RoundedCornerShape(24.dp)).clickable{openIdx=i}.padding(18.dp),
    verticalAlignment=Alignment.CenterVertically){
    Text("♪",color=Cyan,fontSize=30.sp);Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)){Text(pl.name,color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
     Text("${pl.songs.size} 首",color=Color.LightGray,fontSize=14.sp)}
    Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
     lists=lists.filterIndexed{idx,_->idx!=i};Store.setPlaylists(ctx,lists);showToast("歌单已删除")})}}}}
 if(showNew)androidx.compose.ui.window.Dialog(onDismissRequest={showNew=false}){
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF160B38))
   .border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp)).padding(20.dp)){
   Text("新建歌单",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(14.dp))
   TextField(value=newName,onValueChange={newName=it},placeholder={Text("歌单名",color=Color.Gray)},
    colors=TextFieldDefaults.colors(focusedContainerColor=Color.White.copy(.06f),unfocusedContainerColor=Color.White.copy(.06f),
     focusedTextColor=Color.White,unfocusedTextColor=Color.White,focusedIndicatorColor=Cyan,unfocusedIndicatorColor=Color.Transparent),
    modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)))
   Spacer(Modifier.height(18.dp))
   Row(Modifier.align(Alignment.End)){
    Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Color.Gray,RoundedCornerShape(50))
     .clickable{showNew=false}.padding(horizontal=20.dp,vertical=8.dp)){Text("取消",color=Color.LightGray,fontSize=15.sp)}
    Spacer(Modifier.width(10.dp))
    Box(Modifier.clip(RoundedCornerShape(50)).background(Pink.copy(.85f)).clickable{
     if(newName.isNotBlank()){lists=lists+Playlist(newName.trim(),mutableListOf())
      Store.setPlaylists(ctx,lists);newName="";showNew=false}}.padding(horizontal=22.dp,vertical=8.dp)){
     Text("创建",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}}}}
}

@Composable fun SourcesPage(showToast:(String)->Unit){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 var sources by remember{mutableStateOf<List<LxSource>>(emptyList())}
 LaunchedEffect(Unit){sources=withContext(Dispatchers.IO){LxEngine.heal(ctx)}
  repeat(15){delay(2000);val fresh=withContext(Dispatchers.IO){LxEngine.sources(ctx)}
   if(fresh.size!=sources.size)sources=fresh}} // 内置补装完成自动刷新,不用退出重进 // 进入自愈,不变空
 var url by remember{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var testResults by remember{mutableStateOf<Map<String,String>>(emptyMap())}
 // 同名导入弹窗(覆盖/共存/取消):pending=脚本+来源+地址+同名已有数
 var pendingImport by remember{mutableStateOf<List<String>?>(null)}
 fun doImport(script:String,origin:String,srcUrl:String,overwrite:Boolean){
  busy=true;scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{
    LxEngine.importScript(ctx,script,origin,url=srcUrl,overwrite=overwrite)}}
   sources=withContext(Dispatchers.IO){LxEngine.sources(ctx)};busy=false
   showToast(r.fold({"已导入 ${it.name}"},{"导入失败：${it.message}"}))}}
 fun offerImport(script:String,origin:String,srcUrl:String){
  scope.launch{val (name,existing)=withContext(Dispatchers.IO){
   runCatching{LxEngine.peekImport(ctx,script)}.getOrDefault("" to emptyList())}
   if(existing.isEmpty())doImport(script,origin,srcUrl,false)
   else pendingImport=listOf(script,origin,srcUrl,name,existing.size.toString())}}
 var testing by remember{mutableStateOf<Set<String>>(emptySet())}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri?->
  if(uri!=null){busy=true;scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{
    // 有上限读：选错大文件旧版 readText 全文进内存 OOM 闪退
    val bytes=ctx.contentResolver.openInputStream(uri)?.use{ins->
     val out=java.io.ByteArrayOutputStream();val buf=ByteArray(65536)
     while(true){val n=ins.read(buf);if(n<0)break;out.write(buf,0,n)
      require(out.size()<=2_000_000){"音源脚本过大（超过2MB）"}};out.toByteArray()}?:ByteArray(0)
    String(bytes,Charsets.UTF_8)}}
   busy=false
   r.fold({offerImport(it,"本地","")},{showToast("导入失败：${it.message}")})}}}
 Column{
  Row(Modifier.padding(start=20.dp,end=16.dp,top=14.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){
    Text("音源导入管理",color=Color.White,fontSize=27.sp,fontWeight=FontWeight.Bold)
    Text("落雪音源 · 在线 / 本地",color=Color(0xFFB9A8FF),fontSize=13.sp)}
   // 标题右更新图标(15号样式):手动更新电台+JS源,不自动更新
   Image(painterResource(R.drawable.update_icon),null,
    Modifier.size(44.dp).clip(CircleShape).clickable(enabled=!busy){busy=true;scope.launch{
     val r=withContext(Dispatchers.IO){runCatching{LxEngine.updateSources(ctx)}}
     sources=withContext(Dispatchers.IO){LxEngine.sources(ctx)};busy=false
     showToast(r.fold({it},{"更新失败：${it.message}"}))}},
    contentScale=ContentScale.Crop)}
  Text(LxEngine.status,color=Cyan,modifier=Modifier.padding(horizontal=20.dp))
  Spacer(Modifier.height(12.dp))
  TextField(value=url,onValueChange={url=it},modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth(),
   placeholder={Text("在线导入：粘贴音源脚本链接",color=Color.Gray)},singleLine=true,
   shape=RoundedCornerShape(12.dp),colors=TextFieldDefaults.colors(focusedContainerColor=Color(0xFF1B123D),unfocusedContainerColor=Color(0xFF1B123D),focusedTextColor=Color.White,unfocusedTextColor=Color.White,
    focusedIndicatorColor=Pink,unfocusedIndicatorColor=Color.Transparent))
  // 三按钮按屏宽等分:默认Button左右内边距24dp*2吃掉窄屏文字区(真机漏字:
  // 本地导/全面测),改小内边距+15sp不换行,320dp宽每钮89dp也完整显示四字
  Row(Modifier.padding(16.dp).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
   val btnPad=PaddingValues(horizontal=2.dp,vertical=10.dp)
   Button(modifier=Modifier.weight(1f),contentPadding=btnPad,enabled=!busy&&url.isNotBlank(),onClick={busy=true;scope.launch{
    val u=url.trim()
    val r=withContext(Dispatchers.IO){runCatching{LxEngine.fetchScript(u)}}
    busy=false
    r.fold({offerImport(it,"在线",u)},{showToast("导入失败：${it.message}")})}}){Text("在线导入",maxLines=1,softWrap=false,fontSize=15.sp)}
   Button(modifier=Modifier.weight(1f),contentPadding=btnPad,enabled=!busy,onClick={picker.launch(arrayOf("*/*"))}){Text("本地导入",maxLines=1,softWrap=false,fontSize=15.sp)}
   Button(modifier=Modifier.weight(1f),contentPadding=btnPad,enabled=!busy&&testing.isEmpty()&&sources.isNotEmpty(),onClick={scope.launch{
    for(src in sources){testing=testing+src.file
     val r=withContext(Dispatchers.IO){LxEngine.testSource(ctx,src)}
     testResults=testResults+(src.file to r);testing=testing-src.file}
    showToast("全面测速完成") }}){Text("全面测速",maxLines=1,softWrap=false,fontSize=15.sp)}}
  if(busy)Text("处理中…",color=Cyan,modifier=Modifier.padding(horizontal=20.dp))
  if(sources.isEmpty()&&!busy)Text("暂无音源，点右上更新图标手动更新，或在线/本地导入",
   color=Color.Gray,fontSize=15.sp,modifier=Modifier.padding(20.dp))
  LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){items(sources){s->
   Row(Modifier.padding(horizontal=16.dp,vertical=6.dp).fillMaxWidth().background(Card,RoundedCornerShape(24.dp)).padding(18.dp),
    verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){Text(s.name,color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
     Text("${s.author} ${s.version}",color=Color.LightGray,fontSize=14.sp)
     val tr=testResults[s.file]
     if(s.file in testing)Text("测试中…(最长20秒)",color=Cyan,fontSize=13.sp)
     else if(tr!=null)Text(tr,color=if(tr.startsWith("可用"))Color(0xFF7CE38B) else Color(0xFFFF8A8A),fontSize=13.sp)}
    Text("测试",color=Cyan,fontSize=15.sp,modifier=Modifier.clickable(enabled=s.file !in testing){
     scope.launch{testing=testing+s.file
      val r=withContext(Dispatchers.IO){LxEngine.testSource(ctx,s)}
      testResults=testResults+(s.file to r);testing=testing-s.file}}.padding(horizontal=8.dp))
    Switch(checked=s.enabled,onCheckedChange={v->scope.launch{
     sources=withContext(Dispatchers.IO){s.enabled=v;LxEngine.saveSources(ctx,sources);LxEngine.sources(ctx)}}})
    Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
     scope.launch{sources=withContext(Dispatchers.IO){LxEngine.delete(ctx,s);LxEngine.sources(ctx)}
      showToast("音源已删除")}}.padding(start=8.dp))}}}
 }
 val pending=pendingImport
 if(pending!=null)androidx.compose.ui.window.Dialog(
  onDismissRequest={pendingImport=null}){
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
   .background(Color(0xFF160B38)).border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp))
   .padding(20.dp)){
   Text("同名音源已存在",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(10.dp))
   Text("「${pending[3]}」已有 ${pending[4]} 条。覆盖将删除同名旧源只留新导入；共存将两条都保留，手动导入排前优先。",
    color=Color.LightGray,fontSize=15.sp)
   Spacer(Modifier.height(18.dp))
   Row(Modifier.align(Alignment.End),horizontalArrangement=Arrangement.spacedBy(10.dp)){
    Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Color.Gray,RoundedCornerShape(50))
     .clickable{pendingImport=null}.padding(horizontal=18.dp,vertical=8.dp)){
     Text("取消",color=Color.LightGray,fontSize=15.sp)}
    Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Cyan,RoundedCornerShape(50))
     .clickable{pendingImport=null;doImport(pending[0],pending[1],pending[2],false)}
     .padding(horizontal=18.dp,vertical=8.dp)){
     Text("共存",color=Cyan,fontSize=15.sp,fontWeight=FontWeight.Bold)}
    Box(Modifier.clip(RoundedCornerShape(50)).background(Pink.copy(.85f))
     .clickable{pendingImport=null;doImport(pending[0],pending[1],pending[2],true)}
     .padding(horizontal=18.dp,vertical=8.dp)){
     Text("覆盖",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}}}}
}

@Composable fun MinePage(openPlaylists:()->Unit,openSources:()->Unit,openFav:()->Unit,openDownload:()->Unit,showToast:(String)->Unit){
 val ctx=LocalContext.current
 val sw=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
 val u=sw/393f
 fun px(v:Int)=(v*u).dp
 fun fs(v:Float)=(v*u).sp
 var quality by remember{mutableStateOf(Store.getStr(ctx,"quality","320k"))}
 var mineStats by remember{mutableStateOf(listOf(
  (Store.favCached()?.size?:0) to "收藏歌曲",(Store.downloadsCached()?.size?:0) to "下载歌曲",
  (Store.playlistsCached()?.size?:0) to "我的歌单"))}
 LaunchedEffect(Unit){mineStats=withContext(Dispatchers.IO){listOf(
  Store.fav(ctx).size to "收藏歌曲",Store.downloads(ctx).size to "下载歌曲",
  Store.playlists(ctx).size to "我的歌单")}}
 // 下载设置
 var dlDir by remember{mutableStateOf(Store.downloadDirLabel(ctx))}
 val dlScope=rememberCoroutineScope()
 val dirPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri:Uri?->
  if(uri==null)showToast("未选择文件夹")
  else{val err=Store.saveDownloadDir(ctx,uri)
   if(err!=null)showToast(err)
   else dlScope.launch{val r=withContext(Dispatchers.IO){runCatching{Store.ensureDownloadDir(ctx)}}
    dlDir=Store.downloadDirLabel(ctx)
    showToast(r.fold({"已授权，Wmusic 文件夹已自动建好，下载都放那里"},
     {it.message?.takeIf{m->m.any{ch->ch in '\u4e00'..'\u9fff'}}?:"无法创建 Wmusic 文件夹，请换一个文件夹重试"}))}}}
 var showGuide by remember{mutableStateOf(false)}
 fun openDownloadSetting(){
  // 点击没生效修复:启动选择器失败兜底引导弹窗,不静默吞
  if(Store.hasDownloadDir(ctx)){
   runCatching{dirPicker.launch(Store.downloadDirInitialUri(ctx))}
    .onFailure{runCatching{dirPicker.launch(null)}.onFailure{showGuide=true}}
  }else showGuide=true}
 // AI大脑
 var brainBusy by remember{mutableStateOf(false)}
 var brainInfo by remember{mutableStateOf("")}
 var brainDialog by remember{mutableStateOf("")} // backup/restore/clean
 val scope=rememberCoroutineScope()
 LaunchedEffect(Unit){brainInfo=withContext(Dispatchers.IO){
  "收藏 ${Brain.fav(ctx).size} 首 · 听过 ${Brain.stats(ctx).size} 首 · 分类习惯已记录"}}
 fun readBackup(uri:Uri):String=ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use{r->
  val sb=StringBuilder();val buf=CharArray(16384)
  while(true){val n=r.read(buf);if(n<0)break;sb.append(buf,0,n)
   require(sb.length<=10_000_000){"备份文件过大"}};sb.toString()}?:error("无法读取备份文件")
 fun writeBackup(uri:Uri,text:String){
  val out=ctx.contentResolver.openOutputStream(uri)?:error("无法写入备份文件")
  out.use{it.write(text.toByteArray(Charsets.UTF_8))}}
 var restoreText by remember{mutableStateOf("")}
 var restoreName by remember{mutableStateOf("")}
 var restoreAt by remember{mutableLongStateOf(0L)}
 var restoreCounts by remember{mutableStateOf<Map<String,Int>>(emptyMap())}
 var restoreConfirm by remember{mutableStateOf(false)}
 val brainExporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri:Uri?->
  if(uri!=null){brainBusy=true;scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{writeBackup(uri,Brain.export(ctx))}}
   brainBusy=false;showToast(r.fold({"AI大脑备份完成（收藏+记忆+分类习惯+歌单）"},{"备份失败：${it.message}"}))}}}
 val brainImporter=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri?->
  if(uri!=null){brainBusy=true;scope.launch{
   // 定稿还原流程:先选文件预览计数,不直接导入;确认+再次确认后才覆盖
   val r=withContext(Dispatchers.IO){runCatching{
    val text=readBackup(uri);val (at,counts)=Brain.preview(text);Triple(text,at,counts)}}
   brainBusy=false
   r.onSuccess{(text,at,counts)->restoreText=text;restoreAt=at;restoreCounts=counts
    restoreName=uri.lastPathSegment?.substringAfterLast('/')?:"备份文件"}
    .onFailure{showToast("无法读取备份：${it.message}")}}}}
 // ---- AI大脑三弹窗(0.3.313按定稿图:三窗同深紫背景同高亮,真实大脑小图+真实计数)----
 var brainCounts by remember{mutableStateOf<Map<String,Int>>(emptyMap())}
 LaunchedEffect(brainDialog){if(brainDialog.isNotEmpty())
  brainCounts=withContext(Dispatchers.IO){Brain.brainCounts(ctx)}}
 fun fmtCount(n:Int)="%,d".format(n)
 @Composable fun BrainShell(title:String,sub:String,content:@Composable ()->Unit){
  androidx.compose.ui.window.Dialog(onDismissRequest={brainDialog="";restoreConfirm=false},
   properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
   Column(Modifier.fillMaxWidth(0.92f).verticalScroll(rememberScrollState())
    .clip(RoundedCornerShape(28.dp))
    .background(Brush.verticalGradient(listOf(Color(0xFF1D1145),Color(0xFF140A33))))
    .border(1.dp,Color(0xFF8A6DFF).copy(.55f),RoundedCornerShape(28.dp))
    .padding(horizontal=22.dp,vertical=26.dp)){
    Row(Modifier.align(Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically){
     Image(painterResource(R.drawable.brain_real),null,
      Modifier.size(width=40.dp,height=31.dp),contentScale=ContentScale.Fit)
     Spacer(Modifier.width(12.dp))
     Text(title,color=Color.White,fontSize=25.sp,fontWeight=FontWeight.Bold)}
    Spacer(Modifier.height(8.dp))
    Text(sub,color=Color(0xFFB9A8FF),fontSize=15.sp,
     modifier=Modifier.align(Alignment.CenterHorizontally))
    Spacer(Modifier.height(20.dp));content()}}}
 @Composable fun BrainRow(label:String,value:String,highlight:Boolean){
  Row(Modifier.fillMaxWidth()
   .then(if(highlight)Modifier.background(Color(0xFF35206E),RoundedCornerShape(16.dp)) else Modifier)
   .padding(horizontal=18.dp,vertical=15.dp),verticalAlignment=Alignment.CenterVertically){
   Text(label,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold,
    modifier=Modifier.weight(1f))
   Text(value,color=Color(0xFFFFB3E2),fontSize=17.sp)}}
 @Composable fun BrainButtons(left:String,right:String,onLeft:()->Unit,onRight:()->Unit){
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
   Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
    .background(Color(0xFF2A1B52))
    .border(1.dp,Color(0xFF8A6DFF).copy(.6f),RoundedCornerShape(18.dp))
    .clickable{onLeft()}.padding(vertical=17.dp),contentAlignment=Alignment.Center){
    Text(left,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold,maxLines=1)}
   Box(Modifier.weight(1.25f).clip(RoundedCornerShape(18.dp))
    .background(Brush.linearGradient(listOf(Color(0xFFFF5FC8),Color(0xFF35C4FF))))
    .clickable{onRight()}.padding(vertical=17.dp),contentAlignment=Alignment.Center){
    Text(right,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold,maxLines=1)}}}
 @Composable fun BrainFooter(text:String){
  Spacer(Modifier.height(16.dp))
  Text(text,color=Color(0xFF9A8ACD),fontSize=13.5.sp,textAlign=TextAlign.Center,
   modifier=Modifier.fillMaxWidth())}
 fun brainRows(c:Map<String,Int>)=listOf(
  "收藏夹" to "${fmtCount(c["fav"]?:0)} 首",
  "听歌记忆" to "${fmtCount(c["memory"]?:0)} 条",
  "歌单" to "${fmtCount(c["playlists"]?:0)} 个 · ${fmtCount(c["playlistSongs"]?:0)} 首",
  "分类习惯" to "${fmtCount(c["habit"]?:0)} 类",
  "听过历史" to "${fmtCount(c["history"]?:0)} 首",
  "反馈记录" to "不喜欢 / 减少 · ${fmtCount(c["feedback"]?:0)} 条")
 if(brainDialog=="backup")BrainShell("音乐AI大脑 · 备份","将以下数据一起备份为一个文件"){
  brainRows(brainCounts).forEachIndexed{i,(label,value)->BrainRow(label,value,i%2==0)}
  Spacer(Modifier.height(18.dp))
  Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
   .border(1.dp,Color(0xFF8A6DFF).copy(.65f),RoundedCornerShape(18.dp))
   .clickable{brainExporter.launch("AI大脑备份_"+
    java.text.SimpleDateFormat("yyyyMMdd").format(java.util.Date())+".wmusic")}
   .padding(horizontal=18.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){
    Text("保存到文件夹",color=Color(0xFFB9A8FF),fontSize=14.sp)
    Text("Wmusic / AI大脑备份",color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)}
   Text("选择 ›",color=Color(0xFFFF8AD4),fontSize=17.sp,fontWeight=FontWeight.Bold)}
  Spacer(Modifier.height(20.dp))
  BrainButtons("取消","开始备份",{brainDialog=""}){
   brainExporter.launch("AI大脑备份_"+
    java.text.SimpleDateFormat("yyyyMMdd").format(java.util.Date())+".wmusic")}
  BrainFooter("备份文件只保存在你选择的位置")}
 if(brainDialog=="restore")BrainShell("音乐AI大脑 · 还原","从备份文件恢复全部数据"){
  Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
   .border(1.dp,Color(0xFF8A6DFF).copy(.65f),RoundedCornerShape(18.dp))
   .clickable{brainImporter.launch(arrayOf("*/*"))}
   .padding(horizontal=18.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){
    Text("备份文件",color=Color(0xFFB9A8FF),fontSize=14.sp)
    Text(restoreName.ifEmpty{"尚未选择备份文件"},color=Color.White,
     fontSize=17.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)}
   Text("选择 ›",color=Color(0xFFFF8AD4),fontSize=17.sp,fontWeight=FontWeight.Bold)}
  Spacer(Modifier.height(18.dp))
  Column(Modifier.fillMaxWidth().background(Color(0xFF35206E),RoundedCornerShape(18.dp))
   .padding(horizontal=6.dp,vertical=8.dp)){
   val atText=if(restoreAt>0)java.text.SimpleDateFormat("yyyy-MM-dd HH:mm")
    .format(java.util.Date(restoreAt)) else "—"
   listOf("备份时间" to atText,
    "收藏夹" to "${fmtCount(restoreCounts["fav"]?:0)} 首",
    "听歌记忆" to "${fmtCount(restoreCounts["memory"]?:0)} 条",
    "歌单 / 历史" to "${fmtCount(restoreCounts["playlists"]?:0)} 个 · ${fmtCount(restoreCounts["history"]?:0)} 首"
   ).forEach{(label,value)->
    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=13.dp),
     verticalAlignment=Alignment.CenterVertically){
     Text(label,color=Color(0xFFB9A8FF),fontSize=17.sp,modifier=Modifier.weight(1f))
     Text(value,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)}}}
  Spacer(Modifier.height(18.dp))
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
   .background(Color(0xFF3D1030))
   .border(1.dp,Color(0xFFFF5FC8).copy(.7f),RoundedCornerShape(18.dp))
   .padding(horizontal=18.dp,vertical=16.dp)){
   Text("！还原将覆盖当前数据",color=Color(0xFFFFB3E2),fontSize=19.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(6.dp))
   Text("现有收藏、记忆与反馈会被备份内容替换，此操作不可撤销。",
    color=Color(0xFFF2D7EA),fontSize=15.sp,lineHeight=22.sp)}
  Spacer(Modifier.height(20.dp))
  if(!restoreConfirm)BrainButtons("取消","确认还原",{brainDialog=""}){
   if(restoreText.isEmpty())showToast("请先选择备份文件") else restoreConfirm=true}
  else BrainButtons("返回","再次确认还原",{restoreConfirm=false}){
   val text=restoreText;brainDialog="";restoreConfirm=false;brainBusy=true
   scope.launch{val r=withContext(Dispatchers.IO){runCatching{Brain.import(ctx,text)}}
    brainBusy=false;restoreText="";restoreName="";restoreCounts=emptyMap();restoreAt=0L
    brainInfo=withContext(Dispatchers.IO){
     "收藏 ${Brain.fav(ctx).size} 首 · 听过 ${Brain.stats(ctx).size} 首 · 分类习惯已记录"}
    showToast(r.fold({it},{"还原失败：${it.message}"}))}}
  BrainFooter("点击「确认还原」后将再次确认")}
 if(brainDialog=="clean"){
  var checked by remember{mutableStateOf(setOf("memory","history","feedback"))}
  var confirmAll by remember{mutableStateOf<Boolean?>(null)} // null未确认 false清勾选 true总清
  val keys=listOf("fav","memory","playlists","habit","history","feedback")
  BrainShell("音乐AI大脑 · 清理","勾选要清理的数据"){
   brainRows(brainCounts).forEachIndexed{i,(label,value)->val key=keys[i];val sel=key in checked
    Row(Modifier.fillMaxWidth()
     .then(if(sel)Modifier.background(Color(0xFF35206E),RoundedCornerShape(16.dp)) else Modifier)
     .clickable{checked=if(sel)checked-key else checked+key}
     .padding(horizontal=18.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically){
     Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp))
      .background(if(sel)Color(0xFFFF5FC8) else Color.Transparent)
      .border(1.5.dp,if(sel)Color(0xFFFF5FC8) else Color(0xFFB9A8FF),RoundedCornerShape(7.dp)),
      contentAlignment=Alignment.Center){
      if(sel)Text("✓",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold)}
     Spacer(Modifier.width(16.dp))
     Text(label,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold,
      modifier=Modifier.weight(1f))
     Text(value,color=Color(0xFFFFB3E2),fontSize=16.sp)}}
   Spacer(Modifier.height(18.dp))
   Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
    .background(Color(0xFF3D1030))
    .border(1.dp,Color(0xFFFF5FC8).copy(.7f),RoundedCornerShape(18.dp))
    .padding(horizontal=18.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){
     Text("！清理后不可撤销",color=Color(0xFFFFB3E2),fontSize=19.sp,fontWeight=FontWeight.Bold)
     Spacer(Modifier.height(6.dp))
     Text("点击清理后将再次确认。建议先备份，再回来清理，以免误删收藏与记忆。",
      color=Color(0xFFF2D7EA),fontSize=14.5.sp,lineHeight=21.sp)}
    Spacer(Modifier.width(10.dp))
    Box(Modifier.clip(RoundedCornerShape(50))
     .border(1.dp,Color(0xFFFFB3E2),RoundedCornerShape(50))
     .clickable{brainDialog="backup"}.padding(horizontal=14.dp,vertical=8.dp)){
     Text("先去备份 ›",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1)}}
   Spacer(Modifier.height(20.dp))
   if(confirmAll==null)BrainButtons("清理已勾选（${checked.size}项）","一键总清",
    {if(checked.isNotEmpty())confirmAll=false}){confirmAll=true}
   else BrainButtons("返回",if(confirmAll==true)"确认总清全部6项" else "确认清理${checked.size}项",
    {confirmAll=null}){
    val sel=if(confirmAll==true)keys.toSet() else checked
    brainDialog="";confirmAll=null;scope.launch{
     val n=withContext(Dispatchers.IO){Brain.clean(ctx,sel)}
     brainInfo=withContext(Dispatchers.IO){
      "收藏 ${Brain.fav(ctx).size} 首 · 听过 ${Brain.stats(ctx).size} 首 · 分类习惯已记录"}
     showToast("已清理 $n 条")}}
   BrainFooter("一键总清将清理以上全部 6 项，同样需二次确认")}}
 if(showGuide)androidx.compose.ui.window.Dialog(onDismissRequest={showGuide=false}){
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
   .background(Brush.verticalGradient(listOf(Color(0xFF2A1160),Color(0xFF12082B))))
   .border(1.dp,Pink.copy(.55f),RoundedCornerShape(24.dp)).padding(22.dp)){
   Text("选择下载文件夹",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(12.dp))
   Text("只需选一次：点“去选择”后已定位到 Music 文件夹，直接点“使用此文件夹”授权，App 自动在里面创建 Wmusic 文件夹并持久记住，以后下载都放那里，不再弹窗。也可以改选其他普通文件夹，同样自动建 Wmusic。",
    color=Color(0xFFD8E6F2),fontSize=15.sp,lineHeight=22.sp)
   Spacer(Modifier.height(18.dp))
   Row(Modifier.align(Alignment.End)){
    Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Color.Gray,RoundedCornerShape(50))
     .clickable{showGuide=false}.padding(horizontal=20.dp,vertical=8.dp)){
     Text("取消",color=Color.LightGray,fontSize=15.sp)}
    Spacer(Modifier.width(10.dp))
    Box(Modifier.clip(RoundedCornerShape(50)).background(Brush.linearGradient(listOf(Pink,Cyan)))
     .clickable{showGuide=false
      runCatching{dirPicker.launch(Store.downloadDirInitialUri(ctx))}
       .onFailure{runCatching{dirPicker.launch(null)}
        .onFailure{showToast("无法打开文件夹选择器")}}}
     .padding(horizontal=22.dp,vertical=8.dp)){
     Text("去选择",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}}}}
 LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){
  item{
   // 定稿:标题留状态栏空间(根布局statusBarsPadding),右上星光齿轮
   Row(Modifier.padding(start=px(14),end=px(14),top=px(14)),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){
     Text("我的",fontSize=fs(36f),fontWeight=FontWeight.Bold,
      style=TextStyle(brush=Brush.linearGradient(listOf(Cyan,Pink))))
     Text("MY MUSIC · 音乐让生活更动听",color=Color(0xFFD8CCFF),fontSize=fs(13.5f))}
    Image(painterResource(R.drawable.mine_icon_settings),null,
     Modifier.size(px(52)).clip(CircleShape).clickable{showToast("设置：音质/下载/音源在本页下方")},
     contentScale=ContentScale.Crop)}
   Spacer(Modifier.height(px(14)))
   // 定稿方框:流星高清背景+紫光头像+我是歌神+皇冠铂金8平齐+三数字在框内
   Box(Modifier.padding(horizontal=px(14)).fillMaxWidth().height(px(185)) // 定稿卡高约屏宽47%
    .clip(RoundedCornerShape(px(22)))
    .border(1.dp,Brush.linearGradient(listOf(Cyan.copy(.7f),Pink.copy(.8f))),RoundedCornerShape(px(22)))){
    Image(painterResource(R.drawable.mine_card_bg),null,Modifier.fillMaxSize(),
     contentScale=ContentScale.FillBounds) // 不裁流星构图
    Row(Modifier.padding(start=px(18),top=px(14)),verticalAlignment=Alignment.CenterVertically){
     Image(painterResource(R.drawable.mine_avatar),null,Modifier.size(px(84)), // 定稿头像约屏宽21%
      contentScale=ContentScale.Fit)
     Spacer(Modifier.width(px(14)))
     Column{
      Text("我是歌神",color=Color.White,fontSize=fs(25f),fontWeight=FontWeight.Bold)
      Row(verticalAlignment=Alignment.Bottom){
       CrownDiamondIcon(Color(0xFFE8E4F5),Modifier.size(width=px(24),height=px(18))) // 铂金皇冠
       Spacer(Modifier.width(px(4)))
       Text("88888888",color=Color(0xFFF2EEFF),fontSize=fs(17f),fontWeight=FontWeight.Bold)}}}
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
     .padding(horizontal=px(10),vertical=px(16))){
     mineStats.forEachIndexed{i,(n,t)->
      if(i>0)Box(Modifier.width(1.dp).height(px(38)).background(Color.White.copy(.25f)))
      Column(Modifier.weight(1f).clickable{when(i){0->openFav();1->openDownload();else->openPlaylists()}},
       horizontalAlignment=Alignment.CenterHorizontally){
       Text("$n",color=Color.White,fontSize=fs(23f),fontWeight=FontWeight.Bold)
       Text(t,color=Color(0xFFE6DEFF),fontSize=fs(13.5f))}}}}
   Spacer(Modifier.height(px(14)))}
  item{MineRow("音源导入管理","在线 / 本地",R.drawable.mine_icon_source,u){openSources()}}
  item{Column(Modifier.padding(horizontal=px(14),vertical=px(6)).fillMaxWidth()
    .background(Color(0xCC171233),RoundedCornerShape(px(24)))
    .border(1.dp,Color.White.copy(.12f),RoundedCornerShape(px(24)))
    .padding(horizontal=px(18),vertical=px(16))){
   Text("播放设置 · 音质",color=Color.White,fontSize=fs(20f),fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(px(12)))
   // 定稿轨道框:一条深紫轨道,选中框内嵌上下留边+细淡紫边+底部小青光
   Row(Modifier.fillMaxWidth().background(Color(0xFF2A1B52),RoundedCornerShape(px(16)))
    .padding(horizontal=px(6),vertical=px(6)),
    verticalAlignment=Alignment.CenterVertically){
    listOf("128k","320k","flac","Atmos","Master").forEach{q->val sel=quality==q
     Box(Modifier.weight(1f).then(if(sel)Modifier.background(Color(0xFF4A2E86),RoundedCornerShape(px(12)))
       .border(1.dp,Color(0xFFC9A8FF),RoundedCornerShape(px(12))) else Modifier)
      .clickable{quality=q;Store.putStr(ctx,"quality",q);showToast("音质 $q")}
      .padding(vertical=px(10)),contentAlignment=Alignment.Center){
      Column(horizontalAlignment=Alignment.CenterHorizontally){
       Text(q,color=if(sel)Color.White else Color(0xFFCFC4F5),fontSize=fs(15.5f),
        fontWeight=if(sel)FontWeight.Bold else FontWeight.Normal,maxLines=1)
       Box(Modifier.width(px(22)).height(2.dp)
        .background(if(sel)Cyan else Color.Transparent,RoundedCornerShape(1.dp)))}}}}}}
  item{MineRow("下载设置",dlDir,R.drawable.mine_icon_download,u){openDownloadSetting()}}
  item{MineRow("皮肤切换","星光（金色国风/简约星河后续）",R.drawable.mine_icon_skin,u){showToast("皮肤：星光（当前）· 金色国风/简约星河后续开放")}}
  item{
   Column(Modifier.padding(start=px(14),end=px(14),top=px(14))){
    Row(verticalAlignment=Alignment.CenterVertically){
     Image(painterResource(R.drawable.brain_real),null,Modifier.size(width=px(36),height=px(28)),contentScale=ContentScale.Fit) // 定稿真实大脑小图,不用云朵图冒充
     Spacer(Modifier.width(px(8)))
     Text("音乐AI大脑",color=Color.White,fontSize=fs(21f),fontWeight=FontWeight.Bold,
      modifier=Modifier.weight(1f))
     Text("本地保存 · 不上传",color=Color(0xFFB9A8FF),fontSize=fs(12.5f))}
    Text("私有数据库记忆 · 清缓存不删 · 换机可还原",color=Color(0xFFB9A8FF),fontSize=fs(13.5f))
    if(brainInfo.isNotEmpty())Text(brainInfo,color=Cyan,fontSize=fs(13.5f))
    if(brainBusy)Text("处理中…",color=Cyan,fontSize=fs(13.5f))}}
  item{Column(Modifier.padding(horizontal=px(14),vertical=px(6)).fillMaxWidth()
    .background(Color(0xCC171233),RoundedCornerShape(px(24)))
    .border(1.dp,Color.White.copy(.12f),RoundedCornerShape(px(24)))){
   MineRow("备份","收藏、记忆、歌单一起备份",R.drawable.mine_icon_backup,u,true){brainDialog="backup"}
   Divider(color=Color.White.copy(.10f),modifier=Modifier.padding(horizontal=px(88)))
   MineRow("还原","从备份文件恢复全部数据",R.drawable.mine_icon_restore,u,true){brainDialog="restore"}
   Divider(color=Color.White.copy(.10f),modifier=Modifier.padding(horizontal=px(88)))
   MineRow("清理","清理AI大脑数据",R.drawable.mine_icon_clear,u,true){brainDialog="clean"}}}
  item{var crash by remember{mutableStateOf("")};var stage by remember{mutableStateOf("")}
   LaunchedEffect(Unit){val r=withContext(Dispatchers.IO){(runCatching{java.io.File(ctx.filesDir,"crash.log").inputStream().use{ins->
     val b=ByteArray(4000);var n=0;while(n<4000){val rr=ins.read(b,n,4000-n);if(rr<0)break;n+=rr}
     String(b,0,n,Charsets.UTF_8)}}.getOrDefault("")) to Stage.tail(ctx,1)};crash=r.first;stage=r.second}
   MineRow("关于","万律归宗 0.3.313"+if(crash.isNotEmpty())" · 有崩溃日志" else if(stage.isNotEmpty())" · $stage" else "",
    R.drawable.mine_icon_about,u){
    showToast(if(crash.isNotEmpty())crash.take(300) else "万律归宗 0.3.313\n歌词字体：OPPO Sans Fonts\n标题字体：思源宋体 Heavy（OFL）\n"+Stage.tail(ctx,6))}}
 }
}
@Composable fun MineRow(t:String,s:String,icon:Int,u:Float=1f,grouped:Boolean=false,onClick:()->Unit){
 Row(Modifier.padding(horizontal=if(grouped)0.dp else (14*u).dp,vertical=if(grouped)0.dp else (6*u).dp).fillMaxWidth()
  .then(if(grouped)Modifier else Modifier.background(Color(0xCC171233),RoundedCornerShape((24*u).dp))
  .border(1.dp,Color.White.copy(.12f),RoundedCornerShape((24*u).dp)))
  .clickable{onClick()}.padding(horizontal=(16*u).dp,vertical=(14*u).dp),
  verticalAlignment=Alignment.CenterVertically){
  Image(painterResource(icon),null,Modifier.size((58*u).dp).clip(CircleShape),
   contentScale=ContentScale.Crop)
  Spacer(Modifier.width((14*u).dp))
  Column(Modifier.weight(1f)){
   Text(t,color=Color.White,fontSize=(20*u).sp,fontWeight=FontWeight.Bold)
   Text(s,color=Color(0xFFC9B8FF),fontSize=(13.5f*u).sp)}
  Text("›",color=Color.LightGray,fontSize=(26*u).sp)}}


data class LyricLine(val timeMs:Long,val text:String)
fun parseLyric(raw:String):List<LyricLine>{
 // 兼容：[offset:±ms]、逐字 <mm:ss.xx> 标签、HTML 实体、纯文本无时间戳歌词
 val offset=Regex("""\[offset:\s*([+-]?\d+)]""").find(raw)?.groupValues?.get(1)?.toLongOrNull()?:0L
 val out=mutableListOf<LyricLine>();val plain=mutableListOf<String>()
 val re=Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")
 val wordTag=Regex("""<\d+:\d+(?:[.:]\d+)?>""")
 raw.take(2_000_000).lineSequence().take(5000).forEach{line->
  val ms=re.findAll(line).toList()
  var text=line.replace(re,"").replace(wordTag,"").trim()
  text=text.replace("&apos;","'").replace("&quot;","\"").replace("&amp;","&").replace("&lt;","<").replace("&gt;",">")
  if(text.isEmpty())return@forEach
  if(ms.isEmpty()){if(!text.startsWith("["))plain+=text;return@forEach}
  ms.take(8).forEach{m->val min=m.groupValues[1].toLongOrNull()?.coerceIn(0,100000)?:return@forEach
   val sec=m.groupValues[2].toLongOrNull()?.coerceIn(0,100000)?:return@forEach
   val frac=m.groupValues[3].padEnd(3,'0').take(3).toLongOrNull()?:0
   out+=LyricLine(maxOf(0,(min*60+sec)*1000+frac+offset),text)}}
 if(out.isNotEmpty())return out.sortedBy{it.timeMs}
 return plain.map{LyricLine(Long.MAX_VALUE,it)}}

@Composable fun CoverImage(url:String,alpha:Float=1f){
 var bmp by remember(url){mutableStateOf(coverCache[url])}
 LaunchedEffect(url){if(bmp==null&&url.isNotEmpty())repeat(2){attempt->
  bmp=withContext(Dispatchers.IO){runCatching{
   decodeCover(loadCoverBytes(url,true),512)?.also{coverCache[url]=it}}.getOrNull()}
  if(bmp!=null)return@LaunchedEffect
  if(attempt==0)delay(1200)}}
 if(bmp!=null)Image(bmp!!,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alpha=alpha)
 else Image(painterResource(R.drawable.cover_placeholder),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alpha=alpha)
}

// A极光:封面清晰,边缘彩色流光沿边框旋转流动(青→粉→紫),平滑不闪
@Composable fun AuroraCover(url:String,playing:Boolean){
 val t by rememberInfiniteTransition(label="au").animateFloat(0f,(2*PI).toFloat(),
  infiniteRepeatable(tween(if(playing)8000 else 24000,easing=LinearEasing),RepeatMode.Restart),label="t")
 Box(Modifier.fillMaxSize()){
  if(url.isNotEmpty())CoverImage(url) else CoverImage("")
  Canvas(Modifier.fillMaxSize()){
   // 特效只在封面图框内:连续细边流光(旧版90个圆点成虚线框,真机粗糙),中间不叠加
   val w=size.width;val h=size.height
   val phase=(t/(2*PI)).toFloat()
   val cols=listOf(Cyan,Color(0xFF8A5CFF),Pink,Cyan)
   val brush=Brush.linearGradient(cols,
    start=Offset(-w+2*w*phase,0f),end=Offset(2*w*phase,h))
   drawRoundRect(brush,Offset(2f,2f),androidx.compose.ui.geometry.Size(w-4f,h-4f),
    androidx.compose.ui.geometry.CornerRadius(58f,58f),
    style=androidx.compose.ui.graphics.drawscope.Stroke(7f),alpha=0.22f)
   drawRoundRect(brush,Offset(1f,1f),androidx.compose.ui.geometry.Size(w-2f,h-2f),
    androidx.compose.ui.geometry.CornerRadius(58f,58f),
    style=androidx.compose.ui.graphics.drawscope.Stroke(2.6f),alpha=0.75f)}}
}

// B星云:叠加在封面上的紫蓝星云云团缓慢漂移+星点慢闪,封面清晰
@Composable fun NebulaBg(playing:Boolean){
 val t by rememberInfiniteTransition(label="nb").animateFloat(0f,(2*PI).toFloat(),
  infiniteRepeatable(tween(if(playing)26000 else 60000,easing=LinearEasing),RepeatMode.Restart),label="t")
 Canvas(Modifier.fillMaxSize()){
  val cols=listOf(Color(0xFF5B2EE5),Color(0xFF8A3FFC),Color(0xFF243B9E),Color(0xFFB03A8C),Color(0xFF3A2E8C))
  for(i in 0 until 7){
   val cx=size.width*(0.15f+0.13f*i)+sin(t*(0.6f+i*0.13f)+i*1.7f)*size.width*0.07f
   val cy=size.height*(0.12f+0.12f*i)+cos(t*(0.5f+i*0.11f)+i*2.3f)*size.height*0.05f
   val r=size.minDimension*(0.34f+0.05f*(i%3))
   drawCircle(Brush.radialGradient(listOf(cols[i%5].copy(.34f),Color.Transparent),
    center=Offset(cx,cy),radius=r),r,Offset(cx,cy))}
  for(i in 0 until 110){
   val x=((i*137.5f)%1000)/1000f*size.width
   val y=((i*271.3f)%1000)/1000f*size.height
   val tw=0.25f+0.55f*abs(sin(t*1.5f+i*1.3f))
   drawCircle(Color.White,1.1f+(i%3)*0.8f,Offset(x,y),alpha=tw*0.8f)}}
}

// B星云叠封面:清晰封面为底,星云层叠加其上(不再整屏背景)
@Composable fun NebulaCover(url:String,playing:Boolean){
 Box(Modifier.fillMaxSize()){
  CoverImage(url)
  NebulaBg(playing)}}
// 中间波浪条:素材里是静态线(真机不动),在原位置(y约0.518H实测)叠加动态波形盖住静态线,
// 振幅由DSP实测电平(低/中/高)驱动随音乐律动;兜底无电平时播放中用伪律动保证可见,暂停收平
@Composable fun WaveBar(playing:Boolean,modifier:Modifier=Modifier){
 var phase by remember{mutableFloatStateOf(0f)}
 var amp by remember{mutableFloatStateOf(0f)}
 LaunchedEffect(playing){
  while(true){
   if(playing){
    phase+=0.16f
    val lv=(DspState.bassLevel*0.5f+DspState.midLevel*0.35f+DspState.highLevel*0.15f)
    val target=if(lv>0.02f)lv else 0.38f+0.18f*sin(phase*0.7f)
    amp+=(target-amp)*0.35f}
   else amp+=(0f-amp)*0.12f
   delay(if(playing||amp>0.002f)16 else 250)}}
 Canvas(modifier){
  val w=size.width;val h=size.height;val cy=h/2f
  // 渐隐暗带盖住素材静态波浪线,上下边缘透明不显矩形
  drawRect(Brush.verticalGradient(listOf(Color.Transparent,
   Color(0xFF08040F).copy(.92f),Color(0xFF08040F).copy(.92f),Color.Transparent),
   startY=0f,endY=h))
  val grad=Brush.horizontalGradient(listOf(Cyan,Color(0xFF8A5CFF),Pink))
  fun wavePath(ph:Float,scale:Float):Path{
   val path=Path();val steps=140
   for(i in 0..steps){
    val t=i/steps.toFloat();val x=t*w
    val env=0.30f+0.70f*sin(PI.toFloat()*t)
    val a=(2.5f+amp*h*0.42f)*scale*env
    val y=cy+sin(t*12.56f-ph)*a+sin(t*25.13f-ph*1.7f)*a*0.38f
    if(i==0)path.moveTo(x,y) else path.lineTo(x,y)}
   return path}
  // 副波(相位错开,淡) + 主波光晕 + 主波芯线
  drawPath(wavePath(phase+1.9f,0.62f),grad,alpha=0.32f,
   style=androidx.compose.ui.graphics.drawscope.Stroke(1.4f,cap=StrokeCap.Round))
  drawPath(wavePath(phase,1f),grad,alpha=0.28f,
   style=androidx.compose.ui.graphics.drawscope.Stroke(7f,cap=StrokeCap.Round))
  drawPath(wavePath(phase,1f),grad,alpha=0.95f,
   style=androidx.compose.ui.graphics.drawscope.Stroke(2.4f,cap=StrokeCap.Round))}}
// 封面音柱:Compose+WebView JS(0.3.206 viewport-fit=cover+canvas fixed 100vw/100vh)assets/viz.html loadUrl file:///android_asset/viz.html
// canvas height100%,容器aspect1000/1220封面底对齐;Spectrum旁路PCM FFT48(spectrum48)30ms桥喂入,maxStars28
@Composable fun CoverA4(playing:Boolean,songKey:String,modifier:Modifier=Modifier){
 val webRef=remember{mutableStateOf<WebView?>(null)}
 var ready by remember{mutableStateOf(false)}
 val dbgCtx=LocalContext.current
 Box(modifier){
 AndroidView(factory={ctx->
  WebView(ctx).apply{
   setBackgroundColor(AndroidColor.TRANSPARENT)
   setLayerType(View.LAYER_TYPE_HARDWARE,null)
   clipChildren=false;clipToPadding=false
   isClickable=false;isFocusable=false;isFocusableInTouchMode=false
   isVerticalScrollBarEnabled=false;isHorizontalScrollBarEnabled=false
   overScrollMode=View.OVER_SCROLL_NEVER
   setOnTouchListener{_,_->false}
   settings.javaScriptEnabled=true
   settings.allowFileAccess=true
   settings.allowContentAccess=false
   settings.allowFileAccessFromFileURLs=true // viz.html同目录加载StarAudioVisualizer.js
   settings.allowUniversalAccessFromFileURLs=false
   settings.domStorageEnabled=false
   settings.useWideViewPort=true
   settings.loadWithOverviewMode=false
   setInitialScale(100)
   addJavascriptInterface(object{
    @android.webkit.JavascriptInterface fun onReady(){ready=true}
   },"VizBridge")
   webChromeClient=object:android.webkit.WebChromeClient(){
    override fun onConsoleMessage(m:android.webkit.ConsoleMessage):Boolean{
     Stage.log(dbgCtx,"viz console ${m.message()}");return true}}
   webViewClient=object:WebViewClient(){
    override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
     return !request.url.toString().startsWith("file:///android_asset/")}
    override fun onReceivedError(view:WebView,req:WebResourceRequest,err:android.webkit.WebResourceError){
     Stage.log(dbgCtx,"viz loadErr ${err.description} ${req.url}")}
    override fun onPageFinished(view:WebView,url:String){ready=true;Stage.log(dbgCtx,"viz pageFinished $url")}}
   loadUrl("file:///android_asset/viz.html")
   webRef.value=this}},
  modifier=Modifier.fillMaxSize().zIndex(2f))
 }
 // 桥attach时机:页面ready后才喂数,30ms evaluateJavascript onNativeSpectrum
 LaunchedEffect(ready,playing){
  if(!ready)return@LaunchedEffect
  val web=webRef.value?:return@LaunchedEffect
  if(!playing){web.evaluateJavascript("if(window.viz)viz.pause();",null);return@LaunchedEffect}
  web.evaluateJavascript("if(window.viz){viz.resize();viz.resume();}",null)
  while(true){
   val spec=DspState.spectrum48;val hasData=spec.max()>0.02f
   val arr=FloatArray(48){i->
    if(hasData)spec[i].coerceIn(0f,1f) else {
     val t=i/47f
     val b=if(t<0.5f)DspState.bassLevel+(DspState.midLevel-DspState.bassLevel)*t*2f
      else DspState.midLevel+(DspState.highLevel-DspState.midLevel)*(t-0.5f)*2f
     b.coerceIn(0f,1f)}}
   val js=arr.joinToString(",","window.onNativeSpectrum&&window.onNativeSpectrum([","]);"){
    String.format(java.util.Locale.US,"%.3f",it)}
   web.evaluateJavascript(js,null)
   delay(30)}}
 LaunchedEffect(songKey,ready){
  if(ready)webRef.value?.evaluateJavascript("if(window.viz)viz.clearStars();",null)}
 DisposableEffect(Unit){onDispose{
  webRef.value?.evaluateJavascript("if(window.viz)viz.destroy();",null)
  webRef.value?.stopLoading();webRef.value?.loadUrl("about:blank")
  webRef.value?.destroy();webRef.value=null}}}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun PlayPage(showToast:(String)->Unit,goHome:()->Unit){
 // 系统返回回主页不退出(弹窗打开时弹窗先处理返回)
 BackHandler{goHome()}
 val ctx=LocalContext.current
 val song=Player.current
 var showFx by remember{mutableStateOf(false)} // 0.3.261恢复0.3.237播放页原结构:独立布尔状态,右上角加入歌单,不加反馈
 var showQueue by remember{mutableStateOf(false)}
 var showDlGuide by remember{mutableStateOf(false)}
 var showAdd by remember{mutableStateOf(false)}
 var showFeedback by remember{mutableStateOf(false)} // 0.3.263右上角反馈菜单(顶层弹窗,括号平衡)
 // 动画切换开关:极光/星云/关(不要粒子),默认极光,记住选择;旧粒子选择迁移为极光
 var playFx by remember{mutableStateOf(
  (ctx.getSharedPreferences("wmusic",android.content.Context.MODE_PRIVATE)
   .getString("playFx","aurora")?:"aurora").let{if(it=="particle")"aurora" else it})}
 val dlScope=rememberCoroutineScope()
 val dlDirPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri:Uri?->
  if(uri==null)showToast("未选择文件夹，下载已取消")
  else{val err=Store.saveDownloadDir(ctx,uri)
   if(err!=null)showToast(err)
   else dlScope.launch{val r=withContext(Dispatchers.IO){runCatching{Store.ensureDownloadDir(ctx)}}
    if(r.isSuccess){showToast("Wmusic 文件夹已自动建好，开始下载");Player.downloadCurrent(ctx){showToast(it)}}
    else showToast(r.exceptionOrNull()?.message?.takeIf{m->m.any{ch->ch in '\u4e00'..'\u9fff'}}
     ?:"无法在所选文件夹里创建 Wmusic，请换一个文件夹重试")}}}
 if(showDlGuide)androidx.compose.ui.window.Dialog(onDismissRequest={showDlGuide=false}){
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF160B38))
   .border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp)).padding(20.dp)){
   Text("选择下载文件夹",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(12.dp))
   Text("安卓系统不允许授权手机首目录本身，所以不用手动建文件夹：点“去选择”后已定位到 Music 文件夹，直接点“使用此文件夹”授权，App 会自动在里面创建 Wmusic 文件夹，以后下载都放那里，只需授权这一次。\n也可以改选其他普通文件夹，App 同样自动建 Wmusic；首目录、Download 本身选不了。",
    color=Color(0xFFD8E6F2),fontSize=15.sp,lineHeight=22.sp)
   Spacer(Modifier.height(18.dp))
   Row(Modifier.align(Alignment.End)){
    Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Color.Gray,RoundedCornerShape(50))
     .clickable{showDlGuide=false}.padding(horizontal=20.dp,vertical=8.dp)){Text("取消",color=Color.LightGray,fontSize=15.sp)}
    Spacer(Modifier.width(10.dp))
    Box(Modifier.clip(RoundedCornerShape(50)).background(Pink.copy(.85f))
     .clickable{showDlGuide=false;dlDirPicker.launch(Store.downloadDirInitialUri(ctx))}
     .padding(horizontal=22.dp,vertical=8.dp)){Text("去选择",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}}}}
 var undoText by remember{mutableStateOf("")}
 var undoLabel by remember{mutableStateOf("")}
 var queueMenuIndex by remember{mutableIntStateOf(-1)}
 var removedSong by remember{mutableStateOf<Song?>(null)}
 var removedIndex by remember{mutableIntStateOf(-1)}
 var drag by remember{mutableFloatStateOf(0f)}
 var dragSwitched by remember{mutableStateOf(false)}
 val lines=remember(Player.lyricText){parseLyric(Player.lyricText)}
 val curLine=lines.indexOfLast{it.timeMs<=Player.position}
 // 封面补图：酷狗搜索/酷我榜单无封面字段，进播放页异步补（专辑接口/跨源匹配），补到自动换上
 var coverUrl by remember(song?.key){mutableStateOf(
  if(song!=null&&MusicApi.validCover(song.cover))song.cover
  else song?.let{synchronized(coverUrlCache){coverUrlCache[it.key]}}?:"")}
 LaunchedEffect(song?.key){val s=song
  if(s!=null&&coverUrl.isEmpty()){
   val u=withContext(Dispatchers.IO){cachedCoverUrl(s.key)
    .ifEmpty{runCatching{MusicApi.cover(s)}.getOrDefault("")}}
   if(u.isNotEmpty()){rememberCoverUrl(s.key,u);coverUrl=u}}}
 // 播放器不用手绘:定稿图1000502662_39_cehq.jpg(928x2048)原切素材+清版底图play_panel2,
 // 保留返回/⋮/封面框/波浪线,动态区清版;坐标按定稿图实测比例
 // +透明点击区转链接,动态歌名/歌手/封面/歌词/进度叠加在素材对应位置
 BoxWithConstraints(Modifier.fillMaxSize()
  .pointerInput(Unit){detectVerticalDragGestures(
   onDragStart={drag=0f;dragSwitched=false},
   onDragEnd={drag=0f;dragSwitched=false},
   onDragCancel={drag=0f;dragSwitched=false},
   onVerticalDrag={change,dy->change.consume();drag+=dy
    if(!dragSwitched&&drag<-110){dragSwitched=true;Player.next()}
    else if(!dragSwitched&&drag>110){dragSwitched=true;Player.prev()}})}) {
  val W=maxWidth;val H=maxHeight
  Image(painterResource(R.drawable.play_panel2),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
  // 顶部转链接:返回回主页 / 至臻母带开关盖住素材「正在播放」胶囊 / ⋮反馈菜单
  Box(Modifier.offset(x=W*0.01f,y=H*0.002f).size(W*0.12f,H*0.055f).clickable{goHome()})
  val liujinOn=Player.masterOn // 至臻可单独使用,原声下直接生效
  Box(Modifier.offset(x=W*0.366f,y=H*0.026f).size(W*0.267f,H*0.030f)
   .clickable{
     Player.applyMaster(!liujinOn)
     showToast(when{!liujinOn&&Player.effect==Effect.NONE->"至臻母带开"
      !liujinOn->"至臻母带开 · 与${Player.effect.label}叠加"
      Player.effect==Effect.NONE->"至臻母带关"
      else->"至臻母带关 · ${Player.effect.label}"})},
   contentAlignment=Alignment.Center){
   Image(painterResource(if(liujinOn)R.drawable.switch_on else R.drawable.switch_off),null,
    Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)}
  Box(Modifier.offset(x=W*0.892f,y=H*0.008f).size(W*0.10f,H*0.07f) // 0.3.262对齐⋮图标中心(素材实测0.942/0.043),旧区中心0.865偏左要点左边才出
   .clickable{if(song!=null)showFeedback=true else showToast("先选一首歌")})
  // 动态歌名/歌手/专辑叠加素材标题区(标题思源宋体Heavy右倾斜无发光,其它正体)
  val titleText=Player.pendingLabel.ifEmpty{song?.name?:"还没播放"}
  val titleSp=W.value*when{titleText.length<=4->0.158f;titleText.length==5->0.132f;
   titleText.length==6->0.114f;titleText.length<=8->0.096f;else->0.078f}
  Text(titleText,modifier=Modifier.offset(x=W*0.095f,y=H*0.070f).width(W*0.76f).rightLean(),
   fontSize=titleSp.sp,fontWeight=FontWeight.Black,fontFamily=TitleFont,
   lineHeight=(titleSp*1.12f).sp,letterSpacing=(-0.5).sp,maxLines=1,overflow=TextOverflow.Ellipsis,
   style=TextStyle(brush=Brush.verticalGradient(listOf(Color.White,Color(0xFFDFF6FF),Color(0xFF9FE8FF),Color(0xFF59D8F5)))))
  Row(Modifier.offset(x=W*0.102f,y=H*0.176f).width(W*0.74f),verticalAlignment=Alignment.CenterVertically){
   Text(if(Player.pendingLabel.isNotEmpty())"正在为你选歌…" else song?.singer?:"去主页选分类，或搜索歌曲",
    color=Color(0xFFBFEFFF),fontSize=(W.value*0.047f).sp,fontWeight=FontWeight.Black,fontFamily=LyricFont,
    maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
   if(song!=null&&song.album.isNotEmpty())Text("  |  ${song.album} · 专辑",color=Color(0xFFD8E6F2),
    fontSize=(W.value*0.033f).sp,fontFamily=LyricFont,maxLines=1,overflow=TextOverflow.Ellipsis)}
  // 胶囊行:宽高都按屏宽同源计算=素材原比例(青1456x434/粉2097x486,高同为0.0586W),
  // 旧版宽按W高按H,屏比不同就拉伸变形+字压图标(0.3.148);字号按定稿图比例,长标签自动缩小
  Box(Modifier.offset(x=W*0.097f,y=H*0.209f).size(W*0.205f,W*0.0586f),contentAlignment=Alignment.Center){ // 0.3.204胶囊拉宽:青0.197->0.205W与粉协调
   Image(painterResource(R.drawable.capsule_quality),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
   Text(if(song!=null&&song.qualities.contains("flac"))"Hi-Res" else "标准音质",
    color=Color(0xFFBFEFFF),fontSize=(W.value*0.028f).sp,fontWeight=FontWeight.Bold,fontFamily=LyricFont,
    maxLines=1,modifier=Modifier.offset(x=-W*0.021f))}
  val fxLabel=Player.effect.label+(if(Player.effect==Effect.BASS)if(Player.bassLimit)" ·B 最早" else " ·A 酒吧" else "")+if(Player.masterOn)" +至臻" else "" // 0.3.236临时A/B当前档显示
  // 0.3.226量像素:外框同高同顶(截图青372-422/粉373-422),显大在粉字高33>Hi-Res30+图标大,内部收10%
  // 0.3.223胶囊与Hi-Res一样大:同高0.0586W同顶边,字重/图标/描边/非文字区按Hi-Res比例收,消除显大
  // 0.3.221音效徽章胶囊形状修正(用户2026-12-26反馈胶囊变形):
  // 标准圆角长条=两端严格半圆(半径恒=本体高/2,不随宽度变化)+中间直段;
  // 宽度只随文字实测增减直段,两端半圆与描边粗细恒定,绝不拉伸位图/椭圆化。
  // 旧版变形根因:三层粗描边(最宽0.16高)以本体轮廓为中心向内外各扩一半,
  // 内侧辉光侵入内部使霓虹带过厚、两端显胖发椭,且本体仅占总高82%比Hi-Res矮一截。
  // 新版:辉光只在本体外侧等距扩散(扩多少半径同步加多少,保持同心半圆),
  // 本体占总高89%,亮芯细描边均匀,内侧高光线等距内缩;总高与Hi-Res同为0.0586W。
  // (非文字区0.106W=左垫+钻石+双间隙+音符+右垫,按参考图比例)
  val fxMeasurer=rememberTextMeasurer();val fxDensity=LocalDensity.current
  val fxTextW=remember(fxLabel,W){with(fxDensity){fxMeasurer.measure(fxLabel,
   TextStyle(fontFamily=LyricFont,fontSize=(W.value*0.028f).sp,fontWeight=FontWeight.Bold),
   maxLines=1).size.width.toDp()}}
  // 宽=文字实测+固定非文字区,只长直段;上限到时长区左界(0.310+0.448=0.758W)防挤压文字
  val fxCapsuleW=(fxTextW+W*0.100f).coerceIn(W*0.0586f*2.2f,W*0.448f)
  Box(Modifier.offset(x=W*0.310f,y=H*0.209f).size(fxCapsuleW,W*0.0586f)){
   Canvas(Modifier.fillMaxSize()){
    val hc=size.height;val pad=hc*0.055f // 辉光预留边,本体+辉光总高=Hi-Res高
    val bodyH=hc-pad*2;val r=bodyH/2 // 两端半圆半径恒定,只与高度有关
    val tl=Offset(pad,pad);val sz=Size(size.width-pad*2,bodyH)
    // 外辉光:等距外扩的同心胶囊填充(半径r+扩距),只向外发光不侵内部、不改形状
    listOf(0.050f to 0.10f,0.034f to 0.16f,0.018f to 0.26f).forEach{(ef,af)->
     val e=hc*ef
     drawRoundRect(Color(0xFFFF2BD6).copy(alpha=af),Offset(pad-e,pad-e),
      Size(size.width-(pad-e)*2,hc-(pad-e)*2),CornerRadius(r+e,r+e))}
    drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF2A0530),Color(0xFF12001A),Color(0xFF1E0226))),
     tl,sz,CornerRadius(r,r))
    // 亮芯描边:均匀细线沿标准胶囊轮廓,粗细恒为高3.2%,宽窄标签一致
    drawRoundRect(Color(0xFFFF4FE0),tl,sz,CornerRadius(r,r),style=Stroke(hc*0.018f))
    // 内侧细高光线:等距内缩0.038高,半径同步减小保持同心半圆(参考图双线感)
    val i2=pad+hc*0.038f;val r2=r-hc*0.038f
    drawRoundRect(Color(0xFFFFB3F2).copy(alpha=0.40f),Offset(i2,i2),
     Size(size.width-i2*2,hc-i2*2),CornerRadius(r2,r2),style=Stroke(hc*0.011f))}
   Row(Modifier.fillMaxSize().padding(start=W*0.0117f,end=W*0.0129f),
    verticalAlignment=Alignment.CenterVertically){
    Image(painterResource(R.drawable.badge_diamond),null,
     Modifier.size(W*0.0306f,W*0.0236f),contentScale=ContentScale.Fit) // 0.3.230钻石恢复上一版大小
    Spacer(Modifier.width(W*0.0094f))
    Text(fxLabel,color=Color(0xFFEDE6F2), // 0.3.223白字降亮按用户图,字迹高清不刺眼
     fontSize=(W.value*0.028f).sp, // 0.3.227粉字加大与Hi-Res英文同字号0.028W,胶囊同高0.0586W同顶,宽随文字自动收缩
     fontWeight=FontWeight.Bold,fontFamily=LyricFont,maxLines=1,
     style=TextStyle(shadow=Shadow(Color(0xFFFF2BD6).copy(alpha=0.35f),Offset.Zero,3f)))
    Spacer(Modifier.width(W*0.0094f))
    Image(painterResource(R.drawable.badge_note),null,
     Modifier.size(W*0.032f,W*0.038f),contentScale=ContentScale.Fit)}} // 0.3.230音符变大
  Text(if(song!=null&&song.duration>0)fmt(song.duration*1000L) else "",color=Color(0xFFD8E6F2),
   fontSize=(W.value*0.034f).sp,fontFamily=LyricFont,textAlign=TextAlign.End,
   modifier=Modifier.offset(x=W*0.76f,y=H*0.214f).width(W*0.17f))
  // 动态封面叠加素材封面框内:点封面切极光/星云/关,动画只在封面内
  Box(Modifier.offset(x=W*0.141f-3.dp,y=H*0.257f-3.dp).size(W*0.717f+6.dp,H*0.315f+6.dp) // 0.3.237封面四边各扩3dp压满框边,无缝无白边无错位;柱图星光定版弹出不变
   .clip(RoundedCornerShape(18.dp))
   .background(Color(0xFF0B0620))
   .border(1.dp,Brush.linearGradient(listOf(Pink,Cyan)),RoundedCornerShape(18.dp))
   .clickable{
    playFx=when(playFx){"aurora"->"nebula";"nebula"->"off";else->"aurora"}
    ctx.getSharedPreferences("wmusic",android.content.Context.MODE_PRIVATE)
     .edit().putString("playFx",playFx).apply()
    showToast("动画："+when(playFx){"nebula"->"星云";"off"->"关";else->"极光"})},
   contentAlignment=Alignment.Center){
   when(playFx){
    "nebula"->NebulaCover(coverUrl,Player.playing)
    "off"->CoverImage(coverUrl)
    else->AuroraCover(coverUrl,Player.playing)}
   if(Player.loading||Player.error.isNotEmpty())
    Text(if(Player.loading)"加载中…" else Player.error,color=if(Player.loading)Gold else Color(0xFFFF7A7A),
     fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
     modifier=Modifier.align(Alignment.TopStart).padding(10.dp)
      .background(Color.Black.copy(.55f),RoundedCornerShape(10.dp)).padding(horizontal=8.dp,vertical=3.dp))
   }
  // StarAudioVisualizer适配:等比缩放(画布1000x1220不拉伸,星不变形),以原柱位置对齐:
  // JS柱跨度88~932映射原柱左12dp~右封面宽-4dp,JS基线1145(220+925)映射封面底-3dp;
  // 封面非正方形(宽高比约1.07)旧版同宽同高122%会横向拉伸6.7%,故WebView按逻辑比例放大居中偏移,星向上出血弹出框顶(原生Canvas)
  val coverW=W*0.717f;val coverH=H*0.315f
  // 0.3.206用户修复:WebView高严格=封面宽x1.22((1000+bleedTop220)/1000),宽=封面宽,
  // 底对齐封面底,JS逻辑1000x1220与视口同比例,baseY(220+925)落在封面内不被裁
  CoverA4(Player.playing&&playFx!="off",song?.key?:"",
   Modifier.offset(x=W*0.141f,
    y=H*0.257f+coverH-coverW*1.46f) // 0.3.214 WebView高=封面宽x1.46星光区,立柱不动
   .size(coverW,coverW*1.46f)
   .alpha(if(playFx=="off")0f else 1f)) // 动画关=JS柱星一并隐藏暂停,极光/星云与JS共存(同原柱)
  // 中间波浪条动态叠加(素材静态线位置y约0.518H,盖住静态线随播放律动)
  WaveBar(Player.playing,Modifier.offset(x=0.dp,y=H*0.600f).size(W,H*0.032f))
  // 动态歌词叠加素材歌词区:5行立体渐远非等距+歌词线(发丝淡青粉,长=当前句x1.24,左亮点换句闪亮)
  BoxWithConstraints(Modifier.offset(x=W*0.04f,y=H*0.640f).size(W*0.92f,H*0.210f)){
   if(lines.isEmpty())Text(if(song==null)"" else "暂无歌词",color=Color.Gray,
    fontSize=17.sp,modifier=Modifier.align(Alignment.Center))
   else{
    val center=if(curLine>=0)curLine else 0
    val anim=remember(lines){Animatable(center.toFloat())}
    LaunchedEffect(center,lines){
     if(abs(anim.value-center)>1.6f)anim.snapTo(center.toFloat())
     else anim.animateTo(center.toFloat(),tween(480,easing=FastOutSlowInEasing))}
    val flash=remember(lines){Animatable(0f)}
    LaunchedEffect(center,lines){flash.snapTo(1f);flash.animateTo(0f,tween(750,easing=FastOutSlowInEasing))}
    val measurer=rememberTextMeasurer();val density=LocalDensity.current
    val curText=lines.getOrNull(center)?.text?:""
    val curSp=if(curText.length>16)20f else 24f
    val textW=remember(curText,maxWidth){
     with(density){measurer.measure(curText,TextStyle(fontFamily=LyricFont,fontSize=curSp.sp,
      fontWeight=FontWeight.Black,letterSpacing=0.5.sp),maxLines=1).size.width.toDp()}}
    val lineTarget=(textW*1.24f).coerceIn(90.dp,maxWidth*0.94f)
    val lineW by animateDpAsState(lineTarget,tween(480,easing=FastOutSlowInEasing),label="lyricLineW")
    Canvas(Modifier.align(Alignment.Center).offset(y=16.dp).width(lineW).height(14.dp)){
     val f=flash.value;val y=size.height/2;val w=size.width
     val grad=Brush.horizontalGradient(
      0f to Color.Transparent,0.05f to Cyan.copy(.30f+.18f*f),0.13f to Color(0xFFCFF6FF).copy(.55f+.25f*f),
      0.30f to Color(0xFF9A8FE8).copy(.30f+.15f*f),0.55f to Color(0xFFE8A8F0).copy(.24f+.12f*f),
      0.80f to Color(0xFF8A6FE0).copy(.15f+.08f*f),1f to Color.Transparent)
     drawLine(grad,Offset(0f,y),Offset(w,y),strokeWidth=4.5f+2.5f*f,cap=StrokeCap.Round,alpha=.35f+.25f*f)
     drawLine(grad,Offset(0f,y),Offset(w,y),strokeWidth=1.6f+0.9f*f,cap=StrokeCap.Round,alpha=.95f)
     val dx=w*0.13f
     drawLine(Brush.horizontalGradient(listOf(Color.Transparent,Color(0xFFBDF2FF).copy(.65f+.30f*f),Color.Transparent),
       startX=dx-22f-14f*f,endX=dx+22f+14f*f),
      Offset(dx-22f-14f*f,y),Offset(dx+22f+14f*f,y),strokeWidth=1.5f+0.8f*f,cap=StrokeCap.Round)
     drawLine(Brush.verticalGradient(listOf(Color.Transparent,Cyan.copy(.45f+.25f*f),Color.Transparent),
       startY=y-8f-4f*f,endY=y+8f+4f*f),
      Offset(dx,y-8f-4f*f),Offset(dx,y+8f+4f*f),strokeWidth=1.3f,cap=StrokeCap.Round)
     drawCircle(Cyan.copy(.16f+.18f*f),radius=6f+3.5f*f,center=Offset(dx,y))
     drawCircle(Color.White.copy(.90f+.10f*f),radius=2.2f+1.2f*f,center=Offset(dx,y))}
    for(idx in (center-3)..(center+3)){
     if(idx !in lines.indices)continue
     val d=idx-anim.value;val ad=abs(d)
     if(ad>2.45f)continue
     val col=when{
      d<-0.5f->lerp(Color(0xFF8B8FE8),Color(0xFF4E63B8),((ad-0.5f)/1.5f).coerceIn(0f,1f))
      d>0.5f->lerp(Color(0xFFFFE3F7),Color(0xFF8A6FD0),((ad-0.5f)/1.5f).coerceIn(0f,1f))
      else->lerp(Color.White,Color(0xFFB9A8FF),ad*0.7f)}
     val yOff=when{
      d<=-1f->-25f+(d+1f)*22f
      d<=0f->d*25f
      d<=1f->d*28f
      else->28f+(d-1f)*22f}
     Text(lines[idx].text,textAlign=TextAlign.Center,maxLines=1,overflow=TextOverflow.Ellipsis,
      modifier=Modifier.align(Alignment.Center).offset(y=yOff.dp)
       .graphicsLayer{
        rotationX=-d*12f;cameraDistance=1600f
        val sc=(1f-0.10f*ad).coerceAtLeast(0.74f);scaleX=sc;scaleY=sc
        alpha=(1f-0.24f*ad).coerceIn(0.42f,1f)}.rightLean(),
      style=TextStyle(color=col,fontFamily=LyricFont,
       fontSize=((24f-4.8f*ad).coerceAtLeast(13.5f)*(if(lines[idx].text.length>16)0.82f else 1f)).sp,
       fontWeight=FontWeight.Black,letterSpacing=0.5.sp,lineHeight=28.sp,
       shadow=Shadow(if(ad<0.6f)Cyan else col,Offset.Zero,if(ad<0.6f)10f else 4f+ad*4f)))}
   }
  }
  // 动态进度叠加素材进度区
  Column(Modifier.offset(x=W*0.055f,y=H*0.862f).width(W*0.89f)){
   Text(if(Player.duration>0)"-"+fmt((Player.duration-Player.position).coerceAtLeast(0)) else "",
    color=Color.Gray,fontSize=11.sp,modifier=Modifier.align(Alignment.End))
   val frac=if(Player.duration>0)(Player.position.toFloat()/Player.duration).coerceIn(0f,1f) else 0f
   BoxWithConstraints(Modifier.fillMaxWidth().height(20.dp)
    .pointerInput(Player.duration){
     fun seekAt(x:Float){if(Player.duration>0)
      Player.seekTo(((x/size.width).coerceIn(0f,1f)*Player.duration).toLong())}
     detectTapGestures{seekAt(it.x)}}
    .pointerInput(Player.duration){
     detectHorizontalDragGestures{change,_->
      if(Player.duration>0)Player.seekTo(
       ((change.position.x/size.width).coerceIn(0f,1f)*Player.duration).toLong())}},
    contentAlignment=Alignment.CenterStart){
    Box(Modifier.fillMaxWidth().height(3.dp)
     .background(Color.White.copy(.22f),RoundedCornerShape(2.dp)))
    Box(Modifier.fillMaxWidth(frac).height(3.dp)
     .background(Brush.horizontalGradient(listOf(Cyan,Pink)),RoundedCornerShape(2.dp)))
    Box(Modifier.offset(x=(maxWidth-14.dp)*frac).size(14.dp).clip(CircleShape)
     .background(Brush.radialGradient(listOf(Color.White,Pink)),CircleShape)
     .border(1.dp,Pink,CircleShape))}
   Row(Modifier.fillMaxWidth()){
    Text(fmt(Player.position),color=Color.LightGray,fontSize=12.sp,modifier=Modifier.weight(1f))
    Text(fmt(Player.duration),color=Color.LightGray,fontSize=12.sp)}}
  // 控制栏素材图标+透明转链接:音效/模式/下载/播放/收藏/队列(定稿顺序,下载收藏互换)
  var isFav2 by remember(song?.key){mutableStateOf(false)}
  LaunchedEffect(song?.key){val k=song?.key;isFav2=k!=null&&withContext(Dispatchers.IO){
   runCatching{Store.fav(ctx).any{it.key==k}}.getOrDefault(false)}}
  val favScope=rememberCoroutineScope()
  // 控制栏:新细线霓虹生成素材ctl2_*(音效/模式/下载/播放/收藏/队列),标签动态文字与图标同排协调
  val ctlIcons=listOf(
   Triple(R.drawable.ctl2_fx,0.092f,"音效"),
   Triple(when(Player.mode){PlayMode.SHUFFLE->R.drawable.ctl2_shuffle
    PlayMode.SINGLE->R.drawable.ctl2_single
    else->R.drawable.ctl2_loop},0.210f,"模式"),
   Triple(R.drawable.ctl2_download,0.334f,"下载"),
   Triple(if(isFav2)R.drawable.ctl2_heart_filled else R.drawable.ctl2_heart,0.678f,"收藏"),
   Triple(R.drawable.ctl2_queue,0.813f,"队列"))
  ctlIcons.forEach{(res,cx,label)->
   Image(painterResource(res),null,
    Modifier.offset(x=W*cx-W*0.041f,y=H*0.918f).size(W*0.082f),contentScale=ContentScale.Fit)
   Text(label,color=Color(0xFFD8E6F2),fontSize=(W.value*0.031f).sp,fontFamily=LyricFont,
    textAlign=TextAlign.Center,modifier=Modifier.offset(x=W*cx-W*0.055f,y=H*0.960f).width(W*0.11f))}
  Image(painterResource(if(Player.playing)R.drawable.ctl2_pause else R.drawable.ctl2_play),null,
   Modifier.offset(x=W*0.500f-W*0.084f,y=H*0.902f).size(W*0.168f),contentScale=ContentScale.Fit)
  Box(Modifier.offset(x=W*0.035f,y=H*0.905f).size(W*0.115f,H*0.075f).clickable{showFx=true})
  Box(Modifier.offset(x=W*0.155f,y=H*0.905f).size(W*0.115f,H*0.075f)
   .clickable{showToast(Player.cycleMode().label)})
  Box(Modifier.offset(x=W*0.280f,y=H*0.905f).size(W*0.115f,H*0.075f)
   .clickable{when{song==null->showToast("先选一首歌")
     Store.hasDownloadDir(ctx)->Player.downloadCurrent(ctx){showToast(it)}
     else->showDlGuide=true}})
  Box(Modifier.offset(x=W*0.435f,y=H*0.900f).size(W*0.13f,H*0.085f)
   .clickable{if(song==null)showToast("先选一首歌") else Player.toggle()})
  Box(Modifier.offset(x=W*0.620f,y=H*0.905f).size(W*0.115f,H*0.075f).clickable{
   if(song!=null){val target=!isFav2;isFav2=target;favScope.launch{withContext(Dispatchers.IO){
    val l=Store.fav(ctx);if(target){if(l.none{it.key==song.key})l.add(0,song)} else l.removeAll{it.key==song.key}
    Store.setFav(ctx,l);if(target)Brain.recordFav(ctx,song,Player.queueCats[song.key]?:Player.radioCategory)}
    showToast(if(target)"已收藏" else "已取消收藏")}}})
  Box(Modifier.offset(x=W*0.760f,y=H*0.905f).size(W*0.115f,H*0.075f).clickable{showQueue=true})
 }
 val queueScope=rememberCoroutineScope()
 if(showQueue){
  androidx.compose.ui.window.Dialog(onDismissRequest={showQueue=false}){
   Column(Modifier.fillMaxWidth().fillMaxHeight(0.78f).clip(RoundedCornerShape(28.dp))
    .background(Brush.verticalGradient(listOf(Color(0xFF1B0B3D),Color(0xFF07030F)))).border(1.dp,Pink.copy(.55f),RoundedCornerShape(28.dp)).padding(18.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Column(Modifier.weight(1f)){
      Text("播放队列",color=Color.White,fontSize=23.sp,fontWeight=FontWeight.Bold)
      if(Player.queueType=="radio")
       Text("无限续播 · 播完自动换新一批",color=Cyan,fontSize=12.sp,maxLines=1,softWrap=false)}
     if(Player.queueType=="radio"){
      Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Cyan,RoundedCornerShape(50))
       .clickable(enabled=!Player.changingBatch){
        Player.changeBatch{ok->showToast(if(ok)"已换一批" else "换一批失败，已保留当前队列")}}
       .padding(horizontal=12.dp,vertical=6.dp)){
       Text(if(Player.changingBatch)"换批中…" else "换一批",color=Cyan,fontSize=14.sp,maxLines=1,softWrap=false,fontWeight=FontWeight.Bold)}
      Spacer(Modifier.width(8.dp))}
     Text("✕",color=Color.LightGray,fontSize=22.sp,modifier=Modifier.clickable{showQueue=false}.padding(6.dp))}
    Spacer(Modifier.height(10.dp))
    if(Player.queue.isEmpty())Text("队列为空，先选一首歌",color=Color.Gray,fontSize=17.sp)
    else{
     val qState=rememberLazyListState()
     LaunchedEffect(Unit){if(Player.index>2)runCatching{qState.scrollToItem(Player.index-2)}}
     LazyColumn(state=qState,modifier=Modifier.weight(1f)){
      itemsIndexed(Player.queue){i,s->val cur=i==Player.index
       Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if(cur)Color(0xFF2A1160) else Color.Transparent)
        .border(if(cur)1.dp else 0.dp,if(cur)Pink else Color.Transparent,RoundedCornerShape(16.dp))
        .combinedClickable(onClick={if(!cur){Player.playAt(i);showQueue=false}},
         onLongClick={queueMenuIndex=i})
        .padding(horizontal=12.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
        Text(if(cur)"▶" else "${i+1}",color=if(cur)Pink else Cyan,fontSize=16.sp,
         fontWeight=FontWeight.Bold,modifier=Modifier.width(32.dp))
        CoverImage(s.cover,Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)),s)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)){
         Text(s.name,color=if(cur)Pink else Color.White,fontSize=17.sp,
          fontWeight=if(cur)FontWeight.Bold else FontWeight.Normal,maxLines=1,overflow=TextOverflow.Ellipsis)
         Text("${s.singer} · ${srcLabel(s.source)}",color=Color.LightGray,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
         val reason=Player.queueReasons[s.key]
          ?:Player.queueCats[s.key]?.let{"$it · 风格接近"}
          ?:if(Player.queueType=="radio")"${Player.radioModeName}模式推荐" else ""
         if(reason.isNotEmpty())Text(reason,color=Cyan.copy(.85f),fontSize=12.sp,
          maxLines=1,overflow=TextOverflow.Ellipsis)}
        Text(if(s.duration>0)"%d:%02d".format(s.duration/60,s.duration%60) else "",color=Color.Gray,fontSize=13.sp)}
       Divider(color=Color.White.copy(.06f))}}}}}}
  // 0.3.261恢复0.3.237播放页原结构:队列弹窗在此关闭showQueue,以下长按/撤销/音效/加入歌单均为播放页顶层弹窗,不再嵌在队列条件里(此前少一关闭括号,队列不开音效/反馈就不组合,点了没反应)
  if(queueMenuIndex in Player.queue.indices){
   val target=Player.queue[queueMenuIndex];val targetIndex=queueMenuIndex
   androidx.compose.ui.window.Dialog(onDismissRequest={queueMenuIndex=-1}){
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
     .background(Color(0xFF160B38)).border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp)).padding(20.dp)){
     Text(target.name,color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
     Spacer(Modifier.height(4.dp))
     Text(target.singer,color=Color(0xFFB9C4E8),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
     Spacer(Modifier.height(16.dp))
     Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.05f))
      .clickable{queueMenuIndex=-1;queueScope.launch{val undo=withContext(Dispatchers.IO){
       Brain.feedback(ctx,target,"dislike",Player.queueCats[target.key]?:Player.radioCategory)}
       undoText=undo;undoLabel="已记录不喜欢，60天内少推"}}.padding(horizontal=16.dp,vertical=15.dp),
      verticalAlignment=Alignment.CenterVertically){
      Text("♡",color=Pink,fontSize=20.sp,modifier=Modifier.width(34.dp))
      Column{Text("不喜欢这首歌",color=Color.White,fontSize=17.sp)
       Text("60天内少推这类",color=Color(0xFF9AA7D6),fontSize=12.sp)}}
     Spacer(Modifier.height(10.dp))
     Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.05f))
      .clickable{queueMenuIndex=-1
       if(targetIndex==Player.index)showToast("正在播放，不能移除")
       else{removedSong=Player.removeFromQueue(targetIndex);removedIndex=targetIndex
        undoText="";undoLabel="已从本批移除"}}.padding(horizontal=16.dp,vertical=15.dp),
      verticalAlignment=Alignment.CenterVertically){
      Text("✕",color=Cyan,fontSize=18.sp,modifier=Modifier.width(34.dp))
      Column{Text("从本批移除",color=Color.White,fontSize=17.sp)
       Text("只移出这一批，不影响以后",color=Color(0xFF9AA7D6),fontSize=12.sp)}}
     Spacer(Modifier.height(16.dp))
     Box(Modifier.align(Alignment.End).clip(RoundedCornerShape(50)).border(1.dp,Cyan.copy(.7f),RoundedCornerShape(50))
      .clickable{queueMenuIndex=-1}.padding(horizontal=22.dp,vertical=8.dp)){
      Text("取消",color=Cyan,fontSize=15.sp)}}}}
 if(undoLabel.isNotEmpty()){
  androidx.compose.ui.window.Dialog(onDismissRequest={undoLabel="";undoText="";removedSong=null}){
   Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
    .background(Color(0xFF160B38)).border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp)).padding(20.dp)){
    Text(undoLabel,color=Color.White,fontSize=17.sp)
    Spacer(Modifier.height(18.dp))
    Row(Modifier.align(Alignment.End)){
     Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp,Color.Gray,RoundedCornerShape(50))
      .clickable{undoLabel="";undoText="";removedSong=null}.padding(horizontal=20.dp,vertical=8.dp)){
      Text("知道了",color=Color.LightGray,fontSize=15.sp)}
     Spacer(Modifier.width(10.dp))
     Box(Modifier.clip(RoundedCornerShape(50)).background(Pink.copy(.85f))
      .clickable{val u=undoText;val rs=removedSong;val ri=removedIndex
       undoLabel="";undoText="";removedSong=null
       queueScope.launch{withContext(Dispatchers.IO){if(u.isNotEmpty())Brain.undoFeedback(ctx,u)}}
       if(rs!=null)Player.restoreToQueue(rs,ri);showToast("已撤销")}
      .padding(horizontal=22.dp,vertical=8.dp)){
      Text("撤销",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}}}}}
 if(showFx){
  // 音效管理定稿图1000502397整图面板+透明点击区:全景主卡/精选2x2/耳机AKG/Sony XM5/苹果/当前效果/立即应用
  // 选中态叠加金框+勾选圆;非定稿默认态(全景+AKG)才补丁重绘当前效果行,避免字体错位
  androidx.compose.ui.window.Dialog(onDismissRequest={showFx=false},
   properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
   Box(Modifier.fillMaxSize().clickable{showFx=false},contentAlignment=Alignment.Center){
   BoxWithConstraints(Modifier.fillMaxWidth(0.97f).aspectRatio(936f/1856f).clip(RoundedCornerShape(24.dp))
    .clickable{}){
    val W=maxWidth;val H=maxHeight
    Image(painterResource(R.drawable.fx_panel),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
    // 第二副耳机改名Sony XM5:盖住定稿图原第二副三行字,同位置同色系重写,卡片/图标/点击区不动
    Box(Modifier.offset(x=W*0.365f,y=H*0.788f).size(W*0.270f,H*0.055f).background(Color(0xFF0B0B0D)))
    Text("Sony",color=Color(0xFFE8D9B0),fontSize=(W.value*0.052f).sp,fontWeight=FontWeight.Bold,
     textAlign=TextAlign.Center,modifier=Modifier.offset(x=W*0.365f,y=H*0.789f).width(W*0.270f))
    Text("Sony XM5",color=Color(0xFFCBB98A),fontSize=(W.value*0.030f).sp,
     textAlign=TextAlign.Center,modifier=Modifier.offset(x=W*0.365f,y=H*0.817f).width(W*0.270f))
    Text("SONY",color=Color(0xFF9A8A68),fontSize=(W.value*0.021f).sp,
     textAlign=TextAlign.Center,modifier=Modifier.offset(x=W*0.365f,y=H*0.833f).width(W*0.270f))
    // 未选主卡压暗+盖住定稿勾选圆(圆心.918/.184,径50x45px实测),补丁只大一圈再放同径空心环,不突兀
    if(Player.effect!=Effect.PANORAMA_51){
     Box(Modifier.offset(x=W*0.045f,y=H*0.162f).size(W*0.911f,H*0.194f)
      .clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(.30f)).border(2.dp,Color.Black.copy(.45f),RoundedCornerShape(16.dp)))
     Box(Modifier.offset(x=W*0.890f,y=H*0.170f).size(W*0.056f,H*0.027f).clip(CircleShape)
      .background(Color(0xFF14100A)))
     SelectBadge(false,Modifier.offset(x=W*0.891f,y=H*0.171f),bw=W*0.053f,bh=H*0.024f)}
    // 精选选中金框+勾选:金环正盖底图空心圆(径32x28px,圆心实测),同心同径不另加盘
    listOf(Triple(Effect.VOCAL,0.045f,0.396f) to (0.462f to 0.507f),Triple(Effect.BASS,0.507f,0.396f) to (0.923f to 0.507f),
     Triple(Effect.HIFI,0.045f,0.523f) to (0.462f to 0.630f),Triple(Effect.LIVE,0.507f,0.523f) to (0.923f to 0.630f)).forEach{(t,c)->
     val(e,fx,fy)=t
     if(Player.effect==e){
      Box(Modifier.offset(x=W*fx,y=H*fy).size(W*0.449f,H*0.116f)
       .border(2.dp,Gold,RoundedCornerShape(16.dp)))
      SelectBadge(true,Modifier.offset(x=W*(c.first-0.017f),y=H*(c.second-0.008f)),
       bw=W*0.034f,bh=H*0.015f)}}
    // AKG未选压暗+盖勾(选中圆径约40x30px,圆心.192/.844);Sony XM5/苹果选中金环正盖空心圆(径30x30px,圆心实测)
    if(Player.headphone!=Headphone.AKG){
     Box(Modifier.offset(x=W*0.045f,y=H*0.679f).size(W*0.292f,H*0.181f)
      .clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(.38f)).border(2.dp,Color.Black.copy(.45f),RoundedCornerShape(16.dp)))
     Box(Modifier.offset(x=W*0.169f,y=H*0.835f).size(W*0.046f,H*0.018f).clip(CircleShape)
      .background(Color(0xFF14100A)))
     SelectBadge(false,Modifier.offset(x=W*0.176f,y=H*0.836f),bw=W*0.032f,bh=H*0.016f)}
    listOf(Triple(Headphone.SONY,0.353f,0.497f),Triple(Headphone.AIRPODS,0.662f,0.804f)).forEach{(h,fx,cx)->
     if(Player.headphone==h){
      Box(Modifier.offset(x=W*fx,y=H*0.679f).size(W*0.294f,H*0.181f)
       .border(2.dp,Gold,RoundedCornerShape(16.dp)))
      SelectBadge(true,Modifier.offset(x=W*(cx-0.016f),y=H*0.836f),bw=W*0.032f,bh=H*0.016f)}}
    // 当前效果动态行(与定稿默认不同才补丁)
    if(Player.effect!=Effect.PANORAMA_51){
     Box(Modifier.offset(x=W*0.115f,y=H*0.883f).size(W*0.30f,H*0.022f).background(Color(0xFF0A0805)))
     Text(when(Player.effect){Effect.HIFI->"HiFi";Effect.NONE->"原声";else->Player.effect.label},
      color=Color(0xFFE8D9B0),fontSize=(W.value*0.036f).sp,fontWeight=FontWeight.Bold,
      modifier=Modifier.offset(x=W*0.120f,y=H*0.884f))}
    if(Player.headphone!=Headphone.AKG){
     Box(Modifier.offset(x=W*0.720f,y=H*0.883f).size(W*0.240f,H*0.022f).background(Color(0xFF0A0805)))
     Text(when(Player.headphone){Headphone.SONY->"已为 Sony XM5 优化";Headphone.AIRPODS->"已为苹果优化";else->"外放未优化"},
      color=Color(0xFFCBB98A),fontSize=(W.value*0.028f).sp,textAlign=TextAlign.End,
      modifier=Modifier.offset(x=W*0.720f,y=H*0.886f).width(W*0.235f))}
    // 透明点击区:关闭/主卡/更多模式(=原声)/精选/耳机说明(=外放)/耳机三卡/立即应用
    Box(Modifier.offset(x=W*0.905f,y=H*0.005f).size(W*0.085f,H*0.045f).clickable{showFx=false})
    Box(Modifier.offset(x=W*0.045f,y=H*0.162f).size(W*0.911f,H*0.194f)
     .clickable{Player.applyEffect(Effect.PANORAMA_51)})
    Box(Modifier.offset(x=W*0.78f,y=H*0.360f).size(W*0.18f,H*0.030f)
     .clickable{Player.applyEffect(Effect.NONE);showToast(if(Player.masterOn)"已切原声，至臻保留" else "已切原声")})
    listOf(Triple(Effect.VOCAL,0.045f,0.396f),Triple(Effect.BASS,0.507f,0.396f),
     Triple(Effect.HIFI,0.045f,0.523f),Triple(Effect.LIVE,0.507f,0.523f)).forEach{(e,fx,fy)->
     Box(Modifier.offset(x=W*fx,y=H*fy).size(W*0.449f,H*0.116f).clickable{Player.applyEffect(e)})}
    Box(Modifier.offset(x=W*0.72f,y=H*0.645f).size(W*0.24f,H*0.030f)
     .clickable{Player.applyHeadphone(Headphone.NONE);showToast("外放，不勾选耳机")})
    listOf(Headphone.AKG to 0.045f,Headphone.SONY to 0.353f,Headphone.AIRPODS to 0.662f).forEach{(h,fx)->
     Box(Modifier.offset(x=W*fx,y=H*0.679f).size(W*0.294f,H*0.181f).clickable{Player.applyHeadphone(h)})}
    // 0.3.236临时A/B开关(超重低音卡内底部小药丸,播放中即时切不重播;选定后撤):A 酒吧默认/B 最早五音效版
    listOf(false to "A 酒吧",true to "B 最早").forEachIndexed{i,(lim,label)->
     val sel=Player.bassLimit==lim
     Box(Modifier.offset(x=W*(0.545f+i*0.205f),y=H*0.472f).size(W*0.185f,H*0.032f)
      .clip(RoundedCornerShape(50)).background(if(sel)Gold else Color.Black.copy(.55f))
      .border(1.dp,if(sel)Gold else Color.White.copy(.35f),RoundedCornerShape(50))
      .clickable{Player.applyEffect(Effect.BASS);Player.applyBassLimit(lim);showToast("超重低音 "+label)},
      contentAlignment=Alignment.Center){
      Text(label,color=if(sel)Color.Black else Color.White,fontSize=(W.value*0.030f).sp,
       fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)}}
    Box(Modifier.offset(x=W*0.245f,y=H*0.918f).size(W*0.510f,H*0.038f).clickable{showFx=false})
   }}}
 }
 if(showAdd&&song!=null){
  var lists by remember{mutableStateOf<List<Playlist>>(Store.playlists(ctx))}
  androidx.compose.ui.window.Dialog(onDismissRequest={showAdd=false}){
   Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF160B38))
    .border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp)).padding(20.dp)){
    Text("加入歌单",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
    if(lists.isEmpty())Text("还没有歌单，去「我的-我的歌单」新建",color=Color(0xFFB9C4E8),fontSize=15.sp)
    lists.forEachIndexed{i,pl->
     Text(pl.name,color=Color.White,fontSize=17.sp,modifier=Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.05f)).clickable{
       if(pl.songs.none{it.key==song.key})pl.songs.add(song)
       Store.setPlaylists(ctx,lists);showAdd=false;showToast("已加入 ${pl.name}")}
      .padding(horizontal=16.dp,vertical=15.dp))
     Spacer(Modifier.height(10.dp))}
    Box(Modifier.align(Alignment.End).clip(RoundedCornerShape(50)).border(1.dp,Cyan.copy(.7f),RoundedCornerShape(50))
     .clickable{showAdd=false}.padding(horizontal=22.dp,vertical=8.dp)){Text("取消",color=Cyan,fontSize=15.sp)}}}}
 
 if(showFeedback&&song!=null){
  androidx.compose.ui.window.Dialog(onDismissRequest={showFeedback=false}){
   Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF160B38))
    .border(1.dp,Pink.copy(.45f),RoundedCornerShape(24.dp)).padding(20.dp)){
    Text(song.name,color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
    Spacer(Modifier.height(4.dp))
    Text(song.singer,color=Color(0xFFB9C4E8),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
    Spacer(Modifier.height(16.dp))
    listOf(Triple("dislike","不喜欢这首歌","60天内少推这类"),
     Triple("less_singer","减少这个歌手","30天内少推这个歌手"),
     Triple("less_style","减少这种风格","30天内少推这种风格")).forEach{(kind,label,sub)->
     Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.05f))
      .clickable{showFeedback=false;queueScope.launch{val undo=withContext(Dispatchers.IO){
       Brain.feedback(ctx,song,kind,Player.queueCats[song.key]?:Player.radioCategory)}
       undoText=undo;undoLabel="已记录，"+label}}.padding(horizontal=16.dp,vertical=15.dp),
      verticalAlignment=Alignment.CenterVertically){
      Text(if(kind=="dislike")"♡" else "−",color=Pink,fontSize=20.sp,modifier=Modifier.width(34.dp))
      Column{Text(label,color=Color.White,fontSize=17.sp)
       Text(sub,color=Color(0xFF9AA7D6),fontSize=12.sp)}}
     Spacer(Modifier.height(10.dp))}
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.05f))
     .clickable{showFeedback=false;showAdd=true}.padding(horizontal=16.dp,vertical=15.dp),
     verticalAlignment=Alignment.CenterVertically){
     Text("+",color=Cyan,fontSize=20.sp,modifier=Modifier.width(34.dp))
     Column{Text("加入歌单",color=Color.White,fontSize=17.sp)
      Text("收藏到我的歌单",color=Color(0xFF9AA7D6),fontSize=12.sp)}}
    Spacer(Modifier.height(16.dp))
    Box(Modifier.align(Alignment.End).clip(RoundedCornerShape(50)).border(1.dp,Cyan.copy(.7f),RoundedCornerShape(50))
     .clickable{showFeedback=false}.padding(horizontal=22.dp,vertical=8.dp)){
     Text("取消",color=Cyan,fontSize=15.sp)}}}}
}
