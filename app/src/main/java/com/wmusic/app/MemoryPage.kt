package com.wmusic.app
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

private fun fmtListen(ms:Long):String{
 val min=ms/60000;val h=min/60;val m=min%60
 return if(h>0)"${h}小时${m}分" else "${m}分钟"}

  @Composable private fun SwitchRow(title:String,sub:String,value:Boolean,onChange:(Boolean)->Unit){
   Row(Modifier.padding(horizontal=14.dp,vertical=5.dp).fillMaxWidth()
    .background(Color(0xCC171233),RoundedCornerShape(20.dp))
    .border(1.dp,Color.White.copy(.12f),RoundedCornerShape(20.dp))
    .padding(horizontal=16.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){Text(title,color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)
     Text(sub,color=Color(0xFFB9A8FF),fontSize=13.sp)}
    Switch(checked=value,onCheckedChange=onChange)}}
@Composable fun MemoryPage(showToast:(String)->Unit,onBack:()->Unit){
 BackHandler{onBack()}
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 var summary by remember{mutableStateOf<Brain.MemorySummary?>(null)}
 var pause by remember{mutableStateOf(Brain.pauseLearning(ctx))}
 var noRecord by remember{mutableStateOf(Brain.sessionNoRecord)}
 var timeLearn by remember{mutableStateOf(Brain.timeLearning(ctx))}
 var section by remember{mutableStateOf("")}
 fun reload(){scope.launch{summary=withContext(Dispatchers.IO){Brain.memorySummary(ctx)}}}
 LaunchedEffect(Unit){reload()}
 LazyColumn(contentPadding=PaddingValues(bottom=148.dp)){
  item{
   Row(Modifier.padding(start=14.dp,end=14.dp,top=14.dp),verticalAlignment=Alignment.CenterVertically){
    Text("‹",color=Color.White,fontSize=34.sp,modifier=Modifier.clickable{onBack()}.padding(horizontal=8.dp))
    Column{Text("听歌记忆",color=Color.White,fontSize=28.sp,fontWeight=FontWeight.Bold)
     Text("本地记录不上传 · 只保存在本机",color=Color(0xFFB9A8FF),fontSize=13.sp)}}
   Spacer(Modifier.height(14.dp))
   val sm=summary
   Row(Modifier.padding(horizontal=14.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
    .background(Color(0xCC171233)).border(1.dp,Color.White.copy(.15f),RoundedCornerShape(18.dp))
    .padding(vertical=16.dp)){
    listOf(fmtListen(sm?.totalListenMs?:0) to "累计听歌",
     fmtListen(sm?.todayListenMs?:0) to "今日听歌",
     "${sm?.heardSongs?:0}首" to "听过歌曲").forEachIndexed{i,(n,t)->
     if(i>0)Box(Modifier.width(1.dp).height(40.dp).background(Color.White.copy(.18f)))
     Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
      Text(n,color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold,maxLines=1)
      Text(t,color=Color(0xFFB9A8FF),fontSize=12.sp)}}}
   Spacer(Modifier.height(14.dp))}
  item{
   val top=summary?.topSingers.orEmpty()
   MineRow("我喜欢的歌手",
    if(top.isEmpty())"听得越多越准" else top.take(3).joinToString(" · "){it.first}+" 等 ${top.size} 位"){
    section=if(section=="singers")"" else "singers"}
   if(section=="singers")Column(Modifier.padding(horizontal=20.dp)){
    if(top.isEmpty())Text("暂无数据",color=Color.Gray,fontSize=15.sp,modifier=Modifier.padding(10.dp))
    top.forEach{(name,score)->
     Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
      Text(name,color=Color.White,fontSize=16.sp,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
      Text("听该歌手",color=Cyan,fontSize=14.sp,modifier=Modifier.clickable{
       scope.launch{val r=withContext(Dispatchers.IO){runCatching{
        Brain.decide(ctx,MusicApi.search(name,1,timeoutMs=8000,minResults=18)
         .mapIndexed{idx,s->Reco.Candidate(s,"singer","",idx)},"默认","",seed=System.currentTimeMillis())}.getOrNull()}
        if(r!=null&&r.songs.isNotEmpty())Player.playList(ctx,r.songs,0,
         refill=RadioEngine.provider(ctx,"默认",""),type="radio",reasons=r.reasons,
         cats=r.categories,slots=r.slots,modeName="默认",category="")
        else showToast("加载失败，检查网络")}}.padding(horizontal=8.dp))
      Text("删除",color=Color(0xFFFF8A8A),fontSize=14.sp,modifier=Modifier.clickable{
       scope.launch{withContext(Dispatchers.IO){Brain.deleteSingerMemory(ctx,name)};reload();showToast("已删除该歌手记忆")}}
       .padding(horizontal=8.dp))}}}}
  item{
   val top=summary?.topCats.orEmpty()
   MineRow("常听分类",if(top.isEmpty())"暂无数据" else top.take(3).joinToString(" · "){it.first}+" 等 ${top.size} 类"){
    section=if(section=="cats")"" else "cats"}
   if(section=="cats")Column(Modifier.padding(horizontal=20.dp)){
    top.forEach{(name,_)->
     Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
      Text(name,color=Color.White,fontSize=16.sp,modifier=Modifier.weight(1f))
      Text("删除",color=Color(0xFFFF8A8A),fontSize=14.sp,modifier=Modifier.clickable{
       scope.launch{withContext(Dispatchers.IO){Brain.deleteCatMemory(ctx,name)};reload();showToast("已删除该分类记忆")}}
       .padding(horizontal=8.dp))}}}}
  item{
   MineRow("最近听过","共 ${summary?.recent?.size?:0} 首"){section=if(section=="recent")"" else "recent"}
   if(section=="recent")Column(Modifier.padding(horizontal=20.dp)){
    summary?.recent.orEmpty().take(30).forEach{s->
     Text("${s.name} · ${s.singer}",color=Color.LightGray,fontSize=15.sp,maxLines=1,
      overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth().clickable{
       Player.playList(ctx,listOf(s),0,type="fixed")}.padding(vertical=8.dp))}}}
  item{
   MineRow("不喜欢的歌","已屏蔽 ${summary?.disliked?.size?:0} 首，不再为你推荐"){
    section=if(section=="disliked")"" else "disliked"}
   if(section=="disliked")Column(Modifier.padding(horizontal=20.dp)){
    summary?.disliked.orEmpty().forEach{s->
     Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
      Text("${s.name} · ${s.singer}",color=Color.LightGray,fontSize=15.sp,maxLines=1,
       overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
      Text("解除",color=Cyan,fontSize=14.sp,modifier=Modifier.clickable{
       scope.launch{withContext(Dispatchers.IO){Brain.clearDislike(ctx,s)};reload();showToast("已解除屏蔽")}}
       .padding(horizontal=8.dp))}}}}
  item{
   SwitchRow("暂停学习","暂停后不再根据听歌习惯更新偏好",pause){pause=it;Brain.setPauseLearning(ctx,it)
    showToast(if(it)"已暂停学习" else "已恢复学习")}
   SwitchRow("本次不记","开启后，本次播放不计入听歌记忆",noRecord){noRecord=it;Brain.sessionNoRecord=it
    showToast(if(it)"本次不记已开" else "本次不记已关")}
   SwitchRow("时段学习","默认关；打开后按早/下/晚/深夜学习",timeLearn){timeLearn=it;Brain.setTimeLearning(ctx,it)
    showToast(if(it)"时段学习已开" else "时段学习已关")}
   if(timeLearn){
    val prefs=summary?.timePrefs.orEmpty()
    Column(Modifier.padding(horizontal=20.dp,vertical=8.dp)){
     if(prefs.isEmpty())Text("时段偏好学习中，听得越多越准",color=Color.Gray,fontSize=14.sp)
     prefs.forEach{(bucket,cats)->
      Text("$bucket 偏爱：${cats.joinToString("、")}",color=Color.LightGray,fontSize=15.sp,
       modifier=Modifier.padding(vertical=5.dp))}
     if(prefs.isNotEmpty())Text("删除时段偏好",color=Color(0xFFFF8A8A),fontSize=14.sp,
      modifier=Modifier.clickable{scope.launch{withContext(Dispatchers.IO){Brain.clearTimePrefs(ctx)}
       reload();showToast("时段偏好已删除")}}.padding(vertical=8.dp))}}}}
 }
}
