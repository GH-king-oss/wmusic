package com.wmusic.app
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

val Bg=Color(0xFF050510);val Pink=Color(0xFFFF4FD8);val Cyan=Color(0xFF35D6FF);val Card=Color(0xFF171233);val Gold=Color(0xFFFFC95C)
val Categories get()=MusicCats.map{it.name} // 53一级分类（279子目录见 Categories.kt）
enum class Tab(val label:String,val icon:String){HOME("主页","⌂"),DOWNLOAD("下载","↓"),PLAY("播放","▶"),FAV("收藏","♥"),MINE("我的","◉")}
enum class Overlay{NONE,SEARCH,CHART,PLAYLISTS,SOURCES}

class MainActivity:ComponentActivity(){
 override fun onCreate(b:Bundle?){super.onCreate(b)
  val prev=Thread.getDefaultUncaughtExceptionHandler()
  Thread.setDefaultUncaughtExceptionHandler{th,e->runCatching{java.io.File(filesDir,"crash.log").writeText(
   java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())+"\n"+android.util.Log.getStackTraceString(e))};prev?.uncaughtException(th,e)}
  Player.init(this)
  if(Build.VERSION.SDK_INT>=33)runCatching{requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),1)}
  setContent{App()}}}

@Composable fun App(){
 val ctx=LocalContext.current
 var tab by remember{mutableStateOf(Tab.HOME)}
 var overlay by remember{mutableStateOf(Overlay.NONE)}
 var toast by remember{mutableStateOf("")}
 fun showToast(s:String){toast=s;Toast.makeText(ctx,s,Toast.LENGTH_SHORT).show()}
 Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12082E),Bg))).statusBarsPadding()){
  Box(Modifier.weight(1f).fillMaxWidth()){Starfield()
   when{
    overlay==Overlay.SEARCH->SearchPage(onBack={overlay=Overlay.NONE},showToast=::showToast,goPlay={overlay=Overlay.NONE;tab=Tab.PLAY})
    overlay==Overlay.CHART->ChartPage(showToast=::showToast,goPlay={overlay=Overlay.NONE;tab=Tab.PLAY})
    overlay==Overlay.PLAYLISTS->PlaylistsPage(showToast=::showToast,goPlay={overlay=Overlay.NONE;tab=Tab.PLAY})
    overlay==Overlay.SOURCES->SourcesPage(showToast=::showToast)
    tab==Tab.HOME->HomePage(openSearch={overlay=Overlay.SEARCH},openChart={overlay=Overlay.CHART},showToast=::showToast,goPlay={tab=Tab.PLAY})
    tab==Tab.DOWNLOAD->LibraryPage(true,::showToast){tab=Tab.PLAY}
    tab==Tab.FAV->LibraryPage(false,::showToast){tab=Tab.PLAY}
    tab==Tab.PLAY->PlayPage(::showToast)
    tab==Tab.MINE->MinePage(openPlaylists={overlay=Overlay.PLAYLISTS},openSources={overlay=Overlay.SOURCES},showToast=::showToast)
   }
  }
  if(Player.error.isNotEmpty()&&tab!=Tab.PLAY)Text(Player.error,color=Color(0xFFFF7A7A),fontSize=14.sp,modifier=Modifier.padding(horizontal=20.dp))
  val scope=rememberCoroutineScope()
  StarBar(if(overlay==Overlay.SEARCH)null else tab){t->overlay=Overlay.NONE;tab=t
   // 主页直接点播放=随机播放（没选分类、没在播时取热歌池随机）
   if(t==Tab.PLAY&&Player.current==null)scope.launch{
    val pool=withContext(Dispatchers.IO){runCatching{MusicApi.chart("3778678")}.getOrDefault(emptyList())}
    if(pool.isNotEmpty())Player.playList(ctx,pool.shuffled(),0)
    else showToast("加载失败，检查网络")}}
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
 private val exec=java.util.concurrent.Executors.newSingleThreadExecutor{r->Thread(r,"nav-sound").apply{isDaemon=true}}
 fun play(t:Tab){runCatching{exec.execute{
  runCatching{
   val base=when(t){Tab.HOME->880.0;Tab.DOWNLOAD->1046.5;Tab.PLAY->1318.5;Tab.FAV->1568.0;Tab.MINE->1174.7}
   val sr=44100;val dur=0.22;val n=(sr*dur).toInt();val buf=ShortArray(n)
   for(i in 0 until n){val tt=i.toDouble()/sr;val env=exp(-tt*14.0)
    val v=(sin(2*PI*base*tt)*0.55+sin(2*PI*base*2*tt)*0.28+sin(2*PI*base*3*tt)*0.12)*env
    buf[i]=(v*9000).toInt().coerceIn(-32767,32767).toShort()}
   val at=android.media.AudioTrack.Builder()
    .setAudioAttributes(android.media.AudioAttributes.Builder()
     .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
     .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(sr)
     .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
     .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
    .setBufferSizeInBytes(n*2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build()
   at.write(buf,0,n);at.play();Thread.sleep(320);at.release()}
 }}}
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

@Composable fun StarBar(cur:Tab?,on:(Tab)->Unit){
 // 定稿第二版弹跳星尘：悬浮胶囊、选中弹跳放大+星尘爆发+光轨、中央播放悬浮凸起弹跳更高双光轨、点击星光音
 val blue=Color(0xFF4A9BFF);val starPink=Color(0xFFFF7AC6);val un=Color(0xFF8A94B8)
 Box(Modifier.fillMaxWidth().height(100.dp).navigationBarsPadding().padding(horizontal=12.dp)){
  Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp)
   .clip(RoundedCornerShape(28.dp))
   .background(Brush.horizontalGradient(listOf(Color(0xE61A1E3E),Color(0xE62A1A4A),Color(0xE61A1E3E))))
   .border(1.dp,Brush.horizontalGradient(listOf(blue.copy(.55f),starPink.copy(.55f),blue.copy(.35f))),RoundedCornerShape(28.dp)))
  Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp).padding(horizontal=6.dp),
   verticalAlignment=Alignment.CenterVertically){
   Tab.values().forEachIndexed{idx,t->val sel=t==cur
    val scale by animateFloatAsState(if(sel)1.30f else 1f,
     spring(dampingRatio=0.32f,stiffness=Spring.StiffnessMediumLow),label="bounce")
    val lift=remember{Animatable(0f)}
    LaunchedEffect(sel){if(sel){lift.snapTo(0f)
     lift.animateTo(-11f,tween(150,easing=FastOutSlowInEasing))
     lift.animateTo(0f,spring(dampingRatio=0.30f,stiffness=Spring.StiffnessMedium))}}
    if(t==Tab.PLAY){
     Column(Modifier.weight(1f).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally,
      verticalArrangement=Arrangement.Bottom){
      Text(t.label,color=if(sel)starPink else un,fontSize=12.sp,modifier=Modifier.padding(bottom=7.dp))}}
    else{
     Box(Modifier.weight(1f).fillMaxHeight().clickable{NavSound.play(t);on(t)},contentAlignment=Alignment.Center){
      StardustBurst(sel,idx+1)
      if(sel)Box(Modifier.size(width=56.dp,height=58.dp).clip(RoundedCornerShape(20.dp))
       .background(Brush.radialGradient(listOf(blue.copy(.42f),starPink.copy(.22f),Color.Transparent))))
      OrbitRing(sel)
      Column(horizontalAlignment=Alignment.CenterHorizontally,
       modifier=Modifier.offset(y=lift.value.dp).scale(scale)){
       Box{NavGlyph(t,if(sel)starPink else un,sel)
        if(sel)Text("✦",color=Color(0xFFFF9EC7),fontSize=11.sp,
         modifier=Modifier.align(Alignment.TopEnd).offset(x=7.dp,y=(-4).dp))}
       Text(t.label,color=if(sel)Color(0xFFFF9EC7) else un,fontSize=12.sp,lineHeight=14.sp)}}}}}
  // 中央播放：悬浮凸起蓝粉渐变圆，选中弹跳更高+双光轨+星尘；播放中显示暂停
  val playSel=cur==Tab.PLAY
  val playScale by animateFloatAsState(if(playSel)1.22f else 1f,
   spring(dampingRatio=0.28f,stiffness=Spring.StiffnessMediumLow),label="playBounce")
  val playLift=remember{Animatable(0f)}
  LaunchedEffect(playSel){if(playSel){playLift.snapTo(0f)
   playLift.animateTo(-14f,tween(160,easing=FastOutSlowInEasing))
   playLift.animateTo(0f,spring(dampingRatio=0.26f,stiffness=Spring.StiffnessMedium))}}
  Box(Modifier.align(Alignment.TopCenter).size(84.dp),contentAlignment=Alignment.Center){
   StardustBurst(playSel,9)
   OrbitRing(playSel,double=true)
   Text("✦",color=Color(0xFFFF9EC7),fontSize=12.sp,modifier=Modifier.align(Alignment.TopEnd))
   Text("✦",color=blue,fontSize=9.sp,modifier=Modifier.align(Alignment.BottomStart))
   Box(Modifier.offset(y=playLift.value.dp).scale(playScale).size(56.dp).clip(CircleShape)
    .background(Brush.linearGradient(listOf(blue,Color(0xFF7B7CFF),starPink)),CircleShape)
    .border(2.dp,Color.White.copy(.65f),CircleShape)
    .clickable{NavSound.play(Tab.PLAY);on(Tab.PLAY)},contentAlignment=Alignment.Center){
    Canvas(Modifier.size(26.dp)){
     if(Player.playing){
      drawRoundRect(Color.White,Offset(size.width*0.28f,size.height*0.22f),
       androidx.compose.ui.geometry.Size(size.width*0.16f,size.height*0.56f),
       androidx.compose.ui.geometry.CornerRadius(4f,4f))
      drawRoundRect(Color.White,Offset(size.width*0.56f,size.height*0.22f),
       androidx.compose.ui.geometry.Size(size.width*0.16f,size.height*0.56f),
       androidx.compose.ui.geometry.CornerRadius(4f,4f))}
     else{val path=Path().apply{
      moveTo(size.width*0.36f,size.height*0.22f)
      lineTo(size.width*0.80f,size.height*0.50f)
      lineTo(size.width*0.36f,size.height*0.78f);close()}
      drawPath(path,Color.White)}}}}
 }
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
fun srcLabel(s:String)=when(s){"wy"->"网易";"tx"->"QQ";"kg"->"酷狗";"kw"->"酷我";"mg"->"咪咕";else->s}
fun fmt(ms:Long):String{val s=(ms/1000).toInt();return "%d:%02d".format(s/60,s%60)}
val coverCache=object:LinkedHashMap<String,androidx.compose.ui.graphics.ImageBitmap>(32,0.75f,true){
 override fun removeEldestEntry(e:MutableMap.MutableEntry<String,androidx.compose.ui.graphics.ImageBitmap>)=size>120}
val coverUrlCache=object:LinkedHashMap<String,String>(32,0.75f,true){
 override fun removeEldestEntry(e:MutableMap.MutableEntry<String,String>)=size>300}
@Composable fun CoverImage(url:String,modifier:Modifier,song:Song?=null){
 // 封面为空（酷狗搜索/酷我榜单无字段）时自动补图，列表封面饱满显示不留占位
 var realUrl by remember(url,song?.key){mutableStateOf(
  if(MusicApi.validCover(url))url else song?.let{synchronized(coverUrlCache){coverUrlCache[it.key]}}?:"")}
 LaunchedEffect(song?.key){val s=song
  if(s!=null&&realUrl.isEmpty()){
   val u=withContext(Dispatchers.IO){runCatching{MusicApi.cover(s)}.getOrDefault("")}
   if(u.isNotEmpty()){synchronized(coverUrlCache){coverUrlCache[s.key]=u};realUrl=u}}}
 var bmp by remember(realUrl){mutableStateOf(synchronized(coverCache){coverCache[realUrl]})}
 LaunchedEffect(realUrl){if(realUrl.isNotEmpty()&&bmp==null){
  val url=realUrl
  bmp=withContext(Dispatchers.IO){runCatching{
   // 网易原图可超 600KB，旧上限截断 JPEG 导致解码失败无图；取 500 缩略图，上限放宽 2MB
   val u=if(url.contains("music.126.net")&&!url.contains("param="))url+"?param=500y500" else url
   val b=Net.bytes(u,max=2_000_000)
   // 先量尺寸再采样解码：2MB 压缩图可解出上亿像素位图 OOM
   val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
   android.graphics.BitmapFactory.decodeByteArray(b,0,b.size,bounds)
   var sample=1;while(bounds.outWidth/sample>512||bounds.outHeight/sample>512)sample*=2
   android.graphics.BitmapFactory.decodeByteArray(b,0,b.size,
    android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})?.asImageBitmap()
    ?.also{synchronized(coverCache){coverCache[url]=it}}
  }.getOrNull()}}}
 Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF2A1160),Color(0xFF4A0E4E)))),contentAlignment=Alignment.Center){
  if(bmp!=null)Image(bmp!!,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
  else Text("♪",color=Gold,fontSize=22.sp,fontWeight=FontWeight.Bold)}}
@Composable fun Starfield(){
 Canvas(Modifier.fillMaxSize()){for(i in 0 until 220){
  val x=((i*173)%1000)/1000f*size.width;val y=((i*311)%1000)/1000f*size.height
  drawCircle(if(i%3==0)Pink else if(i%3==1)Cyan else Color.White,1f+(i%3),Offset(x,y),alpha=0.25f+(i%5)*0.12f)}}}

@Composable fun SearchGlyph(){Canvas(Modifier.size(21.dp)){
 val w=size.width;val h=size.height;val sw=w*0.09f
 drawCircle(Color.White,w*0.33f,Offset(w*0.42f,h*0.42f),
  style=androidx.compose.ui.graphics.drawscope.Stroke(sw))
 drawLine(Color.White,Offset(w*0.66f,h*0.66f),Offset(w*0.90f,h*0.90f),sw*1.15f,StrokeCap.Round)}}
@Composable fun MicGlyph(){Canvas(Modifier.size(21.dp)){
 val w=size.width;val h=size.height;val sw=w*0.09f
 val stroke=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round)
 // 定稿麦克风：白色描边胶囊 + U 形托架 + 竖杆底座
 drawRoundRect(Color.White,Offset(w*0.36f,h*0.06f),androidx.compose.ui.geometry.Size(w*0.28f,h*0.50f),
  androidx.compose.ui.geometry.CornerRadius(w*0.14f,w*0.14f),style=stroke)
 drawArc(Color.White,15f,150f,false,Offset(w*0.20f,h*0.28f),
  androidx.compose.ui.geometry.Size(w*0.60f,h*0.52f),style=stroke)
 drawLine(Color.White,Offset(w*0.50f,h*0.80f),Offset(w*0.50f,h*0.92f),sw,StrokeCap.Round)
 drawLine(Color.White,Offset(w*0.34f,h*0.94f),Offset(w*0.66f,h*0.94f),sw,StrokeCap.Round)}}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun HomePage(openSearch:()->Unit,openChart:()->Unit,showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 var mode by remember{mutableStateOf("默认")}
 var newSongs by remember{mutableStateOf<List<Song>>(emptyList())}
 var newPage by remember{mutableIntStateOf(0)}
 var loading by remember{mutableStateOf(false)}
 var showAllCat by remember{mutableStateOf(false)}
 var catTick by remember{mutableIntStateOf(0)} // 分类排序刷新（置顶/常用）
 val pickGen=remember{java.util.concurrent.atomic.AtomicInteger(0)} // 连点分类/模式只认最后一次
 LaunchedEffect(Unit){loading=true
  // 新歌速递：按上线日期(publishTime)倒序，池50首，10首/页
  newSongs=withContext(Dispatchers.IO){runCatching{MusicApi.chart("3779629")
   .sortedByDescending{it.publish}.take(50)}.getOrDefault(emptyList())};loading=false}
 // 关键词精准匹配：每类多路风格词合并去重；抖音直接取抖音榜+抖音热歌，不靠泛搜
 val catKeys=mapOf("甜美女声" to listOf("甜美女声","治愈女声"),"DJ" to listOf("DJ舞曲","DJ版"),
  "浪漫情歌" to listOf("浪漫情歌","情歌对唱"),"KTV必点" to listOf("KTV必点","KTV金曲"),
  "粤语" to listOf("粤语经典","粤语金曲"),"快乐时光" to listOf("快乐歌曲","欢快"),
  "抖音" to listOf("抖音热歌","抖音神曲"),"Chill放松" to listOf("Chill放松","慵懒爵士"),
  "图书馆" to listOf("图书馆轻音乐","学习专注"),"深夜EMO" to listOf("深夜EMO","伤感"),
  "深夜电台" to listOf("深夜电台","深夜EMO"),"助眠" to listOf("助眠音乐","睡眠钢琴"),
  "动感健身" to listOf("健身燃脂","跑步节奏"),"洗澡" to listOf("洗澡歌单","浴室哼唱"),
  "电音" to listOf("电音","EDM"),"音乐视频" to listOf("MV热歌"),"好运" to listOf("好运来","吉祥"),
  "通勤必听" to listOf("通勤歌单","开车必听"),"怀旧老歌" to listOf("怀旧老歌","经典老歌"),
  "国风" to listOf("国风","古风"),"欧美" to listOf("欧美热单","Billboard"),
  "说唱" to listOf("说唱","嘻哈"),"轻音乐" to listOf("轻音乐","纯音乐"))
 fun playCategory(catIn:String){val cat=if(catIn=="DJ")"DJ/电音" else catIn
  // 秒转播放界面：先切页显示加载，后台并行搜索解析，绝不阻塞UI等网络
  val gen=pickGen.incrementAndGet();Player.pendingLabel=cat;Player.loading=true;Player.error="";goPlay()
  scope.launch{
  val list=withContext(Dispatchers.IO){runCatching{
   Brain.onCategory(ctx,cat)
   val mc=MusicCats.firstOrNull{it.name==cat}
   val subs=mc?.subs?:emptyList()
   val pool=subs.flatMap{sub->List(when(sub.pri){"P0"->3;"P1"->2;else->1}){sub}}
   val pickedSubs=pool.shuffled().distinct().take(3)
   // 6路关键词+抖音榜全并行，谁快先回，总时间取最慢一路不串行相加
   val keys=pickedSubs.flatMap{listOf(it.main,it.alt)}
   val ex=java.util.concurrent.Executors.newFixedThreadPool(7)
   try{val futs=keys.map{k->ex.submit(java.util.concurrent.Callable{MusicApi.search(k)})}+
    if(cat=="抖音")listOf(ex.submit(java.util.concurrent.Callable{MusicApi.chart("2250011882")})) else emptyList()
    futs.flatMap{runCatching{it.get(15,java.util.concurrent.TimeUnit.SECONDS)}.getOrDefault(emptyList())}
     .distinctBy{it.name+"|"+it.singer}}
   finally{ex.shutdownNow()}}.getOrDefault(emptyList())}
  catTick++
  if(gen!=pickGen.get())return@launch
  if(list.isEmpty()){Player.loading=false;Player.pendingLabel="";showToast("分类加载失败，检查网络")} else{
   val picked=withContext(Dispatchers.IO){Brain.rank(ctx,list,mode)}
   if(gen==pickGen.get())Player.playList(ctx,picked,0)}}}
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
 val baseCats=MusicCats.map{it.name}.filter{it !in listOf("甜美女声","DJ/电音","浪漫情歌","深夜电台")}
 var orderedCats by remember{mutableStateOf(baseCats)}
 var pinnedSet by remember{mutableStateOf<Set<String>>(emptySet())}
 LaunchedEffect(catTick){val r=withContext(Dispatchers.IO){runCatching{
  Brain.sortedCats(ctx,baseCats) to Brain.pinned(ctx)}.getOrNull()}
  if(r!=null){orderedCats=r.first;pinnedSet=r.second}}
 LazyColumn(Modifier.background(Color(0xFF030202))){
  // 主图百分百复制：定稿图 1000502532 整幅裁入（头图+搜索+听歌模式），透明点击区叠在原位置
  item{BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1260f/802f)){
    Image(painterResource(R.drawable.home_top),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
    val W=maxWidth;val H=maxHeight
    Box(Modifier.offset(x=W*0.734f,y=H*0.087f).size(W*0.238f,H*0.144f).clickable{openChart()})
    Box(Modifier.offset(x=W*0.028f,y=H*0.318f).size(W*0.944f,H*0.108f).clickable{openSearch()})
    listOf("默认" to 0.028f,"熟悉" to 0.357f,"新鲜" to 0.673f).forEach{(m,fx)->
     Box(Modifier.offset(x=W*fx,y=H*0.601f).size(W*(if(m=="默认")0.317f else 0.303f),H*0.387f)
      .then(if(mode==m&&m!="默认")Modifier.border(2.dp,Gold,RoundedCornerShape(14.dp)) else Modifier)
      .clickable{mode=m;val gen=pickGen.incrementAndGet()
       Player.pendingLabel=m+"模式";Player.loading=true;Player.error="";goPlay();scope.launch{
      val pool=withContext(Dispatchers.IO){runCatching{MusicApi.chart("3778678")}.getOrDefault(emptyList())}
      if(gen!=pickGen.get())return@launch
      if(pool.isEmpty()){Player.loading=false;Player.pendingLabel="";showToast("加载失败，检查网络")} else{
       val picked=withContext(Dispatchers.IO){Brain.rank(ctx,pool,m)}
       if(gen==pickGen.get())Player.playList(ctx,picked,0)}}})}}}
  // 分类整幅裁入：标题+四张照片卡与定稿图一模一样，透明点击区
  item{BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1260f/746f)){
    Image(painterResource(R.drawable.home_cats),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
    val W=maxWidth;val H=maxHeight
    Box(Modifier.offset(x=W*0.870f,y=H*0.030f).size(W*0.110f,H*0.090f).clickable{showAllCat=!showAllCat})
    listOf("甜美女声" to (0.028f to 0.147f),"DJ" to (0.510f to 0.147f),
     "浪漫情歌" to (0.028f to 0.563f),"深夜电台" to (0.510f to 0.563f)).forEach{(c,pos)->
     Box(Modifier.offset(x=W*pos.first,y=H*pos.second).size(W*0.466f,H*(if(pos.second<0.3f)0.393f else 0.406f))
      .clickable{playCategory(c)})}}}
  // 全部展开：53分类全列（定稿四卡之外49类），定稿图整卡，大小间距按首页4卡；
  // 排序=置顶(后置顶插最前)>常用次数>最近；长按置顶/取消
  if(showAllCat){
   itemsIndexed(orderedCats.chunked(2)){ri,row->
   Row(Modifier.padding(horizontal=11.dp,vertical=3.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
    row.forEach{c->
     val idx=MusicCats.indexOfFirst{it.name==c}+1
     val bgId=remember(c){ctx.resources.getIdentifier("catbg_%02d".format(idx),"drawable",ctx.packageName)}
     Box(Modifier.weight(1f).aspectRatio(522f/258f).clip(RoundedCornerShape(18.dp))
      .border(1.dp,Color.White.copy(.2f),RoundedCornerShape(18.dp))
      .combinedClickable(onClick={playCategory(c)},onLongClick={
       val nowPinned=Brain.togglePin(ctx,c);catTick++
       showToast(if(nowPinned)"已置顶 $c" else "已取消置顶 $c")})) {
      // 53定稿图整卡使用：卡内文字/小图标/箭头已在定稿图上，代码不叠加不乱裁
      if(bgId!=0)Image(painterResource(bgId),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
      if(c in pinnedSet)Text("📌",fontSize=13.sp,modifier=Modifier.align(Alignment.TopEnd).padding(8.dp))}}
    if(row.size==1)Spacer(Modifier.weight(1f))}}}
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
    .clickable{Player.playList(ctx,newSongs,newPage*10+i);goPlay()}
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
 var catalog by remember{mutableStateOf<List<Pair<String,String>>>(MusicApi.chartSources[0].third)}
 val srcLabels=listOf("全部","网易云","QQ音乐","酷狗音乐","酷我音乐")
 LaunchedEffect(srcIdx){chartIdx=0
  if(srcIdx==0){catalog=commonCats.map{it to it}}
  else{val src=MusicApi.chartSources[srcIdx-1];catalog=src.third
   val cat=withContext(Dispatchers.IO){runCatching{MusicApi.chartCatalog(ctx,src.first)}.getOrDefault(emptyList())}
   if(cat.isNotEmpty())catalog=cat}}
 LaunchedEffect(srcIdx,catalog,chartIdx){if(catalog.isEmpty())return@LaunchedEffect;loading=true
  val catName=catalog[chartIdx.coerceIn(0,catalog.size-1)].first
  songs=withContext(Dispatchers.IO){runCatching{
   if(srcIdx==0){
    // 全部：各源同名类目聚合，去重交错
    val perSource=MusicApi.chartSources.map{src->
     val cat=runCatching{MusicApi.chartCatalog(ctx,src.first)}.getOrDefault(src.third)
     val hit=cat.firstOrNull{it.first.contains(catName.removeSuffix("榜"))}?:cat.firstOrNull()
     if(hit==null)emptyList() else runCatching{MusicApi.chartBy(src.first,hit.second)}.getOrDefault(emptyList())}
    val merged=mutableListOf<Song>();val seen=mutableSetOf<String>()
    for(i in 0 until 500)for(list in perSource)if(i<list.size){
     val s=list[i];if(seen.add(s.name+"|"+s.singer))merged+=s}
    merged.take(500)
   }else{
    val src=MusicApi.chartSources[srcIdx-1]
    MusicApi.chartBy(src.first,catalog[chartIdx.coerceIn(0,catalog.size-1)].second)
   }}.getOrDefault(emptyList())}
  loading=false;if(songs.isEmpty())showToast("排行榜加载失败")}
 Column{
  Image(painterResource(R.drawable.chart_head),null,Modifier.fillMaxWidth().aspectRatio(1152f/495f),contentScale=ContentScale.FillBounds)
  Spacer(Modifier.height(12.dp))
  // 第一排：音源切换
  Row(Modifier.padding(horizontal=16.dp).horizontalScroll(rememberScrollState()),
   horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
   Text("音源",color=Color.LightGray,fontSize=14.sp)
   srcLabels.forEachIndexed{i,label->val sel=i==srcIdx
    Box(Modifier.background(if(sel)Brush.linearGradient(listOf(Color(0xFFFFD98A),Gold)) else Brush.linearGradient(listOf(Card,Card)),RoundedCornerShape(22.dp))
     .border(1.dp,if(sel)Gold else Color.White.copy(.2f),RoundedCornerShape(22.dp))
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
   Text("时长",color=Color.Gray,fontSize=12.sp,modifier=Modifier.width(44.dp),textAlign=TextAlign.End)}
  if(loading)Text("加载中…",color=Cyan,modifier=Modifier.padding(20.dp))
  LazyColumn{itemsIndexed(songs){i,s->
   Row(Modifier.fillMaxWidth().clickable{Player.playList(ctx,songs,i);goPlay()}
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

@Composable fun SearchPage(onBack:()->Unit,showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 var query by remember{mutableStateOf("")}
 var results by remember{mutableStateOf<List<Song>>(emptyList())}
 var searched by remember{mutableStateOf(false)}
 var loading by remember{mutableStateOf(false)}
 var hot by remember{mutableStateOf<List<Song>>(emptyList())}
 var history by remember{mutableStateOf<List<String>>(Store.history(ctx))}
 val focus=remember{FocusRequester()};val keyboard=LocalSoftwareKeyboardController.current
 LaunchedEffect(Unit){launch{repeat(6){delay(if(it==0)120 else 250);runCatching{focus.requestFocus()};keyboard?.show()}}
  hot=withContext(Dispatchers.IO){runCatching{MusicApi.chart("3778678").take(10)}.getOrDefault(emptyList())}}
 fun doSearch(q:String){if(q.isBlank())return;query=q;loading=true;searched=true
  Store.addHistory(ctx,q);history=Store.history(ctx)
  scope.launch{results=withContext(Dispatchers.IO){runCatching{MusicApi.search(q)}.getOrDefault(emptyList())}
   loading=false;if(results.isEmpty())showToast("没搜到，换个关键词")}}
 val voice=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
  val t=r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
  if(!t.isNullOrBlank())doSearch(t)}
 Box{Starfield()
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){
  // 热门搜索最顶部，与搜索框拉开距离
  Row(Modifier.padding(start=20.dp,end=20.dp,top=16.dp),verticalAlignment=Alignment.CenterVertically){
    Text("🔥 热门搜索",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
    Text("换一批 ⟳",color=Color(0xFFB9A8FF),fontSize=16.sp,modifier=Modifier.clickable{hot=hot.shuffled()})}
   Spacer(Modifier.height(12.dp))
  (0 until 5).forEach{ri->Row(Modifier.padding(horizontal=16.dp,vertical=2.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
   listOf(ri,ri+5).forEach{idx->val s=hot.getOrNull(idx)
    if(s==null){Spacer(Modifier.weight(1f));return@forEach}
    Row(Modifier.weight(1f).clickable{doSearch(s.name)}.padding(horizontal=6.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
     Text("${idx+1}",color=if(idx==0)Color(0xFFFF3B5C) else if(idx==1)Color(0xFFFF7A3B) else if(idx<5)Pink else Color(0xFF8A7DFF),fontWeight=FontWeight.Bold,fontSize=18.sp,modifier=Modifier.width(28.dp))
     Text(s.name+(if(idx==0)" 🔥" else if(idx==1)" ▲热" else ""),color=Color.White,fontSize=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}}
   }}
  Spacer(Modifier.height(36.dp)) // 拉开距离
   Row(Modifier.padding(horizontal=16.dp).fillMaxWidth()
    .background(Brush.linearGradient(listOf(Color(0xFF1A0E4E),Color(0xFF3A0E4E))),RoundedCornerShape(30.dp)).border(2.dp,Brush.linearGradient(listOf(Cyan,Pink)),RoundedCornerShape(30.dp)).padding(horizontal=8.dp,vertical=4.dp),
    verticalAlignment=Alignment.CenterVertically){
    Text("🔍",fontSize=20.sp)
    TextField(value=query,onValueChange={query=it},modifier=Modifier.weight(1f).focusRequester(focus),
     placeholder={Text("搜索歌曲、歌手、专辑",color=Color.Gray)},singleLine=true,
     colors=TextFieldDefaults.colors(focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,
      focusedTextColor=Color.White,unfocusedTextColor=Color.White,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
    Text("🎤",fontSize=20.sp,modifier=Modifier.clip(CircleShape).background(Pink.copy(.85f),CircleShape).padding(8.dp).clickable{
     runCatching{voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN")})}.onFailure{showToast("语音搜索不可用")}})
    Spacer(Modifier.width(8.dp))
    Box(Modifier.background(Brush.linearGradient(listOf(Pink,Color(0xFF8A4DFF))),RoundedCornerShape(22.dp))
     .clickable{doSearch(query)}.padding(horizontal=20.dp,vertical=10.dp)){
     Text("搜索",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold)}}
   Spacer(Modifier.height(16.dp))
  Row(Modifier.padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically){
    Text("◷ 搜索历史",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
    Text("🗑",fontSize=18.sp,modifier=Modifier.clickable{Store.clearHistory(ctx);history=emptyList()})}
   Spacer(Modifier.height(10.dp))
   FlowRowChips(history){doSearch(it)}
   Spacer(Modifier.height(18.dp))
  if(searched){
   Row(Modifier.padding(horizontal=20.dp,vertical=8.dp)){Text(if(loading)"搜索中…" else "歌曲结果 ♪",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));if(!loading)Text("共 ${results.size} 首",color=Color(0xFFB9A8FF),fontSize=14.sp)}
   results.forEach{s->SongRow(s){Player.playList(ctx,results,results.indexOf(s));goPlay()}}
  }
  Spacer(Modifier.height(24.dp))
 }}
}
@Composable fun FlowRowChips(items:List<String>,onClick:(String)->Unit){
 Column(Modifier.padding(horizontal=16.dp)){
  items.chunked(3).forEach{row->Row(horizontalArrangement=Arrangement.spacedBy(10.dp),modifier=Modifier.padding(vertical=4.dp)){
   row.forEach{h->Box(Modifier.background(Color(0xFF1A1440),RoundedCornerShape(18.dp)).border(1.dp,Color(0xFF6A5ACD),RoundedCornerShape(18.dp)).clickable{onClick(h)}.padding(horizontal=16.dp,vertical=8.dp)){
    Text(h,color=Color.LightGray,fontSize=15.sp)}}}}}}

@Composable fun LibraryPage(isDownload:Boolean,showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current
 var songs by remember{mutableStateOf<List<Song>>(if(isDownload)Store.downloads(ctx) else Store.fav(ctx))}
 var query by remember{mutableStateOf("")}
 var batch by remember{mutableStateOf(false)}
 val shown=songs.filter{query.isBlank()||it.name.contains(query,true)||it.singer.contains(query,true)}
 Column{
  Row(Modifier.padding(start=16.dp,end=8.dp,top=14.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Text(if(isDownload)"下载" else "收藏",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold)
     Text("  ●",color=Pink,fontSize=10.sp)}
    Text(if(isDownload)"本地已下载歌曲" else "本地收藏歌曲",color=Color(0xFFB9A8FF),fontSize=13.sp)}
   Box(Modifier.size(38.dp).clip(CircleShape).border(1.dp,Color.White.copy(.35f),CircleShape)
    .clickable{if(isDownload)batch=!batch},contentAlignment=Alignment.Center){
    Text("···",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)}}
  Spacer(Modifier.height(12.dp))
  Box(Modifier.padding(horizontal=14.dp).fillMaxWidth().height(138.dp).clip(RoundedCornerShape(22.dp))
   .border(1.dp,Pink.copy(.65f),RoundedCornerShape(22.dp))){
   Image(painterResource(if(isDownload)R.drawable.down_card else R.drawable.fav_card),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
   Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF12082E),Color(0x8812082E),Color.Transparent))))
   Column(Modifier.padding(18.dp)){
    Box(Modifier.size(38.dp).clip(CircleShape).background(Pink.copy(.25f),CircleShape)
     .border(1.dp,Pink.copy(.7f),CircleShape),contentAlignment=Alignment.Center){
     Text(if(isDownload)"↓" else "♡",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)}
    Spacer(Modifier.height(8.dp))
    Text(if(isDownload)"我的下载" else "我的收藏",color=Color.White,fontSize=25.sp,fontWeight=FontWeight.Bold)
    Text("${songs.size} 首",color=Color.White.copy(.9f),fontSize=14.sp)
    Text(if(isDownload)"把喜欢的歌，下载到本地" else "把喜欢的歌，留在这里",color=Color(0xFFE8D9FF),fontSize=13.sp)}}
  Spacer(Modifier.height(14.dp))
  TextField(value=query,onValueChange={query=it},modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth(),
   placeholder={Text(if(isDownload)"搜索下载的音乐" else "搜索收藏的音乐",color=Color.Gray)},singleLine=true,
   colors=TextFieldDefaults.colors(focusedContainerColor=Card,unfocusedContainerColor=Card,focusedTextColor=Color.White,unfocusedTextColor=Color.White,
    focusedIndicatorColor=Pink,unfocusedIndicatorColor=Color.Transparent))
  if(batch&&isDownload)Row(Modifier.padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Button(onClick={songs.forEach{Store.downloadFile(ctx,it).delete();val u=Store.downloadUri(ctx,it);if(u.isNotEmpty())runCatching{android.provider.DocumentsContract.deleteDocument(ctx.contentResolver,Uri.parse(u))};Store.clearDownloadUri(ctx,it)};songs=emptyList();Store.setDownloads(ctx,emptyList());batch=false;showToast("已批量删除")}){Text("批量删除全部")}
   OutlinedButton(onClick={batch=false}){Text("取消")}}
  Spacer(Modifier.height(8.dp))
  if(shown.isEmpty())Text("暂无歌曲",color=Color.Gray,fontSize=18.sp,modifier=Modifier.padding(24.dp))
  LazyColumn{items(shown){s->SongRow(s,trailing={
    Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
     songs=songs.filter{it.key!=s.key}
     if(isDownload){Store.downloadFile(ctx,s).delete();val u=Store.downloadUri(ctx,s);if(u.isNotEmpty())runCatching{android.provider.DocumentsContract.deleteDocument(ctx.contentResolver,Uri.parse(u))};Store.clearDownloadUri(ctx,s);Store.setDownloads(ctx,songs)}else Store.setFav(ctx,songs)
     showToast("已移除")}.padding(start=10.dp))}){
   Player.playList(ctx,shown,shown.indexOf(s));goPlay()}}}
 }
}

@Composable fun PlaylistsPage(showToast:(String)->Unit,goPlay:()->Unit){
 val ctx=LocalContext.current
 var lists by remember{mutableStateOf<List<Playlist>>(Store.playlists(ctx))}
 var openIdx by remember{mutableIntStateOf(-1)}
 var newName by remember{mutableStateOf("")}
 var showNew by remember{mutableStateOf(false)}
 if(openIdx in lists.indices){
  val pl=lists[openIdx]
  Column{Row(verticalAlignment=Alignment.CenterVertically){
    Text("‹",color=Cyan,fontSize=34.sp,modifier=Modifier.clickable{openIdx=-1}.padding(horizontal=16.dp))
    Title(pl.name,"${pl.songs.size} 首")}
   if(pl.songs.isEmpty())Text("歌单是空的，播放页点＋加入",color=Color.Gray,modifier=Modifier.padding(24.dp))
   LazyColumn{items(pl.songs){s->SongRow(s,trailing={
     Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
      pl.songs.removeAll{it.key==s.key};Store.setPlaylists(ctx,lists);lists=Store.playlists(ctx)}.padding(start=10.dp))}){
    Player.playList(ctx,pl.songs,pl.songs.indexOf(s));goPlay()}}}}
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
  LazyColumn{itemsIndexed(lists){i,pl->
   Row(Modifier.padding(horizontal=16.dp,vertical=6.dp).fillMaxWidth().background(Card,RoundedCornerShape(24.dp)).clickable{openIdx=i}.padding(18.dp),
    verticalAlignment=Alignment.CenterVertically){
    Text("♪",color=Cyan,fontSize=30.sp);Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)){Text(pl.name,color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
     Text("${pl.songs.size} 首",color=Color.LightGray,fontSize=14.sp)}
    Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
     lists=lists.filterIndexed{idx,_->idx!=i};Store.setPlaylists(ctx,lists);showToast("歌单已删除")})}}}}
 if(showNew)AlertDialog(onDismissRequest={showNew=false},title={Text("新建歌单")},
  text={TextField(value=newName,onValueChange={newName=it},placeholder={Text("歌单名")})},
  confirmButton={Button(onClick={if(newName.isNotBlank()){lists=lists+Playlist(newName.trim(),mutableListOf())
    Store.setPlaylists(ctx,lists);newName="";showNew=false}}){Text("创建")}},
  dismissButton={OutlinedButton(onClick={showNew=false}){Text("取消")}})
}

@Composable fun SourcesPage(showToast:(String)->Unit){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 var sources by remember{mutableStateOf<List<LxSource>>(emptyList())}
 LaunchedEffect(Unit){sources=withContext(Dispatchers.IO){LxEngine.sources(ctx)}}
 var url by remember{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri?->
  if(uri!=null){busy=true;scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{
    // 有上限读：选错大文件旧版 readText 全文进内存 OOM 闪退
    val bytes=ctx.contentResolver.openInputStream(uri)?.use{ins->
     val out=java.io.ByteArrayOutputStream();val buf=ByteArray(65536)
     while(true){val n=ins.read(buf);if(n<0)break;out.write(buf,0,n)
      require(out.size()<=2_000_000){"音源脚本过大（超过2MB）"}};out.toByteArray()}?:ByteArray(0)
    LxEngine.importScript(ctx,String(bytes,Charsets.UTF_8),"本地")}}
   sources=withContext(Dispatchers.IO){LxEngine.sources(ctx)};busy=false
   showToast(r.fold({"已导入 ${it.name}"},{"导入失败：${it.message}"}))}}}
 Column{Title("音源导入管理","落雪音源 · 在线 / 本地")
  Text(LxEngine.status,color=Cyan,modifier=Modifier.padding(horizontal=20.dp))
  Spacer(Modifier.height(12.dp))
  TextField(value=url,onValueChange={url=it},modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth(),
   placeholder={Text("在线导入：粘贴音源脚本链接",color=Color.Gray)},singleLine=true,
   colors=TextFieldDefaults.colors(focusedContainerColor=Card,unfocusedContainerColor=Card,focusedTextColor=Color.White,unfocusedTextColor=Color.White,
    focusedIndicatorColor=Pink,unfocusedIndicatorColor=Color.Transparent))
  Row(Modifier.padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Button(enabled=!busy&&url.isNotBlank(),onClick={busy=true;scope.launch{
    val r=withContext(Dispatchers.IO){runCatching{LxEngine.importOnline(ctx,url)}}
    sources=withContext(Dispatchers.IO){LxEngine.sources(ctx)};busy=false;showToast(r.fold({"已导入 ${it.name}"},{"导入失败：${it.message}"}))}}){Text("在线导入")}
   Button(enabled=!busy,onClick={picker.launch(arrayOf("*/*"))}){Text("本地导入")}}
  if(busy)Text("导入中…",color=Cyan,modifier=Modifier.padding(horizontal=20.dp))
  LazyColumn{items(sources){s->
   Row(Modifier.padding(horizontal=16.dp,vertical=6.dp).fillMaxWidth().background(Card,RoundedCornerShape(24.dp)).padding(18.dp),
    verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){Text(s.name,color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
     Text("${s.author} ${s.version}",color=Color.LightGray,fontSize=14.sp)}
    Switch(checked=s.enabled,onCheckedChange={v->scope.launch{
     sources=withContext(Dispatchers.IO){s.enabled=v;LxEngine.saveSources(ctx,sources);LxEngine.sources(ctx)}}})
    Text("✕",color=Color.Gray,fontSize=20.sp,modifier=Modifier.clickable{
     scope.launch{sources=withContext(Dispatchers.IO){LxEngine.delete(ctx,s);LxEngine.sources(ctx)}
      showToast("音源已删除")}}.padding(start=8.dp))}}}
 }
}

@Composable fun MinePage(openPlaylists:()->Unit,openSources:()->Unit,showToast:(String)->Unit){
 val ctx=LocalContext.current
 var quality by remember{mutableStateOf(Store.getStr(ctx,"quality","320k"))}
 LazyColumn{
  item{
   Row(Modifier.padding(start=16.dp,end=16.dp,top=14.dp),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){
     Text("我的",fontSize=34.sp,fontWeight=FontWeight.Bold,style=TextStyle(brush=Brush.linearGradient(listOf(Cyan,Pink))))
     Text("MY MUSIC · 音乐让生活更动听",color=Color(0xFFB9A8FF),fontSize=11.sp,letterSpacing=1.sp)}
    Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp,Cyan.copy(.6f),CircleShape),contentAlignment=Alignment.Center){
     Text("⚙",color=Cyan,fontSize=20.sp)}}
   Spacer(Modifier.height(12.dp))
   Box(Modifier.padding(horizontal=14.dp).fillMaxWidth().aspectRatio(1083f/327f).clip(RoundedCornerShape(22.dp))
    .border(1.dp,Pink.copy(.55f),RoundedCornerShape(22.dp))){
    Image(painterResource(R.drawable.mine_profile),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)}
   Spacer(Modifier.height(12.dp))
   Row(Modifier.padding(horizontal=14.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
    .background(Color(0xCC171233)).border(1.dp,Color.White.copy(.15f),RoundedCornerShape(18.dp)).padding(vertical=14.dp)){
    val mineStats=remember{listOf(Store.fav(ctx).size to "收藏歌曲",Store.downloads(ctx).size to "下载歌曲",Store.playlists(ctx).size to "我的歌单")}
    mineStats.forEachIndexed{i,(n,t)->
     if(i>0)Box(Modifier.width(1.dp).height(36.dp).background(Color.White.copy(.18f)))
     Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
      Text("$n",color=Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold)
      Text(t,color=Color(0xFFB9A8FF),fontSize=12.sp)}}}
   Spacer(Modifier.height(14.dp))}
  item{MineRow("音源导入管理","在线 / 本地"){openSources()}}
  item{MineRow("我的歌单","自建歌单"){openPlaylists()}}
  item{MineRow("音效设置","${Player.effect.label} · ${Player.headphone.label}"){showToast("在播放页点音效切换")}}
  item{Column(Modifier.padding(horizontal=16.dp,vertical=6.dp).fillMaxWidth().background(Card,RoundedCornerShape(24.dp)).padding(18.dp)){
   Text("播放设置 · 音质",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.height(10.dp))
   Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){listOf("128k","320k","flac").forEach{q->val sel=quality==q
    Box(Modifier.background(if(sel)Brush.linearGradient(listOf(Pink,Cyan)) else Brush.linearGradient(listOf(Color(0xFF241A4D),Color(0xFF241A4D))),RoundedCornerShape(18.dp))
     .clickable{quality=q;Store.putStr(ctx,"quality",q);showToast("音质 $q")}.padding(horizontal=18.dp,vertical=9.dp)){
     Text(q,color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold)}}}}}
  item{var dlDir by remember{mutableStateOf(Store.downloadDirUri(ctx))}
   val dirPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri:Uri?->
    if(uri!=null){runCatching{ctx.contentResolver.takePersistableUriPermission(uri,
     android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}
     Store.setDownloadDirUri(ctx,uri.toString());dlDir=uri.toString();showToast("下载目录已设置")}}
   MineRow("下载设置",if(dlDir.isEmpty())"默认手机主目录 Wmusic 文件夹 · 点选改目录" else "本地磁盘目录："+Uri.decode(dlDir).substringAfterLast(':')){dirPicker.launch(null)}}
  item{MineRow("皮肤切换","星光（金色国风/简约星河后续）"){showToast("当前星光皮肤")}}
  item{var brainBusy by remember{mutableStateOf(false)}
   val scope=rememberCoroutineScope()
   val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri:Uri?->
    if(uri!=null){brainBusy=true;scope.launch{
     val ok=withContext(Dispatchers.IO){runCatching{
      ctx.contentResolver.openOutputStream(uri)?.use{it.write(Brain.export(ctx).toByteArray(Charsets.UTF_8))};true}.getOrDefault(false)}
     brainBusy=false;showToast(if(ok)"AI大脑备份完成（收藏+记忆+分类习惯）" else "备份失败")}}}
   val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri?->
    if(uri!=null){brainBusy=true;scope.launch{
     val r=withContext(Dispatchers.IO){runCatching{
      val text=ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use{r->
       val sb=StringBuilder();val buf=CharArray(16384)
       while(true){val n=r.read(buf);if(n<0)break;sb.append(buf,0,n)
        require(sb.length<=10_000_000){"备份文件过大"}};sb.toString()}?:""
      Brain.import(ctx,text)}}
     brainBusy=false;showToast(r.fold({it},{"还原失败：${it.message}"}))}}}
   Column(Modifier.padding(horizontal=14.dp,vertical=5.dp).fillMaxWidth().background(Color(0xCC171233),RoundedCornerShape(20.dp))
    .border(1.dp,Gold.copy(.5f),RoundedCornerShape(20.dp)).padding(horizontal=16.dp,vertical=14.dp)){
    Text("🧠 音乐AI大脑",color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)
    Text("私有数据库记忆 · 清缓存不删",
     color=Color(0xFFB9A8FF),fontSize=13.sp)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Box(Modifier.background(Brush.linearGradient(listOf(Pink,Cyan)),RoundedCornerShape(16.dp))
      .clickable(enabled=!brainBusy){exporter.launch("wmusic-ai-brain-backup.json")}
      .padding(horizontal=18.dp,vertical=9.dp)){
      Text("备份",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}
     Box(Modifier.background(Color(0xFF241A4D),RoundedCornerShape(16.dp))
      .border(1.dp,Color.White.copy(.25f),RoundedCornerShape(16.dp))
      .clickable(enabled=!brainBusy){importer.launch(arrayOf("application/json","*/*"))}
      .padding(horizontal=18.dp,vertical=9.dp)){
      Text("还原",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.Bold)}
     if(brainBusy)Text("处理中…",color=Cyan,fontSize=14.sp,modifier=Modifier.align(Alignment.CenterVertically))}}}
  item{val crash=remember{runCatching{java.io.File(ctx.filesDir,"crash.log").inputStream().use{ins->
     val b=ByteArray(4000);var n=0;while(n<4000){val r=ins.read(b,n,4000-n);if(r<0)break;n+=r}
     String(b,0,n,Charsets.UTF_8)}}.getOrDefault("")}
   val stage=Stage.tail(ctx,1)
   MineRow("关于","万律归宗 0.3.38"+if(crash.isNotEmpty())" · 有崩溃日志" else if(stage.isNotEmpty())" · $stage" else ""){
    showToast(if(crash.isNotEmpty())crash.take(300) else "万律归宗 0.3.38\n"+Stage.tail(ctx,6))}}
 }
}
@Composable fun MineRow(t:String,s:String,onClick:()->Unit){
 Row(Modifier.padding(horizontal=14.dp,vertical=5.dp).fillMaxWidth().background(Color(0xCC171233),RoundedCornerShape(20.dp))
  .border(1.dp,Color.White.copy(.12f),RoundedCornerShape(20.dp)).clickable{onClick()}.padding(horizontal=16.dp,vertical=14.dp),
  verticalAlignment=Alignment.CenterVertically){
  Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Pink.copy(.5f),Cyan.copy(.25f))),CircleShape)
   .border(1.dp,Pink.copy(.6f),CircleShape),contentAlignment=Alignment.Center){
   Text(when(t){"音源导入管理"->"▣";"我的歌单"->"♪";"音效设置"->"𝄜";"下载设置"->"↓";"皮肤切换"->"🎨";else->"ⓘ"},color=Color.White,fontSize=18.sp)}
  Spacer(Modifier.width(14.dp))
  Column(Modifier.weight(1f)){Text(t,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)
   Text(s,color=Color(0xFFB9A8FF),fontSize=13.sp)}
  Text("›",color=Color.LightGray,fontSize=24.sp)}}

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

@Composable fun Particles(playing:Boolean){
 val t by rememberInfiniteTransition(label="p").animateFloat(0f,(2*PI).toFloat(),
  infiniteRepeatable(tween(if(playing)6000 else 20000, easing=LinearEasing),RepeatMode.Restart),label="t")
 Canvas(Modifier.fillMaxSize()){
  val cx=size.width/2;val cy=size.height/2
  for(i in 0 until 140){
   val seed=i*137.5f;val ang=seed+t*(0.3f+(i%5)*0.08f)
   val rad=(30+ (i*53)%170) * (1f+0.12f*sin(t*2+i))
   val x=cx+cos(ang)*rad*size.width/420f;val y=cy+sin(ang)*rad*size.height/420f
   val r=2f+(i%4)*1.6f
   drawCircle(if(i%3==0)Pink else if(i%3==1)Cyan else Gold,r,Offset(x,y),alpha=0.35f+0.6f*abs(sin(t+i)))}
  drawCircle(Brush.radialGradient(listOf(Pink.copy(.55f),Cyan.copy(.25f),Color.Transparent)),size.minDimension/2.4f,Offset(cx,cy))
 }
}

@Composable fun PlayPage(showToast:(String)->Unit){
 val ctx=LocalContext.current
 val song=Player.current
 var showFx by remember{mutableStateOf(false)}
 var showQueue by remember{mutableStateOf(false)}
 var showAdd by remember{mutableStateOf(false)}
 var drag by remember{mutableFloatStateOf(0f)}
 var dragSwitched by remember{mutableStateOf(false)}
 val lines=remember(Player.lyricText){parseLyric(Player.lyricText)}
 val curLine=lines.indexOfLast{it.timeMs<=Player.position}
 // 封面补图：酷狗搜索/酷我榜单无封面字段，进播放页异步补（专辑接口/跨源匹配），补到自动换上
 var coverUrl by remember(song?.key){mutableStateOf(if(song!=null&&MusicApi.validCover(song.cover))song.cover else "")}
 LaunchedEffect(song?.key){val s=song
  if(s!=null&&coverUrl.isEmpty())coverUrl=withContext(Dispatchers.IO){runCatching{MusicApi.cover(s)}.getOrDefault("")}}
 Box(Modifier.fillMaxSize()){
  Image(painterResource(R.drawable.play_bg),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
  Box(Modifier.fillMaxSize().background(Color.Black.copy(.45f)))
 // 按屏高分配：歌词区固定 148dp 永不被挤压截断，封面高度吃剩余空间（定稿比例约 1.3~1.4）
 BoxWithConstraints(Modifier.fillMaxSize()){
 val coverH=(maxHeight-444.dp).coerceIn(150.dp,252.dp)
 Column(Modifier.fillMaxSize().padding(horizontal=16.dp)
  // 整页上下滑切歌（参考汽水）：滑过阈值立即切，不等松手；歌词列表禁用手动滚动只自动滚，不抢手势
  .pointerInput(Unit){detectVerticalDragGestures(
   onDragStart={drag=0f;dragSwitched=false},
   onDragEnd={drag=0f;dragSwitched=false},
   onDragCancel={drag=0f;dragSwitched=false},
   onVerticalDrag={change,dy->change.consume();drag+=dy
    if(!dragSwitched&&drag<-110){dragSwitched=true;Player.next()}
    else if(!dragSwitched&&drag>110){dragSwitched=true;Player.prev()}})},
  horizontalAlignment=Alignment.CenterHorizontally){
  Spacer(Modifier.height(6.dp))
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Text("‹",color=Color.White,fontSize=30.sp,modifier=Modifier.weight(1f))
   Box(Modifier.background(Color.Black.copy(.45f),RoundedCornerShape(20.dp)).border(1.dp,Color.White.copy(.3f),RoundedCornerShape(20.dp))
    .padding(horizontal=16.dp,vertical=5.dp)){Text("···  正在播放  ⌄",color=Color.White,fontSize=13.sp)}
   Text("⋮  ⤢",color=Color.White,fontSize=20.sp,modifier=Modifier.weight(1f),textAlign=TextAlign.End)}
  Spacer(Modifier.height(6.dp))
  // 定稿：大标题左对齐渐变，歌手|专辑，徽章行
  Column(Modifier.fillMaxWidth()){
   Text(Player.pendingLabel.ifEmpty{song?.name?:"还没播放"},fontSize=36.sp,fontWeight=FontWeight.Bold,lineHeight=40.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
    style=TextStyle(brush=Brush.linearGradient(listOf(Color.White,Color(0xFF9FE8FF),Cyan))))
   Spacer(Modifier.height(4.dp))
   Row(verticalAlignment=Alignment.CenterVertically){
    Text(if(Player.pendingLabel.isNotEmpty())"正在为你选歌…" else song?.singer?:"去主页选分类，或搜索歌曲",color=Color(0xFFBFEFFF),fontSize=17.sp,fontWeight=FontWeight.Bold,
     maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
    if(song!=null&&song.album.isNotEmpty())Text("  |  ${song.album}",color=Color.LightGray,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
   if(song!=null)Row(Modifier.padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
    Box(Modifier.background(Cyan.copy(.18f),RoundedCornerShape(14.dp)).border(1.dp,Cyan,RoundedCornerShape(14.dp))
     .padding(horizontal=12.dp,vertical=4.dp)){
     Text(if(song.qualities.contains("flac"))"Hi-Res  𝄜" else "标准音质  𝄜",color=Color(0xFFBFEFFF),fontSize=13.sp,fontWeight=FontWeight.Bold)}
    Box(Modifier.background(Pink.copy(.18f),RoundedCornerShape(14.dp)).border(1.dp,Pink,RoundedCornerShape(14.dp))
     .padding(horizontal=12.dp,vertical=4.dp)){
     Text("✦ ${Player.effect.label}",color=Color(0xFFFFC7F2),fontSize=13.sp,fontWeight=FontWeight.Bold)}
    Spacer(Modifier.weight(1f))
    Text(if(song.duration>0)fmt(song.duration*1000L) else "",color=Color.LightGray,fontSize=13.sp)}}
  Spacer(Modifier.height(8.dp))
  // 定稿封面：宽幅图+底部频谱，高度按屏高自适应，歌词区不被挤压
  Box(Modifier.fillMaxWidth().height(coverH).clip(RoundedCornerShape(20.dp)).border(1.dp,Pink.copy(.65f),RoundedCornerShape(24.dp))
   .background(Brush.radialGradient(listOf(Color(0xFF2A1160),Bg))),contentAlignment=Alignment.Center){
   // 真实封面干净显示（coverUrl 含补图结果），粒子只作无封面时的星光封面，不叠加遮挡专辑图
   if(coverUrl.isNotEmpty())CoverImage(coverUrl,Modifier.fillMaxSize())
   else{Particles(Player.playing)
    Text("♪",color=Color.White,fontSize=72.sp,fontWeight=FontWeight.Bold)}
   // 加载/错误提示放封面左上角标，不占歌词行高（旧版挤进歌词区成第一行）
   if(Player.loading||Player.error.isNotEmpty())
    Text(if(Player.loading)"加载中…" else Player.error,color=if(Player.loading)Gold else Color(0xFFFF7A7A),
     fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
     modifier=Modifier.align(Alignment.TopStart).padding(12.dp)
      .background(Color.Black.copy(.55f),RoundedCornerShape(10.dp)).padding(horizontal=8.dp,vertical=3.dp))
   // 定稿：封面底部频谱条（青→粉）+右上360°
   Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp),
    horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Bottom){
    (0 until 44).forEach{i->val h=if(Player.playing)10+((i*29)%34) else 8
     Box(Modifier.width(3.dp).height(h.dp).background(if(i<22)Cyan.copy(.85f) else Pink.copy(.85f),RoundedCornerShape(2.dp)))}}
   Text("360°",color=Color.White.copy(.9f),fontSize=12.sp,fontWeight=FontWeight.Bold,
    modifier=Modifier.align(Alignment.TopEnd).padding(12.dp)
     .border(1.dp,Pink.copy(.7f),RoundedCornerShape(12.dp)).padding(horizontal=8.dp,vertical=2.dp))}
  Canvas(Modifier.fillMaxWidth().height(16.dp)){val path=androidx.compose.ui.graphics.Path()
   for(x in 0..size.width.toInt() step 8){val y=size.height/2+kotlin.math.sin(x/46f)*5f
    if(x==0)path.moveTo(0f,y) else path.lineTo(x.toFloat(),y)}
   drawPath(path,Brush.horizontalGradient(listOf(Cyan,Pink)),style=androidx.compose.ui.graphics.drawscope.Stroke(2.4f))}
  // 歌词区定稿：五句窗口居中，当前句大字发光；固定 148dp，五句完整显示不截断
  // （旧版 weight(1f) 被封面挤到约 110dp，当前句只露半行；收藏/下载在控制栏，定稿无右侧列）
  Box(Modifier.fillMaxWidth().height(148.dp)){
   if(lines.isEmpty())Text(if(song==null)"" else "暂无歌词",color=Color.Gray,fontSize=17.sp,modifier=Modifier.align(Alignment.Center))
   else Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,
    verticalArrangement=Arrangement.Center){
    val center=if(curLine>=0)curLine else 0
    for(off in -2..2){
     val idx=center+off
     // 占位行高固定：句数不足时不跳动，五句总高恒定
     Box(Modifier.fillMaxWidth().height(when(off){0->38.dp;-1,1->26.dp;else->22.dp}),
      contentAlignment=Alignment.Center){
      if(idx in lines.indices)
      Text(lines[idx].text,textAlign=TextAlign.Center,maxLines=1,overflow=TextOverflow.Ellipsis,
       color=when(off){0->Color.White;-2->Color(0xFF5E7FC8);-1->Color(0xFF9A7FE8);1->Color(0xFFFF8FE8);else->Color(0xFF8A6FC8)},
       fontSize=when(off){0->24.sp;-1,1->16.sp;else->14.sp},
       fontWeight=if(off==0)FontWeight.Bold else FontWeight.Normal,
       lineHeight=when(off){0->28.sp;else->19.sp})}}}}
  }
  // 进度条定稿：青→粉细线+发光圆点在轨上，剩余时间右上，当前/总时长在线下方
  // （旧版 Material3 Slider 竖条滑块与粗轨错位、圆点在轨尾，与定稿不符）
  Column(Modifier.fillMaxWidth()){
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
  // 新定稿控制栏：音效/随机/收藏/大播放圆/下载/队列
  Row(Modifier.fillMaxWidth().padding(bottom=14.dp,top=2.dp),
   verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
   Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.clickable{showFx=true}.padding(horizontal=4.dp)){
    Text("𝄜✦",color=Cyan,fontSize=21.sp,fontWeight=FontWeight.Bold)
    Text("音效",color=Color.White,fontSize=11.sp)}
   Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.clickable{
     showToast(Player.cycleMode().label)}.padding(horizontal=2.dp)){
    Text(Player.mode.icon,color=Color(0xFFBFEFFF),fontSize=21.sp,fontWeight=FontWeight.Bold)
    Text(Player.mode.label.removeSuffix("播放").removeSuffix("循环").ifEmpty{Player.mode.label},
     color=Color.White,fontSize=11.sp)}
   var isFav2 by remember(song?.key){mutableStateOf(false)}
   LaunchedEffect(song?.key){val k=song?.key;isFav2=k!=null&&withContext(Dispatchers.IO){
    runCatching{Store.fav(ctx).any{it.key==k}}.getOrDefault(false)}}
   val favScope=rememberCoroutineScope()
   Text(if(isFav2)"♥" else "♡",color=Pink,fontSize=28.sp,modifier=Modifier.clickable{
    if(song!=null){val target=!isFav2;isFav2=target;favScope.launch{withContext(Dispatchers.IO){
     val l=Store.fav(ctx);if(target){if(l.none{it.key==song.key})l.add(0,song)} else l.removeAll{it.key==song.key}
     Store.setFav(ctx,l)};showToast(if(target)"已收藏" else "已取消收藏")}}})
   Box(Modifier.size(64.dp).clip(CircleShape).background(Color.Black.copy(.55f),CircleShape)
    .border(2.dp,Brush.linearGradient(listOf(Cyan,Pink)),CircleShape)
    .clickable{if(song==null)showToast("先选一首歌") else Player.toggle()},contentAlignment=Alignment.Center){
    Text(if(Player.playing)"❚❚" else "▶",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold)}
   Text("↓",color=Color(0xFFBFEFFF),fontSize=26.sp,fontWeight=FontWeight.Bold,
    modifier=Modifier.clickable{if(song!=null)Player.downloadCurrent(ctx){showToast(it)}})
   Text("☰▶",color=Color(0xFFBFEFFF),fontSize=19.sp,modifier=Modifier.clickable{showQueue=true}.padding(horizontal=2.dp))
  }
 }
 }
 if(showQueue){
  // 播放队列：底部弹出列表（AlertDialog 内 LazyColumn 不显示，改 Dialog+固定高度）
  androidx.compose.ui.window.Dialog(onDismissRequest={showQueue=false}){
   Column(Modifier.fillMaxWidth().fillMaxHeight(0.78f).clip(RoundedCornerShape(28.dp))
    .background(Color(0xFF12082E)).border(1.dp,Pink.copy(.55f),RoundedCornerShape(28.dp)).padding(18.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Text("播放队列",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
     Spacer(Modifier.width(10.dp))
     Text("${Player.queue.size} 首",color=Cyan,fontSize=15.sp,modifier=Modifier.weight(1f))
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
        .clickable{Player.playList(ctx,Player.queue,i);showQueue=false}
        .padding(horizontal=12.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
        Text(if(cur)"▶" else "${i+1}",color=if(cur)Pink else Cyan,fontSize=16.sp,
         fontWeight=FontWeight.Bold,modifier=Modifier.width(40.dp))
        Column(Modifier.weight(1f)){
         Text(s.name,color=if(cur)Pink else Color.White,fontSize=17.sp,
          fontWeight=if(cur)FontWeight.Bold else FontWeight.Normal,maxLines=1,overflow=TextOverflow.Ellipsis)
         Text("${s.singer} · ${srcLabel(s.source)}",color=Color.LightGray,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
        Text(if(s.duration>0)"%d:%02d".format(s.duration/60,s.duration%60) else "",color=Color.Gray,fontSize=13.sp)}
       Divider(color=Color.White.copy(.06f))}}}}}
 }
 if(showFx){
  // 音效管理定稿：黑金殿堂，全景主卡+精选2x2+耳机适配3卡+立即应用
  AlertDialog(onDismissRequest={showFx=false},
   containerColor=Color(0xFF0A0812),
   title={Column{
    Text("SOUND EFFECT",color=Color(0xFFB89A55),fontSize=11.sp)
    Text("音效切换",color=Color(0xFFE8D9B0),fontSize=34.sp,fontWeight=FontWeight.Bold)
    Text("选择你的专属听音空间",color=Color.LightGray,fontSize=14.sp)}},
   text={Column(Modifier.verticalScroll(rememberScrollState())){
    // 全景环绕主卡
    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(20.dp))
     .border(if(Player.effect==Effect.PANORAMA_51)2.dp else 1.dp,Gold,RoundedCornerShape(20.dp))
     .clickable{Player.applyEffect(Effect.PANORAMA_51)}){
     Image(painterResource(R.drawable.fx_panorama),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
     Column(Modifier.padding(16.dp)){
      Text("全景环绕",color=Color(0xFFE8D9B0),fontSize=28.sp,fontWeight=FontWeight.Bold)
      Box(Modifier.background(Brush.linearGradient(listOf(Color(0xFFFFD98A),Gold)),RoundedCornerShape(14.dp))
       .padding(horizontal=12.dp,vertical=4.dp)){Text("主音效",color=Color.Black,fontSize=13.sp,fontWeight=FontWeight.Bold)}
      Spacer(Modifier.height(6.dp))
      Text("360° 空间声场 立体沉浸 影院级体验",color=Color.White,fontSize=12.sp)}
     if(Player.effect==Effect.PANORAMA_51)Text("✓",color=Gold,fontSize=24.sp,fontWeight=FontWeight.Bold,
      modifier=Modifier.align(Alignment.TopEnd).padding(12.dp))}
    Spacer(Modifier.height(14.dp))
    Row{Text("精选音效",color=Color(0xFFE8D9B0),fontSize=17.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
     Text("原声",color=if(Player.effect==Effect.NONE)Gold else Color.Gray,fontSize=14.sp,
      modifier=Modifier.clickable{Player.applyEffect(Effect.NONE)})}
    Spacer(Modifier.height(8.dp))
    listOf(listOf(Triple(Effect.VOCAL,R.drawable.fx_vocal,"人声清晰 细节真实"),Triple(Effect.BASS,R.drawable.fx_bass,"震撼低频 深沉有力")),
     listOf(Triple(Effect.HIFI,R.drawable.fx_hifi,"高保真音质 原汁原味"),Triple(Effect.LIVE,R.drawable.fx_live,"身临其境 仿佛在现场"))).forEach{row->
     Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
      row.forEach{(e,img,sub)->val sel=Player.effect==e
       Box(Modifier.weight(1f).height(118.dp).clip(RoundedCornerShape(18.dp))
        .border(if(sel)2.dp else 1.dp,if(sel)Gold else Color.White.copy(.18f),RoundedCornerShape(18.dp))
        .clickable{Player.applyEffect(e)}){
        Image(painterResource(img),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(.78f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)){
         Text(e.label,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)
         Text(sub,color=Color.LightGray,fontSize=11.sp)}
        Text(if(sel)"●" else "○",color=Gold,fontSize=16.sp,modifier=Modifier.align(Alignment.BottomEnd).padding(10.dp))}}}
     Spacer(Modifier.height(10.dp))}
    Row{Text("🎧 耳机适配",color=Color(0xFFE8D9B0),fontSize=17.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
     Text("不勾选（外放）",color=if(Player.headphone==Headphone.NONE)Gold else Color.Gray,fontSize=13.sp,
      modifier=Modifier.clickable{Player.applyHeadphone(Headphone.NONE)})}
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     listOf(Triple(Headphone.AKG,R.drawable.hp_akg,"AKG K240 MKII"),Triple(Headphone.SONY,R.drawable.hp_sony,"Sony XM5"),
      Triple(Headphone.AIRPODS,R.drawable.hp_airpods,"AirPods Pro")).forEach{(h,img,label)->val sel=Player.headphone==h
      Box(Modifier.weight(1f).height(128.dp).clip(RoundedCornerShape(18.dp))
       .border(if(sel)2.dp else 1.dp,if(sel)Gold else Color.White.copy(.18f),RoundedCornerShape(18.dp))
       .clickable{Player.applyHeadphone(h)}){
       Image(painterResource(img),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
       Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(.82f)))))
       Column(Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Text(label,color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold)
        Text(if(sel)"✓" else "○",color=Gold,fontSize=14.sp)}}}}
    Spacer(Modifier.height(12.dp))
    Text("当前效果：${Player.effect.label} · ${Player.headphone.label}",color=Color.LightGray,fontSize=13.sp)
   }},
   confirmButton={Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFFFFD98A),Gold)),RoundedCornerShape(28.dp))
     .clickable{showFx=false}.padding(vertical=14.dp),contentAlignment=Alignment.Center){
     Text("立即应用  ›",color=Color.Black,fontSize=18.sp,fontWeight=FontWeight.Bold)}})
 }
 if(showAdd&&song!=null){
  var lists by remember{mutableStateOf<List<Playlist>>(Store.playlists(ctx))}
  AlertDialog(onDismissRequest={showAdd=false},title={Text("加入歌单")},
   text={Column{
    if(lists.isEmpty())Text("还没有歌单，去「我的-我的歌单」新建")
    lists.forEachIndexed{i,pl->Text(pl.name,fontSize=19.sp,modifier=Modifier.fillMaxWidth().clickable{
     if(pl.songs.none{it.key==song.key})pl.songs.add(song)
     Store.setPlaylists(ctx,lists);showAdd=false;showToast("已加入 ${pl.name}")}.padding(vertical=12.dp))}}},
   confirmButton={OutlinedButton(onClick={showAdd=false}){Text("取消")}})
 }
}
