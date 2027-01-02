package com.wmusic.app
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * 自研环绕 DSP（2026-12-24 研究后实现）。
 * 原理（酷我全景环绕同类思路，非其私有算法）：手机端把立体声上混为虚拟 5.1——
 * 中/边分离：Mid=(L+R)/2 是人声/中置，Side=(L-R)/2 是空间/伴奏；
 * Side 放大拉宽声场，Side 低通+延迟 15ms(Haas) 作后环绕，交叉早期反射去相关造包围感，
 * 低通提取 Mid 低频作 .1 重低音，高频空气感，5 段峰值 EQ 做音色/耳机曲线，软限幅防削波。
 * 旧版只靠系统 Virtualizer/Reverb（厂商实现弱且不一致）所以听了没感觉；DSP 进播放链才可感知。
 */
object DspState{
 // 节拍电平(播放页粒子封面/频谱驱动):DSP链实测包络,0~1;MediaPlayer兜底无此数据保持0
 @Volatile var level=0f;@Volatile var bassLevel=0f;@Volatile var midLevel=0f;@Volatile var highLevel=0f
 // 48段真实FFT频谱(0.3.194 StarAudioVisualizer):只读计量不改音频,40-16000Hz对数分频,值0~1
 @Volatile var spectrum48:FloatArray=FloatArray(48)
 @Volatile var spectrumSeq:Long=0
 @Volatile var effect:Effect=Effect.NONE
 @Volatile var headphone:Headphone=Headphone.NONE
 // 至臻母带叠加层:可单独使用(原声+至臻),也能与其它音效组合;切原声
 // 不清除至臻状态,切回音效自动恢复;不占用effect槽位,名字不变。
 // 叠加原则(实验室合成信号定方向,真机同歌同音量为准):EQ增量分频段
 // 放大(低频段显著、临场段次之、空气段收、超低克制、浑浊净空保持),
 // 空间/动态只加不减(低于目标向上补、已高于目标保留,不削全景/现场
 // 声场),makeup不再反扣而是净增响度(超重低音增幅分档收一档),
 // 胶水压缩适度加强,限幅天花板抬高但保留真峰值安全余量不贴顶。
 @Volatile var masterOn:Boolean=false
 @Volatile var bassLimit:Boolean=false // 临时A/B: false=A酒吧档(默认) true=B最早五音效版(0.3.264起,原B极限已撤),只影响超重低音,选定后撤开关
 private val masterInc5=floatArrayOf(3.3f,0.35f,0.3f,1.6f,0.75f)
 private val masterInc10=floatArrayOf(0.35f,0.9f,0.5f,-0.22f,-0.17f,0.33f,0.80f,0.90f,0.60f,0.23f)
 private val masterTarget=floatArrayOf(1f,1.34f,0.28f,14f,0.22f,0.32f,0.18f,0.692f,0.025f,0.72f,0.22f,0.16f,0.7f,0.25f,0.35f,0.10f,0.32f,0.10f,0.35f,0.35f,0.30f,0.12f,-0.9f,-0.7f)
 // 5 段 EQ 增益 dB（60/230/910/3.6k/14k）：音效+耳机叠加，钳制 ±12
 private fun baseGainsDb():FloatArray=when(effect){
   Effect.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Effect.PANORAMA_51->floatArrayOf(2f,0.9f,-0.6f,1.6f,2f)
   Effect.VOCAL->floatArrayOf(-2.4f,-1f,2.6f,2.2f,0.8f)
   Effect.BASS->if(bassLimit)floatArrayOf(6.5f,3f,0.2f,0.4f,0.6f) else floatArrayOf(6.6f,4.8f,0.6f,1.2f,1.6f) // A酒吧保留;B=最早五音效版原值6.5/3/0.2/0.4/0.6(重构记录,非逐字原版)
   Effect.HIFI->floatArrayOf(0.6f,-0.2f,0.2f,1.0f,1.2f)
   Effect.LIVE->floatArrayOf(2.2f,0.9f,-0.3f,1.1f,1.8f)
   Effect.BLACK_DIAMOND->floatArrayOf(2.2f,0.6f,-0.2f,1.6f,2.2f)}
 fun gainsDb():FloatArray{
  val base=baseGainsDb()
  // 耳机曲线已改为独立10段PEQ级联(HeadphoneEq,官方参数原样),不再进5段粗调,防双重叠加
  if(!masterOn||effect==Effect.BLACK_DIAMOND)return base
  // 人声基底临场增量收一档,防临场叠太满刺耳;其余基底全量增量
  val presScale=if(effect==Effect.VOCAL)0.6f else 1f
  return FloatArray(5){val inc=masterInc5[it]*(if(it==2||it==3)presScale else 1f)
   (base[it]+inc).coerceIn(-12f,12f)}}
 // center, side, rear, rearDelayMs, reflect, bassAdd, airAdd, makeup, hallWet(殿堂混响)
 fun params():FloatArray{
  val p=when(effect){
  Effect.NONE->floatArrayOf(1f,1f,0f,15f,0f,0f,0f,1f,0f,0.82f,0f,0f,0f,0f,0f,0f,0f,0f,0f,0f,0f,0f,0f,0f)
  Effect.PANORAMA_51->floatArrayOf(0.96f,1.56f,0.52f,15f,0.36f,0.28f,0.20f,0.692f,0.03f,0.70f,0.30f,0.24f,0.5f,0f,0.56f,0.10f,0.30f,0.06f,0.15f,0.60f,0.28f,0.10f,-0.7f,-0.65f) // 分频拓宽+自适应+谐波+临场/激励/冲击,15组实测
  Effect.VOCAL->floatArrayOf(1.06f,0.58f,0.04f,12f,0.04f,-0.10f,0.07f,0.923f,0.015f,0.65f,0.08f,0.035f,0f,0.55f,0f,0f,0.32f,0.04f,0f,0.05f,0.18f,-0.06f,-0.6f,-1.2f) // 动态去齿音+人声临场带,实测临场+1.4dB
  Effect.BASS->if(bassLimit)floatArrayOf(1f,1f,0.06f,14f,0.03f,1.05f,0.18f,0.42f,0.02f,0.65f,0.06f,0.04f,1.5f,0f,0f,0.24f,0.48f,0.16f,1.2f,0.05f,0.35f,0.55f,-1.1f,-0.6f) // B最早五音效版:bassAdd1.05,air0.18,makeup0.42(EQ超限补偿后有效约0.385),dyn1.5,harm0.24,vocal0.48/exciter0.16,punch1.2,subGain0.55(旧70Hz一阶叠加,clubMix=0),净空-1.1/-0.6
   else floatArrayOf(1f,1f,0.06f,14f,0.03f,1.65f,0.24f,0.302f,0.02f,0.65f,0.06f,0.04f,1.6f,0f,0f,0.26f,0.62f,0.21f,2.25f,0.05f,0.35f,1.85f,-0.5f,-0.25f) // 0.3.236 A酒吧档默认:bassAdd1.65,makeup0.302(实际约0.275),subGain1.85,dyn1.6,harm0.26,punch2.25,vocal0.62/exciter0.21,净空-0.5/-0.25;合成仿真RMS-10.63/crest9.69/kick1.72dB/THD4.94%,非真机
  Effect.HIFI->floatArrayOf(1f,1.36f,0.22f,14f,0.11f,0.06f,0.30f,0.893f,0.01f,0.70f,0.12f,0.07f,0.45f,0f,0.30f,0.02f,0.18f,0.05f,0.06f,0.30f,0.42f,0.02f,-0.6f,-0.65f) // 真HiFi非染色:减低频EQ/谐波/激励假细节,靠分频拓宽+早期反射+瞬态细节+空气延伸+去浊拉开与原声区别,响度仿真校准对齐旧版
  Effect.LIVE->floatArrayOf(0.92f,1.12f,0.60f,18f,0.38f,0.24f,0.22f,0.653f,0.08f,0.88f,0.34f,0.40f,0.5f,0f,0.68f,0.08f,0.38f,0.12f,0.12f,0.72f,0.22f,0.08f,-1.4f,-1.1f)
  Effect.BLACK_DIAMOND->masterTarget.copyOf()
  }
  if(masterOn&&effect!=Effect.BLACK_DIAMOND){
   // 空间/动态只加不减:低于目标向上补六成余,已高于目标保留原值
   // (全景/现场声场不被削);延迟保持基底;浑浊净空取更深一侧保持。
   // 超重低音核心不被稀释,其余照常叠;makeup不再反扣,净增响度。
   val bassCore=effect==Effect.BASS
   for(i in p.indices){if(i==3||i==7)continue
    if(bassCore&&(i==5||i==12||i==18||i==21||i==22||i==23))continue
    p[i]=if(i==22||i==23)min(p[i],masterTarget[i])
     else if(masterTarget[i]>p[i])p[i]+(masterTarget[i]-p[i])*0.65f
     else p[i]}
   p[7]*=if(effect==Effect.BASS)1.122f else 1.259f}
  // 耳机曲线与音效EQ叠加时自动留余量:最大增益超5dB部分按一半补偿,防限幅器重压破音
  // 耳机10段含官方Preamp后全频峰值≈0dB(AKG+0.02/XM5+0.04/AirPods-0.04,脚本实测),净峰值计入
  // 只按基底EQ算余量:至臻增量不触发makeup反扣,峰值由胶水/限幅管理
  val excess=max(0f,(baseGainsDb().maxOrNull()?:0f)+HeadphoneEq.netPeakDb(headphone)-5f)
  if(excess>0f)p[7]*=10f.pow(-excess*0.5f/20f)
  return p}
 // 10段PEQ性格曲线(31.25/62.5/125/250/500/1k/2k/4k/8k/16kHz,Q=1.2):借鉴Breeze曲线辨识度思路自研,
 // 增益按我们口径收敛(峰值≤1dB),只补5段EQ没有的250/500凹陷与2k/4k/8k性格,不叠加过量
 fun gains10Db():FloatArray{
  val base10=when(effect){
  Effect.NONE->FloatArray(10)
  Effect.PANORAMA_51->floatArrayOf(0.4f,0.3f,0f,-0.7f,-0.6f,0.2f,0.7f,0.9f,0.8f,0.6f)
  Effect.VOCAL->floatArrayOf(-0.8f,-0.5f,-0.2f,0.3f,0.7f,0.9f,1f,0.6f,0.2f,0f)
  Effect.BASS->if(bassLimit)floatArrayOf(0.8f,0.7f,0.4f,0.1f,-0.5f,-0.6f,-0.3f,0.1f,0.2f,0.2f) else floatArrayOf(1.4f,1.2f,0.9f,0.4f,0.5f,0.3f,0.5f,0.7f,0.9f,0.6f) // A酒吧保留;B最早版10段原值0.8/0.7/0.4/0.1/-0.5/-0.6/-0.3/0.1/0.2/0.2
  Effect.HIFI->floatArrayOf(0.1f,0.1f,0f,-0.3f,-0.2f,0.2f,0.5f,0.7f,0.7f,0.6f)
  Effect.LIVE->floatArrayOf(0.6f,0.5f,0.3f,0f,-0.2f,0.2f,0.5f,0.6f,0.6f,0.5f)
  Effect.BLACK_DIAMOND->floatArrayOf(0.7f,0.6f,0.3f,-0.4f,-0.3f,0.3f,0.8f,0.9f,0.9f,0.7f)}
  if(!masterOn||effect==Effect.BLACK_DIAMOND)return base10
  val presScale=if(effect==Effect.VOCAL)0.6f else 1f // 人声基底临场收一档
  return FloatArray(10){base10[it]+masterInc10[it]*
   (if(it in 5..7)presScale else 1f)}}
 val bypass get()=effect==Effect.NONE&&headphone==Headphone.NONE&&!masterOn // 原声+至臻走DSP,不直通
}

/**
 * 三副耳机官方/公开校正曲线:10段参数EQ(AutoEq ParametricEQ.txt原样,分毫不差,勿改数值)。
 * 每段:类型(0=PK峰值/1=LSC低搁架/2=HSC高搁架),Fc Hz,Gain dB,Q;另含官方Preamp dB。
 * AKG/XM5用oratory1990参数;AirPods Pro在AutoEq results/oratory1990下无任何
 * 代次条目,用户2026-12-26确认改用Rtings参数(椒盐同源),替换原crinacle 711版。
 * AKG K240 MKII:oratory1990测量
 *  https://github.com/jaakkopasanen/AutoEq/blob/master/results/oratory1990/over-ear/AKG%20K240%20MKII/AKG%20K240%20MKII%20ParametricEQ.txt
 * Sony WH-1000XM5:oratory1990测量
 *  https://github.com/jaakkopasanen/AutoEq/blob/master/results/oratory1990/over-ear/Sony%20WH-1000XM5/Sony%20WH-1000XM5%20ParametricEQ.txt
 * Apple AirPods Pro:Rtings测量(HMS II.3 in-ear;与Bruel & Kjaer 5128 in-ear下的
 *  Apple AirPods Pro2为不同条目,本表非Pro2)
 *  https://github.com/jaakkopasanen/AutoEq/blob/master/results/Rtings/HMS%20II.3%20in-ear/Apple%20AirPods%20Pro/Apple%20AirPods%20Pro%20ParametricEQ.txt
 * 含Preamp全频响应峰值≈0dB(脚本实测+0.02/+0.04/-0.04),不额外推限幅器。
 */
object HeadphoneEq{
 // [type,fc,gain,q] x10
 private val AKG=arrayOf(
  doubleArrayOf(1.0,105.0,6.2,0.70),doubleArrayOf(0.0,180.0,-4.0,0.56),
  doubleArrayOf(0.0,4180.0,5.6,3.17),doubleArrayOf(0.0,1605.0,4.7,3.06),
  doubleArrayOf(0.0,56.0,1.5,1.88),doubleArrayOf(2.0,10000.0,1.2,0.70),
  doubleArrayOf(0.0,2807.0,-2.7,3.81),doubleArrayOf(0.0,6678.0,-2.4,6.00),
  doubleArrayOf(0.0,3488.0,2.5,6.00),doubleArrayOf(0.0,558.0,1.5,6.00))
 private val XM5=arrayOf(
  doubleArrayOf(1.0,105.0,-3.2,0.70),doubleArrayOf(0.0,2448.0,6.9,2.46),
  doubleArrayOf(0.0,173.0,-5.6,0.96),doubleArrayOf(0.0,3028.0,-5.4,2.03),
  doubleArrayOf(0.0,1327.0,3.3,0.58),doubleArrayOf(2.0,10000.0,4.9,0.70),
  doubleArrayOf(0.0,6110.0,-2.3,5.81),doubleArrayOf(0.0,875.0,-1.2,4.07),
  doubleArrayOf(0.0,1197.0,1.0,3.28),doubleArrayOf(0.0,63.0,0.4,2.13))
 private val AIRPODS=arrayOf(
  doubleArrayOf(1.0,105.0,3.2,0.70),doubleArrayOf(0.0,436.0,-2.6,0.90),
  doubleArrayOf(0.0,4595.0,2.6,2.54),doubleArrayOf(0.0,918.0,2.4,2.14),
  doubleArrayOf(0.0,142.0,0.7,1.41),doubleArrayOf(2.0,10000.0,-7.0,0.70),
  doubleArrayOf(0.0,48.0,-0.4,1.62),doubleArrayOf(0.0,2445.0,0.8,2.39),
  doubleArrayOf(0.0,1548.0,-0.5,3.19),doubleArrayOf(0.0,5376.0,0.8,6.00))
 fun filters(h:Headphone):Array<DoubleArray>?=when(h){
  Headphone.NONE->null;Headphone.AKG->AKG;Headphone.SONY->XM5;Headphone.AIRPODS->AIRPODS}
 fun preampDb(h:Headphone):Float=when(h){
  Headphone.NONE->0f;Headphone.AKG->-6.2f;Headphone.SONY->-6.2f;Headphone.AIRPODS->-3.2f}
 fun netPeakDb(h:Headphone):Float=when(h){ // 含Preamp全频峰值(脚本实测,向上取整到0.1留余量)
  Headphone.NONE->0f;else->0.1f}
}

/**
 * 真实IR分区卷积（2026-12-24）：按顶级音乐厅声学参数生成的立体声脉冲响应——
 * RT60≈1.9s、ITDG 12ms、高频随时间衰减(空气吸收)、左右独立噪声去相关；
 * 均匀分区FFT卷积(块512/FFT1024/约104分区)，算法经桌面与稠密卷积对照误差1e-14。
 * 稀疏抽头实测只能捕获2-5%尾音能量，故用分区FFT做稠密卷积；湿声延迟≈11.6ms+ITDG。
 */
class IrConvolver(sampleRate:Int,channel:Int){
 private val b=512;private val n=1024
 private val irLen=(sampleRate*1.2f).toInt().coerceAtLeast(b)
 private val parts=(irLen+b-1)/b
 private val specRe=Array(parts){FloatArray(n)};private val specIm=Array(parts){FloatArray(n)}
 private val histRe=Array(parts){FloatArray(n)};private val histIm=Array(parts){FloatArray(n)}
 private var head=0
 private val inBuf=FloatArray(b);private var inPos=0
 private val outBuf=FloatArray(b);private var outPos=0
 private val prev=FloatArray(b)
 private val workRe=FloatArray(n);private val workIm=FloatArray(n)
 private val sumRe=FloatArray(n);private val sumIm=FloatArray(n)
 init{
  // 0.3.52实测音乐厅IR(HallIr.kt,OpenAIR CC BY 4.0,来源见该文件注释):22050Hz立体声int16解码后线性上采样到播放采样率,湿声系数0.6(仿真校准:响度/浑浊不回退)
  val ir=FloatArray(irLen)
  try{
   val raw=android.util.Base64.decode(HallIr.b64,android.util.Base64.DEFAULT)
   val frames=raw.size/4
   for(i in 0 until irLen){
    val pos=i.toDouble()*22050.0/sampleRate;val i0=pos.toInt().coerceIn(0,frames-1);val i1=min(i0+1,frames-1);val frac=(pos-i0).toFloat()
    fun samp(f:Int):Float{val o=f*4+channel*2;return ((raw[o].toInt() and 0xFF) or (raw[o+1].toInt() shl 8)).toShort()/30000f}
    ir[i]=(samp(i0)*(1-frac)+samp(i1)*frac)*0.6f}
  }catch(e:Exception){ir.fill(0f)} // 解码失败湿声为零,干声不受影响不无声
  // 分区频谱
  for(p in 0 until parts){
   workRe.fill(0f);workIm.fill(0f)
   val start=p*b;val cnt=min(b,irLen-start)
   for(i in 0 until cnt)workRe[i]=ir[start+i]
   fft(workRe,workIm,false)
   workRe.copyInto(specRe[p]);workIm.copyInto(specIm[p])}
 }
 private fun fft(re:FloatArray,im:FloatArray,inverse:Boolean){
  var j=0
  for(i in 1 until n){
   var bit=n shr 1
   while(j and bit!=0){j=j xor bit;bit=bit shr 1}
   j=j or bit
   if(i<j){var tmp=re[i];re[i]=re[j];re[j]=tmp;tmp=im[i];im[i]=im[j];im[j]=tmp}}
  var len=2
  while(len<=n){
   val ang=(if(inverse)2*PI/len else -2*PI/len)
   val wr=cos(ang).toFloat();val wi=sin(ang).toFloat()
   var i=0
   while(i<n){
    var cwr=1f;var cwi=0f
    for(k in 0 until len/2){
     val ur=re[i+k];val ui=im[i+k]
     val vr=re[i+k+len/2]*cwr-im[i+k+len/2]*cwi
     val vi=re[i+k+len/2]*cwi+im[i+k+len/2]*cwr
     re[i+k]=ur+vr;im[i+k]=ui+vi
     re[i+k+len/2]=ur-vr;im[i+k+len/2]=ui-vi
     val nwr=cwr*wr-cwi*wi;cwi=cwr*wi+cwi*wr;cwr=nwr}
    i+=len}
   len=len shl 1}
  if(inverse)for(i in 0 until n){re[i]/=n;im[i]/=n}}
 private fun computeBlock(){
  for(i in 0 until b){workRe[i]=prev[i];workRe[b+i]=inBuf[i];workIm[i]=0f;workIm[b+i]=0f}
  inBuf.copyInto(prev)
  fft(workRe,workIm,false)
  head=(head+1)%parts
  workRe.copyInto(histRe[head]);workIm.copyInto(histIm[head])
  sumRe.fill(0f);sumIm.fill(0f)
  for(p in 0 until parts){
   val h=(head-p+parts)%parts;val hr=histRe[h];val hi=histIm[h];val sr2=specRe[p];val si=specIm[p]
   for(i in 0 until n){sumRe[i]+=hr[i]*sr2[i]-hi[i]*si[i];sumIm[i]+=hr[i]*si[i]+hi[i]*sr2[i]}}
  fft(sumRe,sumIm,true)
  for(i in 0 until b)outBuf[i]=sumRe[b+i]}
 fun process(x:Float):Float{
  inBuf[inPos++]=x
  val y=outBuf[outPos++]
  if(inPos>=b){computeBlock();inPos=0;outPos=0}
  return y}
 fun reset(){
  histRe.forEach{it.fill(0f)};histIm.forEach{it.fill(0f)}
  inBuf.fill(0f);outBuf.fill(0f);prev.fill(0f);inPos=0;outPos=0;head=0}
}

class SurroundProcessor:BaseAudioProcessor(){
 private var sampleRate=44100;private var channels=2
 // 延迟线（后环绕 Side + 左右早期反射），最长 60ms
 private var ringSide=FloatArray(0);private var ringL=FloatArray(0);private var ringR=FloatArray(0);private var ringMid=FloatArray(0)
 private var midLp=0f;private var bassEnv=0f;private var deLp8L=0f;private var deLp45L=0f;private var deLp8R=0f;private var deLp45R=0f;private var deEnvL=0f;private var deEnvR=0f
 private var ringPos=0
 private var sideLp=0f;private var bassLp=0f;private var airLpL=0f;private var airLpR=0f
 private var sideLowLp=0f;private var midEnv=0f;private var sideEnv=0f;private var harmHpLp=0f;private var harmLp=0f
 private var presLp36=0f;private var presLp700=0f;private var midAirLp=0f;private var bassFastEnv=0f
 private var subLp=0f;private var transFastEnv=0f;private var transSlowEnv=0f;private var prevBassLp=0f;private var prevAirRes=0f
 private var decorXL=FloatArray(0);private var decorYL=FloatArray(0);private var decorXR=FloatArray(0);private var decorYR=FloatArray(0);private var decorPos=0
 private var reflLpL=0f;private var reflLpR=0f
 private var mudLp400L=0f;private var mudLp200L=0f;private var mudEnvL=0f;private var mudLp400R=0f;private var mudLp200R=0f;private var mudEnvR=0f
 private var mbLowLpL=0f;private var mbHighLpL=0f;private var mbLowLpR=0f;private var mbHighLpR=0f;private var mbEnvLowL=0f;private var mbEnvMidL=0f;private var mbEnvHighL=0f;private var mbEnvLowR=0f;private var mbEnvMidR=0f;private var mbEnvHighR=0f
 // 5 段 RBJ 峰值 EQ（每声道独立状态）
 private val freqs=doubleArrayOf(60.0,230.0,910.0,3600.0,14000.0)
 private var coeff=Array(5){DoubleArray(5)} // b0 b1 b2 a1 a2
 private var eqState=Array(2){Array(5){DoubleArray(4)}} // x1 x2 y1 y2
 private var coeffKey=""
 // 10段PEQ性格曲线+235Hz净空/265Hz去浊功能滤波器(借鉴Breeze分工思路自研,增益收敛)
 private val freqs10=doubleArrayOf(31.25,62.5,125.0,250.0,500.0,1000.0,2000.0,4000.0,8000.0,16000.0)
 private var coeff10=Array(10){doubleArrayOf(1.0,0.0,0.0,0.0,0.0)}
 private var eqState10=Array(2){Array(10){DoubleArray(4)}}
 private var coeffClarity=Array(2){doubleArrayOf(1.0,0.0,0.0,0.0,0.0)} // 235Hz净空Q1.4 / 265Hz去浊Q1.0
 private var clarityState=Array(2){Array(2){DoubleArray(4)}}
 private var coeff10Key=""
 private var smoothGains10:FloatArray?=null
 private fun peakingCoeff(f:Double,g:Float,q:Double):DoubleArray{
  val ff=min(f,sampleRate*0.45);val a=10.0.pow(g/40.0);val w=2*PI*ff/sampleRate
  val alpha=sin(w)/(2*q);val cw=cos(w)
  val b0=1+alpha*a;val b1=-2*cw;val b2=1-alpha*a;val a0=1+alpha/a;val a1=-2*cw;val a2=1-alpha/a
  return doubleArrayOf(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)}
 private fun updateCoeff10(g10:FloatArray,c235:Float,c265:Float){
  val key="$sampleRate|"+g10.joinToString(","){ "%.2f".format(it)}+"|%.2f|%.2f".format(c235,c265)
  if(key==coeff10Key)return;coeff10Key=key
  for(i in 0 until 10)coeff10[i]=peakingCoeff(freqs10[i],g10[i],1.2)
  coeffClarity[0]=peakingCoeff(235.0,c235,1.4);coeffClarity[1]=peakingCoeff(265.0,c265,1.0)}
 private fun eq10(ch:Int,x:Double):Double{
  var y=x;val st=eqState10[ch]
  for(i in 0 until 10){val c=coeff10[i];val s=st[i]
   val out=c[0]*y+c[1]*s[0]+c[2]*s[1]-c[3]*s[2]-c[4]*s[3]
   s[1]=s[0];s[0]=y;s[3]=s[2];s[2]=out;y=out}
  val cs=clarityState[ch]
  for(i in 0 until 2){val c=coeffClarity[i];val s=cs[i]
   val out=c[0]*y+c[1]*s[0]+c[2]*s[1]-c[3]*s[2]-c[4]*s[3]
   s[1]=s[0];s[0]=y;s[3]=s[2];s[2]=out;y=out}
  return y}
 // 耳机官方10段PEQ级联(HeadphoneEq):切耳机时增益/Preamp逐缓冲平滑(约20ms)防爆音,Fc/Q/类型随目标表
 private var hpCoeff=Array(10){doubleArrayOf(1.0,0.0,0.0,0.0,0.0)}
 private var hpState=Array(2){Array(10){DoubleArray(4)}}
 private var hpSmoothGains:FloatArray?=null;private var hpSmoothPreamp=0f;private var hpKey=""
 private var hpLastTable:Array<DoubleArray>?=null // 关耳机时沿用上一张表衰减增益,防曲线瞬间切断
 var hpSettled=true;private set
 private fun shelfCoeff(f:Double,g:Float,q:Double,low:Boolean):DoubleArray{
  val ff=min(f,sampleRate*0.45);val a=10.0.pow(g/40.0);val w=2*PI*ff/sampleRate
  val alpha=sin(w)/(2*q);val cw=cos(w);val sq=2*sqrt(a)*alpha
  val b0:Double;val b1:Double;val b2:Double;val a0:Double;val a1:Double;val a2:Double
  if(low){b0=a*((a+1)-(a-1)*cw+sq);b1=2*a*((a-1)-(a+1)*cw);b2=a*((a+1)-(a-1)*cw-sq)
   a0=(a+1)+(a-1)*cw+sq;a1=-2*((a-1)+(a+1)*cw);a2=(a+1)+(a-1)*cw-sq}
  else{b0=a*((a+1)+(a-1)*cw+sq);b1=-2*a*((a-1)+(a+1)*cw);b2=a*((a+1)+(a-1)*cw-sq)
   a0=(a+1)-(a-1)*cw+sq;a1=2*((a-1)-(a+1)*cw);a2=(a+1)-(a-1)*cw-sq}
  return doubleArrayOf(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)}
 /** 每缓冲调用:推进平滑并在变化时重算系数;返回当前Preamp线性增益 */
 private fun updateHpCoeff():Float{
  val h=DspState.headphone;val table=HeadphoneEq.filters(h);if(table!=null)hpLastTable=table
  val targetG=FloatArray(10){table?.get(it)?.get(2)?.toFloat()?:0f}
  val targetPre=HeadphoneEq.preampDb(h)
  var sg=hpSmoothGains;if(sg==null){sg=targetG.copyOf();hpSmoothGains=sg;hpSmoothPreamp=targetPre}
  for(i in 0 until 10){sg[i]+=(targetG[i]-sg[i])*0.2f;if(abs(targetG[i]-sg[i])<0.01f)sg[i]=targetG[i]}
  hpSmoothPreamp+=(targetPre-hpSmoothPreamp)*0.2f
  if(abs(targetPre-hpSmoothPreamp)<0.01f)hpSmoothPreamp=targetPre
  hpSettled=sg.indices.all{abs(targetG[it]-sg[it])<0.02f}&&abs(targetPre-hpSmoothPreamp)<0.02f
  val key="$sampleRate|$h|"+sg.joinToString(","){"%.2f".format(it)}
  if(key!=hpKey){hpKey=key
   for(i in 0 until 10){
    val f=(table?:hpLastTable)?.get(i)
    hpCoeff[i]=when{
     f==null||sg[i]==0f->doubleArrayOf(1.0,0.0,0.0,0.0,0.0)
     f[0]==1.0->shelfCoeff(f[1],sg[i],f[3],true)
     f[0]==2.0->shelfCoeff(f[1],sg[i],f[3],false)
     else->peakingCoeff(f[1],sg[i],f[3])}}}
  return 10f.pow(hpSmoothPreamp/20f)}
 private fun hpEq(ch:Int,x:Double):Double{
  var y=x;val st=hpState[ch]
  for(i in 0 until 10){val c=hpCoeff[i];val s=st[i]
   val out=c[0]*y+c[1]*s[0]+c[2]*s[1]-c[3]*s[2]-c[4]*s[3]
   s[1]=s[0];s[0]=y;s[3]=s[2];s[2]=out;y=out}
  return y}
 // 超重低音酒吧档(0.3.210,仅Effect.BASS,clubMix 0->1平滑门控,其它音效数学上与旧版一致):
 // 25Hz二阶Butterworth高通(12dB/oct砍次声,40Hz仅-0.65dB);整混音100Hz互补分频LR4(24dB/oct):
 // 主路LR4高通+超低路LR4低通*subGain,两路同相无80-120Hz抵消坑(陡低通直叠全频实测挖坑-2.5dB,故用互补分频);
 // 动态只压超低增益部分(1+(subGain-1)*dyn),阈值0.26/攻25ms保鼓点瞬态/放150ms防泵;限幅天花板0.80->0.90只防破音
 private var clubMix=0f;private var clubEnv=0f
 private var masterMix=0f // 至臻门控平滑0->1:胶水/限幅/软削随开关渐变防爆音
 private var clubHp25State=Array(2){DoubleArray(4)}
 private var clubLpState=Array(2){Array(2){DoubleArray(4)}}
 private var clubHpState=Array(2){Array(2){DoubleArray(4)}}
 private var clubCoeffKey=""
 private var clubHp25Coeff=doubleArrayOf(1.0,0.0,0.0,0.0,0.0)
 private var clubLpCoeff=doubleArrayOf(1.0,0.0,0.0,0.0,0.0)
 private var clubHpCoeff=doubleArrayOf(1.0,0.0,0.0,0.0,0.0)
 private fun rbjLpHp(f:Double,low:Boolean):DoubleArray{ // Butterworth Q=0.7071
  val ff=min(f,sampleRate*0.45);val w=2*PI*ff/sampleRate
  val alpha=sin(w)/(2*0.70710678);val cw=cos(w)
  val b0:Double;val b1:Double;val b2:Double
  if(low){b0=(1-cw)/2;b1=1-cw;b2=(1-cw)/2}else{b0=(1+cw)/2;b1=-(1+cw);b2=(1+cw)/2}
  val a0=1+alpha;val a1=-2*cw;val a2=1-alpha
  return doubleArrayOf(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)}
 private fun updateClubCoeff(){if(clubCoeffKey=="$sampleRate")return;clubCoeffKey="$sampleRate"
  clubHp25Coeff=rbjLpHp(25.0,false);clubLpCoeff=rbjLpHp(100.0,true);clubHpCoeff=rbjLpHp(100.0,false)}
 private fun biquadRun(c:DoubleArray,s:DoubleArray,x:Double):Double{
  val y=c[0]*x+c[1]*s[0]+c[2]*s[1]-c[3]*s[2]-c[4]*s[3]
  s[1]=s[0];s[0]=x;s[3]=s[2];s[2]=y;return y}
 // 殿堂混响：Schroeder 4 并联反馈梳状(低通阻尼) + 2 串联全通，左右延迟错开去相关
 private val combMsL=floatArrayOf(29.7f,31.1f,34.5f,36.9f);private val combMsR=floatArrayOf(30.3f,32.9f,35.3f,37.7f)
 private var combL=Array(4){FloatArray(0)};private var combR=Array(4){FloatArray(0)}
 private var combPosL=IntArray(4);private var combPosR=IntArray(4)
 private var combLpL=FloatArray(4);private var combLpR=FloatArray(4)
 private var apL=Array(2){FloatArray(0)};private var apR=Array(2){FloatArray(0)}
 private var apPosL=IntArray(2);private var apPosR=IntArray(2)
 private fun hall(ch:Int,x:Float,fb:Float=0.82f):Float{
  val combs=if(ch==0)combL else combR;val pos=if(ch==0)combPosL else combPosR;val lp=if(ch==0)combLpL else combLpR
  var sum=0f
  for(i in 0 until 4){val buf=combs[i];if(buf.isEmpty())continue
   val y=buf[pos[i]];lp[i]+=0.28f*(y-lp[i]) // 高频阻尼，尾音不刺
   buf[pos[i]]=x*0.55f+lp[i]*fb;pos[i]=(pos[i]+1)%buf.size;sum+=y}
  var y=sum*0.25f
  val aps=if(ch==0)apL else apR;val apos=if(ch==0)apPosL else apPosR
  for(i in 0 until 2){val buf=aps[i];if(buf.isEmpty())continue
   val b=buf[apos[i]];val o=b-y*0.5f;buf[apos[i]]=y+b*0.5f;apos[i]=(apos[i]+1)%buf.size;y=o}
  return y}
 private fun updateCoeff(g:FloatArray){val key="$sampleRate|"+g.joinToString(",")
  if(key==coeffKey)return;coeffKey=key
  for(i in 0 until 5){
   val f=min(freqs[i],sampleRate*0.45);val a=10.0.pow(g[i]/40.0)
   val w=2*PI*f/sampleRate;val cw=cos(w)
   if(i==0||i==4){ // 60Hz低搁架/14k高搁架(RBJ shelf,S=1),比峰值更自然不轰头
    val alpha=sin(w)/2*sqrt(2.0);val sq=2*sqrt(a)*alpha
    val b0:Double;val b1:Double;val b2:Double;val a0:Double;val a1:Double;val a2:Double
    if(i==0){b0=a*((a+1)-(a-1)*cw+sq);b1=2*a*((a-1)-(a+1)*cw);b2=a*((a+1)-(a-1)*cw-sq)
     a0=(a+1)+(a-1)*cw+sq;a1=-2*((a-1)+(a+1)*cw);a2=(a+1)+(a-1)*cw-sq}
    else{b0=a*((a+1)+(a-1)*cw+sq);b1=-2*a*((a-1)+(a+1)*cw);b2=a*((a+1)+(a-1)*cw-sq)
     a0=(a+1)-(a-1)*cw+sq;a1=2*((a-1)-(a+1)*cw);a2=(a+1)-(a-1)*cw-sq}
    coeff[i]=doubleArrayOf(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)
   }else{
    val alpha=sin(w)/(2*1.0) // Q=1
    val b0=1+alpha*a;val b1=-2*cw;val b2=1-alpha*a
    val a0=1+alpha/a;val a1=-2*cw;val a2=1-alpha/a
    coeff[i]=doubleArrayOf(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)}}}
 private fun eq(ch:Int,x:Double):Double{
  var y=x;val st=eqState[ch]
  for(i in 0 until 5){val c=coeff[i];val s=st[i]
   val out=c[0]*y+c[1]*s[0]+c[2]*s[1]-c[3]*s[2]-c[4]*s[3]
   s[1]=s[0];s[0]=y;s[3]=s[2];s[2]=out;y=out}
  return y}
 private var convL:IrConvolver?=null;private var convR:IrConvolver?=null
 // 0.3.52真实HRIR短FIR:MIT KEMAR(Gardner & Martin 1994,免费使用需署名,来源仅记于此注释)diffuse均衡 elev0 方位110度128抽头44.1kHz,
 // 系数已含混合增益0.65*0.55/能量归一;后环绕虚拟扬声器Ls/Rs=∓Side经∓110度HRIR渲染,35%保留旧去相关保单声道
 private val hrirContra=floatArrayOf(-0.000008f,-0.000008f,0.000000f,0.000000f,0.000000f,0.000008f,0.000000f,0.000000f,0.000008f,0.000000f,0.000000f,0.000000f,0.000008f,0.000000f,0.000008f,0.000024f,0.000000f,0.000016f,0.000008f,0.000016f,-0.000039f,0.000055f,0.000071f,-0.000047f,0.000134f,0.000063f,0.000063f,0.001551f,0.009362f,0.003716f,-0.006023f,0.002480f,0.004834f,0.001598f,0.002480f,0.006944f,0.018865f,0.021117f,0.011330f,0.010385f,0.007417f,0.003701f,0.002740f,-0.001244f,0.005716f,0.010456f,0.008236f,0.010928f,0.008944f,0.001661f,-0.002669f,-0.003393f,-0.006795f,-0.009322f,-0.009574f,-0.008716f,-0.008047f,-0.008141f,-0.006118f,-0.004779f,-0.004141f,-0.003795f,-0.003102f,-0.003488f,-0.004299f,-0.004236f,-0.004622f,-0.004787f,-0.004519f,-0.004078f,-0.003779f,-0.004055f,-0.003819f,-0.003638f,-0.003653f,-0.004480f,-0.004559f,-0.004055f,-0.004094f,-0.003354f,-0.003480f,-0.003346f,-0.003118f,-0.003142f,-0.003102f,-0.003102f,-0.002362f,-0.002023f,-0.002008f,-0.001992f,-0.001866f,-0.001543f,-0.001567f,-0.001488f,-0.001803f,-0.001677f,-0.001457f,-0.001197f,-0.001142f,-0.001425f,-0.001276f,-0.001646f,-0.001590f,-0.001409f,-0.001378f,-0.001331f,-0.001417f,-0.001559f,-0.001835f,-0.001716f,-0.001512f,-0.001346f,-0.001268f,-0.001205f,-0.001126f,-0.001134f,-0.001094f,-0.001268f,-0.001157f,-0.000874f,-0.000583f,-0.000417f,-0.000181f,-0.000024f,-0.000008f,-0.000039f,-0.000118f,-0.000102f)
 private val hrirIpsi=floatArrayOf(-0.002512f,0.003716f,-0.005401f,0.007007f,-0.003393f,0.124149f,-0.000433f,-0.196735f,0.064775f,0.080837f,-0.021125f,0.067578f,0.150660f,-0.026093f,-0.077782f,0.094143f,0.084601f,-0.013716f,-0.037659f,-0.019046f,-0.030116f,0.006504f,-0.014377f,-0.056571f,-0.023164f,-0.018841f,-0.010550f,-0.000016f,-0.003393f,0.000402f,-0.003890f,-0.004488f,-0.008086f,-0.021148f,-0.027061f,-0.005000f,-0.012976f,-0.013920f,-0.009928f,-0.010921f,-0.002732f,-0.001992f,-0.004102f,-0.004118f,-0.002457f,-0.007645f,-0.007055f,-0.006787f,-0.004803f,-0.001520f,-0.003000f,-0.004283f,-0.002622f,-0.002567f,-0.000236f,-0.001071f,-0.002929f,-0.005307f,-0.004023f,-0.003819f,-0.002992f,-0.001748f,-0.002425f,-0.002527f,-0.002842f,-0.000984f,-0.000937f,0.000417f,0.000551f,-0.000134f,-0.001732f,-0.001276f,-0.001362f,-0.001244f,-0.000110f,0.000528f,-0.001102f,-0.001370f,-0.000425f,0.000118f,-0.000024f,-0.000102f,-0.000157f,-0.001094f,-0.000945f,-0.001213f,-0.000559f,0.000228f,0.000842f,0.000386f,-0.000331f,-0.001102f,-0.000378f,0.000504f,0.001220f,0.000866f,-0.000276f,-0.001425f,-0.001409f,0.000063f,0.001024f,0.000740f,-0.000417f,-0.001008f,-0.001378f,-0.000646f,0.000520f,0.000921f,-0.000134f,-0.001220f,-0.001488f,-0.000591f,0.000732f,0.001567f,0.001252f,0.000496f,0.000354f,0.000677f,0.001276f,0.001165f,0.000945f,0.000669f,0.000559f,0.000472f,0.000937f,0.001338f,0.001189f,0.000882f)
 private var hrirC=FloatArray(0);private var hrirI=FloatArray(0)
 private var hrirRing=FloatArray(0);private var hrirPos=0
 private fun initHrir(){
  val n=(128.0*sampleRate/44100.0).toInt().coerceAtLeast(16)
  fun resample(src:FloatArray):FloatArray{val out=FloatArray(n);val sc=sqrt(44100.0/sampleRate).toFloat()
   for(i in 0 until n){val pos=i.toDouble()*127.0/(n-1);val i0=pos.toInt().coerceIn(0,127);val i1=min(i0+1,127);val fr=(pos-i0).toFloat()
    out[i]=(src[i0]*(1-fr)+src[i1]*fr)*sc};return out}
  hrirC=resample(hrirContra);hrirI=resample(hrirIpsi);hrirRing=FloatArray(n);hrirPos=0}

 private var lvlCount=0
 // 48段FFT计量:2048点Hann窗,每1024采样算一次(约43Hz/bin@44.1k),只读不改音频
 private val fftBuf=FloatArray(2048);private var fftPos=0;private var fftCount=0
 private val fftRe=FloatArray(2048);private val fftIm=FloatArray(2048)
 private fun feedSpectrum(mono:Float){
  fftBuf[fftPos]=mono;fftPos=(fftPos+1)%2048
  if(++fftCount<1024)return;fftCount=0
  for(i in 0 until 2048){val v=fftBuf[(fftPos+i)%2048]
   val win=0.5f-0.5f*cos(2*PI*i/2047).toFloat();fftRe[i]=v*win;fftIm[i]=0f}
  // 迭代FFT
  var j=0;for(i in 1 until 2048){var bit=1024;while(j and bit!=0){j=j xor bit;bit=bit shr 1};j=j or bit
   if(i<j){var t=fftRe[i];fftRe[i]=fftRe[j];fftRe[j]=t;t=fftIm[i];fftIm[i]=fftIm[j];fftIm[j]=t}}
  var len=2;while(len<=2048){val ang=-2*PI/len;val wr=cos(ang).toFloat();val wi=sin(ang).toFloat()
   var i=0;while(i<2048){var cwr=1f;var cwi=0f
    for(k in 0 until len/2){val ur=fftRe[i+k];val ui=fftIm[i+k]
     val vr=fftRe[i+k+len/2]*cwr-fftIm[i+k+len/2]*cwi;val vi=fftRe[i+k+len/2]*cwi+fftIm[i+k+len/2]*cwr
     fftRe[i+k]=ur+vr;fftIm[i+k]=ui+vi;fftRe[i+k+len/2]=ur-vr;fftIm[i+k+len/2]=ui-vi
     val nwr=cwr*wr-cwi*wi;cwi=cwr*wi+cwi*wr;cwr=nwr}
    i+=len};len=len shl 1}
  val out=FloatArray(48);val binHz=sampleRate/2048.0
  for(b in 0 until 48){
   val f0=40.0*Math.pow(400.0,b/48.0);val f1=40.0*Math.pow(400.0,(b+1)/48.0)
   val b0=max(1,(f0/binHz).toInt());val b1=min(1023,max(b0,(f1/binHz).toInt()))
   var mx=0f;var sum=0f;var cnt=0
   for(k in b0..b1){val mag=sqrt(fftRe[k]*fftRe[k]+fftIm[k]*fftIm[k])*4f/2048f
    if(mag>mx)mx=mag;sum+=mag;cnt++}
   val mean=if(cnt>0)sum/cnt else 0f
   // 低频窄带均值,高频宽带均值*0.72+峰值*0.28保留镲片(文档8.5)
   val amp=if(b<20)mean else mean*0.72f+mx*0.28f
   // dB映射-65~-5到0~1(文档三)
   val db=20*log10(amp+1e-6f)
   out[b]=((db+65f)/60f).coerceIn(0f,1f)}
  DspState.spectrum48=out;DspState.spectrumSeq++}
 // 封面A4分频计量(只读不改音频):低120Hz下/中250-2500人声带/高6kHz上,原声直通与音效链同一口径
 private var meterBassEnv=0f;private var meterMidEnv=0f;private var meterHighEnv=0f
 private var bpLp120=0f;private var bpLp2500=0f;private var bpLp6000=0f;private var bpHpLp=0f;private var meterHpLp=0f
 private var limGain=1f;private var hpLpL=0f;private var hpLpR=0f
 private var smoothParams:FloatArray?=null;private var smoothGains:FloatArray?=null
 private val tpHistL=FloatArray(8);private val tpHistR=FloatArray(8) // 真峰值4x sinc插值历史
 private fun sincPeak(h:FloatArray):Float{var pk=0f
  for(k in 1..3){val x=k/4f;var sum=0f
   for(j in 0..7){val d=3f+x-j;if(abs(d)<4f){val w=0.5f+0.5f*cos(PI*d/4).toFloat()
    val sc=if(abs(d)<1e-6f)1f else (sin(PI*d)/(PI*d)).toFloat();sum+=h[j]*sc*w}}
   pk=max(pk,abs(sum))};return pk}
 private val laBuf=FloatArray(96*2);private var laPos=0 // 前瞻限幅延迟线96采样≈2.2ms
 private fun softClip(x:Float,mix:Float=0f):Float{ // mix取酒吧/至臻较大者:封顶随之抬高,只防破音不压量感
  val knee=0.71f+0.09f*mix;val span=0.09f+0.01f*mix
  val a=abs(x);if(a<=knee)return x
  return sign(x)*(knee+span*tanh((a-knee)/span))} // 渐近封顶:普通0.80/至臻约0.84/酒吧档0.90
 override fun onConfigure(input:AudioProcessor.AudioFormat):AudioProcessor.AudioFormat{
  if(input.encoding!=C.ENCODING_PCM_16BIT||input.sampleRate<=0||input.channelCount<=0)
   throw AudioProcessor.UnhandledAudioFormatException(input)
  sampleRate=input.sampleRate;channels=input.channelCount
  val n=(sampleRate*0.06).toInt()+16
  ringSide=FloatArray(n);ringL=FloatArray(n);ringR=FloatArray(n);ringMid=FloatArray(n);ringPos=0;coeffKey=""
  val dn=(sampleRate*0.005).toInt()+16;decorXL=FloatArray(dn);decorYL=FloatArray(dn);decorXR=FloatArray(dn);decorYR=FloatArray(dn);decorPos=0
  combL=Array(4){FloatArray((sampleRate*combMsL[it]/1000f).toInt().coerceAtLeast(16))}
  combR=Array(4){FloatArray((sampleRate*combMsR[it]/1000f).toInt().coerceAtLeast(16))}
  combPosL=IntArray(4);combPosR=IntArray(4);combLpL=FloatArray(4);combLpR=FloatArray(4)
  apL=arrayOf(FloatArray((sampleRate*0.005f).toInt().coerceAtLeast(8)),FloatArray((sampleRate*0.0017f).toInt().coerceAtLeast(8)))
  apR=arrayOf(FloatArray((sampleRate*0.0053f).toInt().coerceAtLeast(8)),FloatArray((sampleRate*0.0019f).toInt().coerceAtLeast(8)))
  apPosL=IntArray(2);apPosR=IntArray(2)
  convL=IrConvolver(sampleRate,0);convR=IrConvolver(sampleRate,1);initHrir()
  return input}
 override fun queueInput(input:ByteBuffer){
  val size=input.remaining();if(size==0)return
  val out=replaceOutputBuffer(size);out.order(ByteOrder.nativeOrder())
  if(channels>2||ringSide.size<2){out.put(input);out.flip();return}
  val targetP=DspState.params();val targetG=DspState.gainsDb();val targetG10=DspState.gains10Db()
  var sp=smoothParams;if(sp==null){sp=targetP.copyOf();smoothParams=sp}
  var sg=smoothGains;if(sg==null){sg=targetG.copyOf();smoothGains=sg}
  var sg10=smoothGains10;if(sg10==null){sg10=targetG10.copyOf();smoothGains10=sg10}
  for(i in sg10.indices){sg10[i]+=(targetG10[i]-sg10[i])*0.2f;if(abs(targetG10[i]-sg10[i])<0.01f)sg10[i]=targetG10[i]}
  // 切音效/耳机时参数与EQ增益平滑过渡(约20ms),防爆音;全关且已过渡完才直通
  for(i in sg.indices){sg[i]+=(targetG[i]-sg[i])*0.2f;if(abs(targetG[i]-sg[i])<0.01f)sg[i]=targetG[i]}
  val hpPreampLin=updateHpCoeff() // 耳机10段平滑推进(直通判断前也要推进,关耳机过渡完才直通)
  val settled=sp.indices.all{it==3||abs(targetP[it]-sp[it])<0.002f}&&sg.indices.all{abs(targetG[it]-sg[it])<0.02f}&&hpSettled&&(DspState.masterOn||masterMix<0.01f)
  if(DspState.bypass&&settled){ // 直通也测分频电平供封面A4(只读duplicate不消费输入,音频原样透传)
   // 旧版高中低共用同一RMS,柱子整排同起同落不跟频段;改一阶分频:低<120/中250-2500/高>6000
   val dup=input.duplicate().order(ByteOrder.nativeOrder());var sum=0.0;var cnt=0
   fun mlp(fc:Double)=(1-exp(-2*PI*fc/sampleRate)).toFloat()
   val m120=mlp(120.0);val m2500=mlp(2500.0);val m6000=mlp(6000.0);val mEnv=mlp(30.0)
   while(dup.remaining()>=2*channels){
    var m=dup.short/32768f;if(channels==2)m=(m+dup.short/32768f)*0.5f
    sum+=m*m;cnt++;feedSpectrum(m)
    bpLp120+=m120*(m-bpLp120);bpLp2500+=m2500*(m-bpLp2500);bpLp6000+=m6000*(m-bpLp6000)
    val hp=m-bpLp6000;bpHpLp+=m6000*(hp-bpHpLp) // 二阶高通:人声1k不漏进高音带冒星(仿真验证)
    meterBassEnv+=mEnv*(abs(bpLp120)-meterBassEnv)
    meterMidEnv+=mEnv*(abs(bpLp2500)-meterMidEnv) // 中频原始包络,发布时减低频包络防鼓点串中
    meterHighEnv+=mEnv*(abs(hp-bpHpLp)-meterHighEnv)}
   val rms=if(cnt>0)sqrt(sum/cnt).toFloat() else 0f
   DspState.bassLevel=(meterBassEnv*4.2f).coerceIn(0f,1f)
   DspState.midLevel=(max(0f,meterMidEnv-0.9f*meterBassEnv)*5.0f).coerceIn(0f,1f)
   DspState.highLevel=(meterHighEnv*9.0f).coerceIn(0f,1f)
   DspState.level=max((rms*2.6f).coerceIn(0f,1f),
    max(DspState.bassLevel,max(DspState.midLevel,DspState.highLevel)))
   out.put(input);out.flip();return}
  updateCoeff(sg);updateCoeff10(sg10,sp[22],sp[23]);updateClubCoeff()
  val clubTarget=if(DspState.effect==Effect.BASS&&!DspState.bassLimit)1f else 0f // A酒吧走100Hz互补分频;B最早版clubMix=0恢复旧结构:22Hz高通/70Hz一阶subSig/动态阈值0.12/限幅天花板0.80/软削封顶0.80
  val masterTargetMix=if(DspState.masterOn)1f else 0f
  val p=sp;p[3]=targetP[3] // 延迟量直接切,增益平滑防爆音
  var center=p[0];var sideGain=p[1];var rear=p[2]
  val rearDelay=(sampleRate*p[3]/1000f).toInt().coerceIn(1,ringSide.size-1)
  var refl=p[4];var bassAdd=p[5];var airAdd=p[6];var makeup=p[7];var hallWet=p[8];var hallFb=p[9];var hrtf=p[10];var irWet=p[11];var dynBass=p[12];var deess=p[13];var rearMid=p[14];var harmGain=p[15];var vocalFocus=p[16];var exciter=p[17];var punch=p[18];var decor=p[19];var transient=p[20];var subGain=p[21]
  fun ms(v:Float)=(sampleRate*v/1000f).toInt().coerceIn(1,ringL.size-1)
  val tapL1=ms(7f);val tapL2=ms(17f);val tapL3=ms(29f) // 早期反射多抽头,左右不同延迟+极性去相关造包围
  val tapR1=ms(11f);val tapR2=ms(23f);val tapR3=ms(37f)
  // 一阶低通系数：后环绕 7kHz、低频提取 120Hz、空气感 7kHz、反射 4kHz
  fun lp(fc:Double)= (1-exp(-2*PI*fc/sampleRate)).toFloat()
  val aSide=lp(7000.0);val aBass=lp(120.0);val aAir=lp(7000.0);val aRefl=lp(4000.0)
  val aSideLow=lp(180.0);val aHarmHp=lp(110.0);val aHarmLp=lp(650.0);val aEnv=(1-exp(-2*PI*2/sampleRate)).toFloat()
  val aPres36=lp(3600.0);val aPres700=lp(700.0);val aBassFast=(1-exp(-2*PI*60/sampleRate)).toFloat()
  val aSub=lp(70.0);val aTransFast=(1-exp(-2*PI*80/sampleRate)).toFloat();val aTransSlow=(1-exp(-2*PI*8/sampleRate)).toFloat()
  val decorDL=(sampleRate*0.0031f).toInt().coerceAtLeast(1);val decorDR=(sampleRate*0.0043f).toInt().coerceAtLeast(1)
  val aHp=lp(22.0);val aMidLp=lp(2500.0);val aBassEnv=lp(8.0);val aDe8=lp(8000.0);val aDe45=lp(4500.0);val aDeEnv=lp(60.0) // 0.3.121采样率正确系数(旧硬编码只对44.1kHz准,48kHz频点漂移)
  val aMeter=lp(30.0) // 封面A4计量包络
  val clubAtt=(1-exp(-1.0/(sampleRate*0.025))).toFloat();val clubRel=(1-exp(-1.0/(sampleRate*0.150))).toFloat() // 酒吧动态攻25ms/放150ms
  input.order(ByteOrder.nativeOrder())
  while(input.remaining()>=2*channels){
   for(i in p.indices)if(i!=3)p[i]+=(targetP[i]-p[i])*0.002f
   center=p[0];sideGain=p[1];rear=p[2];refl=p[4];bassAdd=p[5];airAdd=p[6];makeup=p[7];hallWet=p[8];hallFb=p[9];hrtf=p[10];irWet=p[11];dynBass=p[12];deess=p[13];rearMid=p[14];harmGain=p[15];vocalFocus=p[16];exciter=p[17];punch=p[18];decor=p[19];transient=p[20];subGain=p[21]
   var l=input.short/32768f
   var r=if(channels==2)input.short/32768f else l
   clubMix+=(clubTarget-clubMix)*0.002f;if(abs(clubTarget-clubMix)<0.001f)clubMix=clubTarget
   masterMix+=(masterTargetMix-masterMix)*0.002f;if(abs(masterTargetMix-masterMix)<0.001f)masterMix=masterTargetMix
   hpLpL+=aHp*(l-hpLpL);hpLpR+=aHp*(r-hpLpR)
   val clubInL=biquadRun(clubHp25Coeff,clubHp25State[0],l.toDouble()).toFloat() // 状态常跑保热,仅超重低音混入
   val clubInR=biquadRun(clubHp25Coeff,clubHp25State[1],r.toDouble()).toFloat()
   l=(l-hpLpL)*(1f-clubMix)+clubInL*clubMix;r=(r-hpLpR)*(1f-clubMix)+clubInR*clubMix // 22Hz高通(酒吧档25Hz二阶)去次声
   val mid=(l+r)*0.5f;val side=(l-r)*0.5f;feedSpectrum(mid)
   // 后环绕：Side 低通延迟（Haas），左右反相去相关
   sideLp+=aSide*(side-sideLp)
   val rearSig=ringSide[(ringPos-rearDelay+ringSide.size)%ringSide.size]
   ringSide[ringPos]=sideLp
   midLp+=aMidLp*(mid-midLp)
   val rearMidSig=ringMid[(ringPos-rearDelay+ringMid.size)%ringMid.size]
   ringMid[ringPos]=midLp
   // 早期反射：交叉馈送（左反射进右、右反射进左），不同延迟去相关
   reflLpL+=aRefl*(l-reflLpL);reflLpR+=aRefl*(r-reflLpR)
   val reflFromR=-0.55f*ringR[(ringPos-tapR1+ringR.size)%ringR.size]+0.38f*ringR[(ringPos-tapR2+ringR.size)%ringR.size]-0.24f*ringR[(ringPos-tapR3+ringR.size)%ringR.size]
   val reflFromL=0.55f*ringL[(ringPos-tapL1+ringL.size)%ringL.size]-0.38f*ringL[(ringPos-tapL2+ringL.size)%ringL.size]+0.24f*ringL[(ringPos-tapL3+ringL.size)%ringL.size]
   ringL[ringPos]=reflLpL;ringR[ringPos]=reflLpR
   ringPos=(ringPos+1)%ringSide.size
   // .1 低频：Mid 低通提取
   bassLp+=aBass*(mid-bassLp)
   bassEnv+=aBassEnv*(abs(bassLp)-bassEnv)
   val bassDynOld=if(dynBass>0f)1f/(1f+dynBass*max(0f,bassEnv-0.12f)/0.12f) else 1f
   val bassDynClub=1f/(1f+dynBass*max(0f,clubEnv-0.26f)/0.26f) // 酒吧档阈值0.26只管峰值,clubEnv由分频超低路更新(1采样延迟)
   val bassDyn=bassDynOld*(1f-clubMix)+bassDynClub*clubMix
   // HRTF方向感:对侧声ITD 0.35ms延迟+ILD低通衰减交叉馈送(CIPIC方向),单声道兼容+包围定位
   val itd=(sampleRate*0.00035f).toInt().coerceAtLeast(1)
   val crossL=ringR[(ringPos-itd+ringR.size)%ringR.size];val crossR=ringL[(ringPos-itd+ringL.size)%ringL.size]
   // 分频拓宽:180Hz以下Side不放大(低频结实/单声道不发虚),中高频拓宽;已宽的歌自适应收,窄的歌补
   sideLowLp+=aSideLow*(side-sideLowLp)
   midEnv+=aEnv*(abs(mid)-midEnv);sideEnv+=aEnv*(abs(side)-sideEnv)
   val ratio=sideEnv/(midEnv+1e-4f)
   val adapt=if(sideGain>1.1f)(1.12f-0.45f*max(0f,ratio-0.35f)).coerceIn(0.78f,1.12f) else 1f
   val effSide=min(sideGain,0.90f)*sideLowLp+sideGain*adapt*(side-sideLowLp)
   // 低频谐波:饱和提取110-650Hz谐波,小喇叭也听得到量感,不推峰值不破音
   val sat=0.5f*(tanh(1.1f*(prevBassLp+bassLp))+tanh(2.2f*bassLp));prevBassLp=bassLp; // 中点2x抗混叠饱和harmHpLp+=aHarmHp*(sat-harmHpLp);harmLp+=aHarmLp*((sat-harmHpLp)-harmLp)
   val harm=harmGain*harmLp
   // 临场带(700-3.6k Mid)+激励器(高频饱和)+贝斯瞬态冲击(快慢包络差):15组实测人声临场+1.4dB/HiFi高频+0.8dB/响度差0.15dB
   presLp36+=aPres36*(mid-presLp36);presLp700+=aPres700*(mid-presLp700)
   midAirLp+=aAir*(mid-midAirLp)
   bassFastEnv+=aBassFast*(abs(bassLp)-bassFastEnv)
   // 瞬态塑形:2.5k高通快慢包络差只增强起音,细节/鼓点更立体不推响度;动态次低频70Hz受bassDyn管理不轰头
   val hpMid=mid-midLp;transFastEnv+=aTransFast*(abs(hpMid)-transFastEnv);transSlowEnv+=aTransSlow*(abs(hpMid)-transSlowEnv)
   subLp+=aSub*(mid-subLp);val subSig=subGain*bassDyn*subLp*(1f-clubMix) // 酒吧档超低走互补分频路,旧70Hz一阶叠加关闭防相位糊
   val airRes=mid-midAirLp;val extra=vocalFocus*(presLp36-presLp700)+exciter*0.5f*(tanh(1.25f*(prevAirRes+(mid-midAirLp)))+tanh(2.5f*(mid-midAirLp)))+punch*max(0f,bassFastEnv-bassEnv)*sign(bassLp)+transient*min(1.2f,max(0f,transFastEnv-transSlowEnv)/(transSlowEnv+0.02f))*hpMid;prevAirRes=airRes
   // 封面A4计量(只读):中=2500Hz下原始包络(发布减低频),高=7kHz二阶高通,与直通口径一致
   meterMidEnv+=aMeter*(abs(midLp)-meterMidEnv)
   meterHpLp+=aAir*(airRes-meterHpLp)
   meterHighEnv+=aMeter*(abs(airRes-meterHpLp)-meterHighEnv)
   // 后环绕去相关全通(左右3.1/4.3ms不同延迟):包围保留,单声道/外放损失实测全景-1.45→-1.19dB/现场-1.29→-1.16dB
   var rearL=rearSig;var rearR=-rearSig
   if(decor>0f&&decorXL.isNotEmpty()){
    val sz=decorXL.size;val c=0.55f
    val apL=-c*rearSig+decorXL[(decorPos-decorDL+sz)%sz]+c*decorYL[(decorPos-decorDL+sz)%sz]
    val apR=-c*(-rearSig)+decorXR[(decorPos-decorDR+sz)%sz]+c*decorYR[(decorPos-decorDR+sz)%sz]
    decorXL[decorPos]=rearSig;decorYL[decorPos]=apL;decorXR[decorPos]=-rearSig;decorYR[decorPos]=apR;decorPos=(decorPos+1)%sz
    rearL=(1f-decor)*rearSig+decor*apL;rearR=(1f-decor)*(-rearSig)+decor*apR}
   if(rear>0.03f&&hrirRing.isNotEmpty()){ // HRIR渲染后环绕对:Rs=+rearSig@+110度,Ls=-rearSig@-110度(镜像)
    hrirRing[hrirPos]=rearSig;var hL=0f;var hR=0f;val hn=hrirRing.size
    for(k in 0 until hn){val v=hrirRing[(hrirPos-k+hn)%hn];hR+=v*hrirI[k];hL+=v*hrirC[k]} // Rs贡献
    for(k in 0 until hn){val v=-hrirRing[(hrirPos-k+hn)%hn];hL+=v*hrirI[k];hR+=v*hrirC[k]} // Ls贡献(镜像)
    hrirPos=(hrirPos+1)%hn
    rearL=0.35f*rearL+hL;rearR=0.35f*rearR+hR}
   var outL=center*mid+effSide+rear*(rearL+rearMid*rearMidSig)+refl*reflFromR+bassAdd*bassDyn*bassLp+hrtf*crossL+harm+extra+subSig
   var outR=center*mid-effSide+rear*(rearR+rearMid*rearMidSig)+refl*reflFromL+bassAdd*bassDyn*bassLp+hrtf*crossR+harm+extra+subSig
   // 空气感：高频残差
   airLpL+=aAir*(outL-airLpL);airLpR+=aAir*(outR-airLpR)
   outL+=airAdd*(outL-airLpL);outR+=airAdd*(outR-airLpR)
   if(hallWet>0f){outL+=hallWet*hall(0,outL,hallFb);outR+=hallWet*hall(1,outR,hallFb)}
   if(irWet>0f){val cl=convL;val cr=convR;if(cl!=null&&cr!=null){outL+=irWet*cl.process(outL);outR+=irWet*cr.process(outR)}}
   // 酒吧互补分频(整混音进分频保相位一致):LR4高通100主路+LR4低通100超低路*增益,状态常跑保热
   val clubLpL=biquadRun(clubLpCoeff,clubLpState[0][1],biquadRun(clubLpCoeff,clubLpState[0][0],outL.toDouble()))
   val clubLpR=biquadRun(clubLpCoeff,clubLpState[1][1],biquadRun(clubLpCoeff,clubLpState[1][0],outR.toDouble()))
   val clubHpL=biquadRun(clubHpCoeff,clubHpState[0][1],biquadRun(clubHpCoeff,clubHpState[0][0],outL.toDouble()))
   val clubHpR=biquadRun(clubHpCoeff,clubHpState[1][1],biquadRun(clubHpCoeff,clubHpState[1][0],outR.toDouble()))
   val clubLpMono=((clubLpL+clubLpR)*0.5).toFloat()
   clubEnv+=(if(abs(clubLpMono)>clubEnv)clubAtt else clubRel)*(abs(clubLpMono)-clubEnv)
   if(clubMix>0f){val subBoost=1f+(subGain-1f)*bassDynClub // 动态只压增益部分,不压平直主路
    outL=outL*(1f-clubMix)+(clubHpL+subBoost*clubLpL).toFloat()*clubMix
    outR=outR*(1f-clubMix)+(clubHpR+subBoost*clubLpR).toFloat()*clubMix}
   // 耳机官方10段PEQ+官方Preamp:在音效EQ之后、去齿/动态/限幅之前(线性级联,曲线本身精确)
   outL=(hpEq(0,eq10(0,eq(0,outL.toDouble())))*makeup*hpPreampLin).toFloat()
   outR=(hpEq(1,eq10(1,eq(1,outR.toDouble())))*makeup*hpPreampLin).toFloat()
   if(deess>0f){ // 动态去齿音:4.5-8kHz带通,立体声联动包络(取大)保声像不漂移
    deLp8L+=aDe8*(outL-deLp8L);deLp45L+=aDe45*(outL-deLp45L);val bandL=deLp8L-deLp45L
    deLp8R+=aDe8*(outR-deLp8R);deLp45R+=aDe45*(outR-deLp45R);val bandR=deLp8R-deLp45R
    deEnvL+=aDeEnv*(max(abs(bandL),abs(bandR))-deEnvL);val deG=deess*((deEnvL-0.015f)/0.03f).coerceIn(0f,1f)
    outL-=deG*bandL;outR-=deG*bandR}
   // 0.3.51动态EQ+多频段动态:200-400Hz浑浊带包络驱动动态净空(只在浑浊时压,不伤人声厚度)+三频段温和压缩(母带胶水,最大约1.5dB)
   run{val a400=lp(400.0);val a200=lp(200.0);val aMudEnv=lp(6.0);val a150=lp(150.0);val a6k=lp(6000.0);val aMbEnv=lp(10.0)
    // 立体声联动:包络取左右大者,左右同增益,声像不被动态处理拉偏(0.3.121)
    mudLp400L+=a400*(outL-mudLp400L);mudLp200L+=a200*(outL-mudLp200L);val mudL=mudLp400L-mudLp200L
    mudLp400R+=a400*(outR-mudLp400R);mudLp200R+=a200*(outR-mudLp200R);val mudR=mudLp400R-mudLp200R
    mudEnvL+=aMudEnv*(max(abs(mudL),abs(mudR))-mudEnvL);val mudG=0.28f*(1f+0.25f*masterMix)*((mudEnvL-0.03f)/0.05f).coerceIn(0f,1f)
    outL-=mudG*mudL;outR-=mudG*mudR
    mbLowLpL+=a150*(outL-mbLowLpL);mbHighLpL+=a6k*(outL-mbHighLpL);val hiL=outL-mbHighLpL;val midL2=outL-mbLowLpL-hiL
    mbLowLpR+=a150*(outR-mbLowLpR);mbHighLpR+=a6k*(outR-mbHighLpR);val hiR=outR-mbHighLpR;val midR2=outR-mbLowLpR-hiR
    mbEnvLowL+=aMbEnv*(max(abs(mbLowLpL),abs(mbLowLpR))-mbEnvLowL);mbEnvMidL+=aMbEnv*(max(abs(midL2),abs(midR2))-mbEnvMidL);mbEnvHighL+=aMbEnv*(max(abs(hiL),abs(hiR))-mbEnvHighL)
    // 至臻胶水压缩适度加强(峰值增益衰减约1-2dB量级),随masterMix渐变
    val glue=1f+0.45f*masterMix
    val mbThr=0.18f+0.14f*clubMix;val mbCoef=(0.14f-0.06f*clubMix)*glue // 酒吧档低频段压缩阈值0.18->0.32/系数0.14->0.08,只管峰值不压量感
    val gLow=1f/(1f+mbCoef*max(0f,mbEnvLowL-mbThr)/mbThr);val gMid=1f/(1f+0.10f*glue*max(0f,mbEnvMidL-0.16f)/0.16f);val gHi=1f/(1f+0.12f*glue*max(0f,mbEnvHighL-0.06f)/0.06f)
    outL=mbLowLpL*gLow+midL2*gMid+hiL*gHi;outR=mbLowLpR*gLow+midR2*gMid+hiR*gHi}
   // 前瞻联动限幅:增益按未来峰值平滑(攻0.5ms/放80ms),输出延迟96采样,无瞬态硬压泵感
   for(i in 0..6){tpHistL[i]=tpHistL[i+1];tpHistR[i]=tpHistR[i+1]};tpHistL[7]=outL;tpHistR[7]=outR
   val pk=max(max(abs(outL),abs(outR)),max(sincPeak(tpHistL),sincPeak(tpHistR))) // 4x采样间真峰值估计
   // 限幅天花板:普通0.80,至臻抬到约0.84(保留真峰值余量不贴顶),
   // 酒吧档0.88不变;三者取大不叠加
   val ceiling=max(0.80f+0.04f*masterMix,0.80f+0.08f*clubMix)
   val target=min(1f,ceiling/max(pk,1e-6f))
   val coef=if(target<limGain)0.044f else 0.00028f+0.00092f*clubMix;limGain+=coef*(target-limGain) // 0.3.234酒吧档释放0.004->0.0012,响度对齐后限幅只防爆,保kick起音/间隔对比;其它音效clubMix=0不变
   val dl=laBuf[laPos*2];val dr=laBuf[laPos*2+1];laBuf[laPos*2]=outL;laBuf[laPos*2+1]=outR;laPos=(laPos+1)%96
   val clipMix=max(clubMix,0.4f*masterMix)
   val postGain=1f;outL=softClip(dl*limGain*postGain,clipMix);outR=softClip(dr*limGain*postGain,clipMix)
   if(++lvlCount>=512){lvlCount=0 // 约86Hz发布分频包络:低=bassFastEnv(120Hz下) 中=人声带 高=空气带
    DspState.bassLevel=(bassFastEnv*4.2f).coerceIn(0f,1f)
    DspState.midLevel=(max(0f,meterMidEnv-0.9f*bassFastEnv)*5.0f).coerceIn(0f,1f)
    DspState.highLevel=(meterHighEnv*9.0f).coerceIn(0f,1f)
    DspState.level=max(DspState.bassLevel,max(DspState.midLevel,DspState.highLevel))}
   out.putShort((outL*32767f).toInt().coerceIn(-32768,32767).toShort())
   if(channels==2)out.putShort((outR*32767f).toInt().coerceIn(-32768,32767).toShort())
  }
  if(input.hasRemaining())out.put(input) // 不完整帧原样透传，防输入不消费导致播放链卡住
  out.flip()}
 override fun onFlush(){ringSide.fill(0f);ringL.fill(0f);ringR.fill(0f);ringMid.fill(0f);midLp=0f;bassEnv=0f;deLp8L=0f;deLp45L=0f;deLp8R=0f;deLp45R=0f;deEnvL=0f;deEnvR=0f
  combL.forEach{it.fill(0f)};combR.forEach{it.fill(0f)};apL.forEach{it.fill(0f)};apR.forEach{it.fill(0f)}
  combLpL.fill(0f);combLpR.fill(0f)
  convL?.reset();convR?.reset();hrirRing.fill(0f);hrirPos=0
  limGain=1f;laBuf.fill(0f);laPos=0;tpHistL.fill(0f);tpHistR.fill(0f);smoothParams=DspState.params();smoothGains=DspState.gainsDb();smoothGains10=DspState.gains10Db();coeff10Key="";hpKey="";hpSmoothGains=null;hpState=Array(2){Array(10){DoubleArray(4)}};eqState10=Array(2){Array(10){DoubleArray(4)}};clarityState=Array(2){Array(2){DoubleArray(4)}};hpLpL=0f;hpLpR=0f;sideLp=0f;bassLp=0f;airLpL=0f;airLpR=0f;reflLpL=0f;reflLpR=0f;sideLowLp=0f;midEnv=0f;sideEnv=0f;harmHpLp=0f;harmLp=0f;presLp36=0f;presLp700=0f;midAirLp=0f;bassFastEnv=0f;subLp=0f;transFastEnv=0f;transSlowEnv=0f;prevBassLp=0f;prevAirRes=0f;decorXL.fill(0f);decorYL.fill(0f);decorXR.fill(0f);decorYR.fill(0f);decorPos=0;mudLp400L=0f;mudLp200L=0f;mudEnvL=0f;mudLp400R=0f;mudLp200R=0f;mudEnvR=0f;mbLowLpL=0f;mbHighLpL=0f;mbLowLpR=0f;mbHighLpR=0f;mbEnvLowL=0f;mbEnvMidL=0f;mbEnvHighL=0f;mbEnvLowR=0f;mbEnvMidR=0f;mbEnvHighR=0f
  fftBuf.fill(0f);fftPos=0;fftCount=0;DspState.spectrum48=FloatArray(48)
  meterBassEnv=0f;meterMidEnv=0f;meterHighEnv=0f;bpLp120=0f;bpLp2500=0f;bpLp6000=0f;bpHpLp=0f;meterHpLp=0f
  eqState=Array(2){Array(5){DoubleArray(4)}}
  clubMix=if(DspState.effect==Effect.BASS&&!DspState.bassLimit)1f else 0f;masterMix=if(DspState.masterOn)1f else 0f;clubEnv=0f;clubHp25State=Array(2){DoubleArray(4)};clubLpState=Array(2){Array(2){DoubleArray(4)}};clubHpState=Array(2){Array(2){DoubleArray(4)}}}
 override fun onReset(){onFlush();coeffKey=""}
}
