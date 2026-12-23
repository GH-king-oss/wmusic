package com.wmusic.app
import android.os.Bundle
import androidx.activity.ComponentActivity;import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

val Bg=Color(0xFF050510);val Pink=Color(0xFFFF4FD8);val Cyan=Color(0xFF35D6FF);val Card=Color(0xFF171233)
val Categories=listOf("甜美女声","DJ","浪漫情歌","KTV必点","粤语","快乐时光","抖音漫游","Chill放松","图书馆","深夜EMO","助眠","动感健身","洗澡","电音","音乐视频","好运","通勤必听","怀旧老歌","国风","欧美","说唱","轻音乐")
// 收藏/下载/搜索/我的/主页统一星光菜单：选中放大+发光特效，页面清爽大间距
 enum class Tab(val label:String,val icon:String){HOME("主页","⌂"),DOWNLOAD("下载","↓"),PLAY("播放","▶"),FAV("收藏","♥"),MINE("我的","◉")}

class MainActivity:ComponentActivity(){override fun onCreate(b:Bundle?){super.onCreate(b);setContent{App()}}}

@Composable fun App(){var tab by remember{mutableStateOf(Tab.HOME)}
 Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12082E),Bg))).statusBarsPadding()){
  Box(Modifier.weight(1f).fillMaxWidth()){when(tab){Tab.HOME->Home();Tab.DOWNLOAD->ListPage("下载","本地已下载歌曲");Tab.PLAY->Play();Tab.FAV->ListPage("收藏","把喜欢的歌，留在这里");Tab.MINE->Mine()}}
  StarBar(tab){tab=it}
 }}
@Composable fun Title(t:String,s:String=""){Column(Modifier.padding(20.dp,14.dp)){Text(t,color=Color.White,fontSize=34.sp,fontWeight=FontWeight.Bold);if(s.isNotEmpty())Text(s,color=Cyan,fontSize=16.sp)}}
@Composable fun Home(){LazyColumn{ item{Title("万律归宗","默认 · 熟悉 · 新鲜 · 排行榜")
  Box(Modifier.padding(horizontal=20.dp).fillMaxWidth().background(Card,RoundedCornerShape(28.dp)).padding(18.dp)){Text("🔍  搜索歌曲、歌手、专辑",color=Color.LightGray,fontSize=18.sp)}
  Spacer(Modifier.height(16.dp))}
 items(Categories.chunked(2)){row->Row(Modifier.padding(horizontal=20.dp,vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){row.forEach{c->Box(Modifier.weight(1f).height(86.dp).background(Brush.linearGradient(listOf(Color(0xFF2A1160),Color(0xFF4A0E4E))),RoundedCornerShape(24.dp)).padding(16.dp)){Text(c,color=Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold)}};if(row.size==1)Spacer(Modifier.weight(1f))}}
 item{Title("新歌","新鲜发现 · 换一批")}}}
@Composable fun ListPage(t:String,s:String){Column{Title(t,s)
 Box(Modifier.padding(horizontal=20.dp).fillMaxWidth().background(Card,RoundedCornerShape(28.dp)).padding(18.dp)){Text("🔍  搜索${t}的音乐",color=Color.LightGray,fontSize=18.sp)}
 Spacer(Modifier.height(18.dp));Text("暂无歌曲",color=Color.Gray,fontSize=18.sp,modifier=Modifier.padding(horizontal=24.dp))}}
@Composable fun Play(){Column(Modifier.fillMaxSize().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally){
 Spacer(Modifier.height(30.dp));Box(Modifier.size(260.dp).background(Brush.radialGradient(listOf(Pink,Cyan,Color.Transparent)),RoundedCornerShape(36.dp)),contentAlignment=Alignment.Center){Text("✦ ♪ ✦",color=Color.White,fontSize=52.sp)}
 Spacer(Modifier.height(28.dp));Text("粒子封面 · 歌词逐字高亮",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
 Spacer(Modifier.height(18.dp));Text("音效  ⤨  ↓    ▶    ♥    ☰",color=Pink,fontSize=30.sp)
 Text("上划下一首 · 下划上一首",color=Color.Gray,fontSize=16.sp)}}
@Composable fun Mine(){LazyColumn{ item{Title("我的","音乐爱好者")}
 items(listOf("音源导入管理（在线 / 本地）","我的歌单","音效设置","播放设置","下载设置","皮肤切换","关于")){x->
  Box(Modifier.padding(horizontal=20.dp,vertical=7.dp).fillMaxWidth().background(Card,RoundedCornerShape(24.dp)).padding(20.dp)){Text(x,color=Color.White,fontSize=21.sp)}}}}
@Composable fun StarBar(cur:Tab,on:(Tab)->Unit){
 Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp,8.dp).background(Color(0xCC12082E),RoundedCornerShape(32.dp)).border(1.dp,Pink.copy(.55f),RoundedCornerShape(32.dp)).padding(vertical=10.dp),
  horizontalArrangement=Arrangement.SpaceEvenly){Tab.values().forEach{t->val sel=t==cur;val sc by animateFloatAsState(if(sel)1.38f else 1f,label="sel")
   Column(Modifier.scale(sc).background(if(sel)Brush.radialGradient(listOf(Pink.copy(.85f),Cyan.copy(.35f),Color.Transparent)) else Brush.radialGradient(listOf(Color.Transparent,Color.Transparent)),RoundedCornerShape(28.dp)).border(if(sel)1.dp else 0.dp,if(sel)Pink else Color.Transparent,RoundedCornerShape(28.dp)).clickable{on(t)}.padding(horizontal=10.dp,vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
    Text(t.icon,color=if(sel)Pink else Color(0xFF9DB8FF),fontSize=if(t==Tab.PLAY)30.sp else 24.sp,fontWeight=FontWeight.Bold)
    Text(t.label,color=if(sel)Color.White else Color.Gray,fontSize=14.sp)}}}}
