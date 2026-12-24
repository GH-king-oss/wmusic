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
 @Volatile var effect:Effect=Effect.NONE
 @Volatile var headphone:Headphone=Headphone.NONE
 // 5 段 EQ 增益 dB（60/230/910/3.6k/14k）：音效+耳机叠加，钳制 ±12
 fun gainsDb():FloatArray{
  val base=when(effect){
   Effect.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Effect.PANORAMA_51->floatArrayOf(7f,3f,-1f,5f,8f)
   Effect.VOCAL->floatArrayOf(-4f,-1f,7f,6f,2f)
   Effect.BASS->floatArrayOf(11f,7f,0f,-1f,0f)
   Effect.HIFI->floatArrayOf(4f,1f,2f,4f,6f)
   Effect.LIVE->floatArrayOf(5f,3f,0f,4f,5f)}
  val hp=when(headphone){
   Headphone.NONE->floatArrayOf(0f,0f,0f,0f,0f)
   Headphone.AKG->floatArrayOf(6f,3f,0f,-2f,3f)
   Headphone.SONY->floatArrayOf(-5f,-2f,2f,3f,3f)
   Headphone.AIRPODS->floatArrayOf(2f,0f,3f,3f,2f)}
  return FloatArray(5){(base[it]+hp[it]).coerceIn(-12f,12f)}}
 // center, side, rear, rearDelayMs, reflect, bassAdd, airAdd, makeup, hallWet(殿堂混响)
 fun params():FloatArray=when(effect){
  Effect.NONE->floatArrayOf(1f,1f,0f,15f,0f,0f,0f,1f,0f)
  Effect.PANORAMA_51->floatArrayOf(0.88f,2.20f,0.75f,16f,0.35f,0.65f,0.35f,0.84f,0.34f)
  Effect.VOCAL->floatArrayOf(1.08f,0.45f,0.08f,12f,0.06f,-0.15f,0.20f,0.95f,0.08f)
  Effect.BASS->floatArrayOf(1f,1.15f,0.20f,14f,0.08f,1.20f,0f,0.82f,0.10f)
  Effect.HIFI->floatArrayOf(0.98f,1.45f,0.35f,14f,0.15f,0.40f,0.55f,0.88f,0.16f)
  Effect.LIVE->floatArrayOf(0.90f,1.90f,0.85f,20f,0.45f,0.45f,0.25f,0.82f,0.48f)}
 val bypass get()=effect==Effect.NONE&&headphone==Headphone.NONE
}

class SurroundProcessor:BaseAudioProcessor(){
 private var sampleRate=44100;private var channels=2
 // 延迟线（后环绕 Side + 左右早期反射），最长 60ms
 private var ringSide=FloatArray(0);private var ringL=FloatArray(0);private var ringR=FloatArray(0)
 private var ringPos=0
 private var sideLp=0f;private var bassLp=0f;private var airLpL=0f;private var airLpR=0f
 private var reflLpL=0f;private var reflLpR=0f
 // 5 段 RBJ 峰值 EQ（每声道独立状态）
 private val freqs=doubleArrayOf(60.0,230.0,910.0,3600.0,14000.0)
 private var coeff=Array(5){DoubleArray(5)} // b0 b1 b2 a1 a2
 private var eqState=Array(2){Array(5){DoubleArray(4)}} // x1 x2 y1 y2
 private var coeffKey=""
 // 殿堂混响：Schroeder 4 并联反馈梳状(低通阻尼) + 2 串联全通，左右延迟错开去相关
 private val combMsL=floatArrayOf(29.7f,31.1f,34.5f,36.9f);private val combMsR=floatArrayOf(30.3f,32.9f,35.3f,37.7f)
 private var combL=Array(4){FloatArray(0)};private var combR=Array(4){FloatArray(0)}
 private var combPosL=IntArray(4);private var combPosR=IntArray(4)
 private var combLpL=FloatArray(4);private var combLpR=FloatArray(4)
 private var apL=Array(2){FloatArray(0)};private var apR=Array(2){FloatArray(0)}
 private var apPosL=IntArray(2);private var apPosR=IntArray(2)
 private fun hall(ch:Int,x:Float):Float{
  val combs=if(ch==0)combL else combR;val pos=if(ch==0)combPosL else combPosR;val lp=if(ch==0)combLpL else combLpR
  var sum=0f
  for(i in 0 until 4){val buf=combs[i];if(buf.isEmpty())continue
   val y=buf[pos[i]];lp[i]+=0.28f*(y-lp[i]) // 高频阻尼，尾音不刺
   buf[pos[i]]=x*0.55f+lp[i]*0.82f;pos[i]=(pos[i]+1)%buf.size;sum+=y}
  var y=sum*0.25f
  val aps=if(ch==0)apL else apR;val apos=if(ch==0)apPosL else apPosR
  for(i in 0 until 2){val buf=aps[i];if(buf.isEmpty())continue
   val b=buf[apos[i]];val o=b-y*0.5f;buf[apos[i]]=y+b*0.5f;apos[i]=(apos[i]+1)%buf.size;y=o}
  return y}
 private fun updateCoeff(){
  val g=DspState.gainsDb();val key="$sampleRate|"+g.joinToString(",")
  if(key==coeffKey)return;coeffKey=key
  for(i in 0 until 5){
   val f=min(freqs[i],sampleRate*0.45);val a=10.0.pow(g[i]/40.0)
   val w=2*PI*f/sampleRate;val alpha=sin(w)/(2*1.0) // Q=1
   val b0=1+alpha*a;val b1=-2*cos(w);val b2=1-alpha*a
   val a0=1+alpha/a;val a1=-2*cos(w);val a2=1-alpha/a
   coeff[i]=doubleArrayOf(b0/a0,b1/a0,b2/a0,a1/a0,a2/a0)}}
 private fun eq(ch:Int,x:Double):Double{
  var y=x;val st=eqState[ch]
  for(i in 0 until 5){val c=coeff[i];val s=st[i]
   val out=c[0]*y+c[1]*s[0]+c[2]*s[1]-c[3]*s[2]-c[4]*s[3]
   s[1]=s[0];s[0]=y;s[3]=s[2];s[2]=out;y=out}
  return y}
 private fun softClip(x:Float):Float{
  val a=abs(x);if(a<=0.85f)return x
  return sign(x)*(0.85f+0.15f*tanh((a-0.85f)/0.15f))}
 override fun onConfigure(input:AudioProcessor.AudioFormat):AudioProcessor.AudioFormat{
  if(input.encoding!=C.ENCODING_PCM_16BIT||input.sampleRate<=0||input.channelCount<=0)
   throw AudioProcessor.UnhandledAudioFormatException(input)
  sampleRate=input.sampleRate;channels=input.channelCount
  val n=(sampleRate*0.06).toInt()+16
  ringSide=FloatArray(n);ringL=FloatArray(n);ringR=FloatArray(n);ringPos=0;coeffKey=""
  combL=Array(4){FloatArray((sampleRate*combMsL[it]/1000f).toInt().coerceAtLeast(16))}
  combR=Array(4){FloatArray((sampleRate*combMsR[it]/1000f).toInt().coerceAtLeast(16))}
  combPosL=IntArray(4);combPosR=IntArray(4);combLpL=FloatArray(4);combLpR=FloatArray(4)
  apL=arrayOf(FloatArray((sampleRate*0.005f).toInt().coerceAtLeast(8)),FloatArray((sampleRate*0.0017f).toInt().coerceAtLeast(8)))
  apR=arrayOf(FloatArray((sampleRate*0.0053f).toInt().coerceAtLeast(8)),FloatArray((sampleRate*0.0019f).toInt().coerceAtLeast(8)))
  apPosL=IntArray(2);apPosR=IntArray(2)
  return input}
 override fun queueInput(input:ByteBuffer){
  val size=input.remaining();if(size==0)return
  val out=replaceOutputBuffer(size);out.order(ByteOrder.nativeOrder())
  if(DspState.bypass||channels>2||ringSide.size<2){out.put(input);out.flip();return}
  updateCoeff()
  val p=DspState.params()
  val center=p[0];val sideGain=p[1];val rear=p[2]
  val rearDelay=(sampleRate*p[3]/1000f).toInt().coerceIn(1,ringSide.size-1)
  val refl=p[4];val bassAdd=p[5];val airAdd=p[6];val makeup=p[7];val hallWet=if(p.size>8)p[8] else 0f
  val reflDelayL=(sampleRate*0.023f).toInt().coerceIn(1,ringL.size-1)
  val reflDelayR=(sampleRate*0.031f).toInt().coerceIn(1,ringR.size-1)
  // 一阶低通系数：后环绕 7kHz、低频提取 120Hz、空气感 7kHz、反射 4kHz
  fun lp(fc:Double)= (1-exp(-2*PI*fc/sampleRate)).toFloat()
  val aSide=lp(7000.0);val aBass=lp(120.0);val aAir=lp(7000.0);val aRefl=lp(4000.0)
  input.order(ByteOrder.nativeOrder())
  while(input.remaining()>=2*channels){
   val l=input.short/32768f
   val r=if(channels==2)input.short/32768f else l
   val mid=(l+r)*0.5f;val side=(l-r)*0.5f
   // 后环绕：Side 低通延迟（Haas），左右反相去相关
   sideLp+=aSide*(side-sideLp)
   val rearSig=ringSide[(ringPos-rearDelay+ringSide.size)%ringSide.size]
   ringSide[ringPos]=sideLp
   // 早期反射：交叉馈送（左反射进右、右反射进左），不同延迟去相关
   reflLpL+=aRefl*(l-reflLpL);reflLpR+=aRefl*(r-reflLpR)
   val reflFromR=ringR[(ringPos-reflDelayR+ringR.size)%ringR.size]
   val reflFromL=ringL[(ringPos-reflDelayL+ringL.size)%ringL.size]
   ringL[ringPos]=reflLpL;ringR[ringPos]=reflLpR
   ringPos=(ringPos+1)%ringSide.size
   // .1 低频：Mid 低通提取
   bassLp+=aBass*(mid-bassLp)
   var outL=center*mid+sideGain*side+rear*rearSig+refl*reflFromR+bassAdd*bassLp
   var outR=center*mid-sideGain*side-rear*rearSig+refl*reflFromL+bassAdd*bassLp
   // 空气感：高频残差
   airLpL+=aAir*(outL-airLpL);airLpR+=aAir*(outR-airLpR)
   outL+=airAdd*(outL-airLpL);outR+=airAdd*(outR-airLpR)
   if(hallWet>0f){outL+=hallWet*hall(0,outL);outR+=hallWet*hall(1,outR)}
   outL=softClip((eq(0,outL.toDouble())*makeup).toFloat())
   outR=softClip((eq(1,outR.toDouble())*makeup).toFloat())
   out.putShort((outL*32767f).toInt().coerceIn(-32768,32767).toShort())
   if(channels==2)out.putShort((outR*32767f).toInt().coerceIn(-32768,32767).toShort())
  }
  if(input.hasRemaining())out.put(input) // 不完整帧原样透传，防输入不消费导致播放链卡住
  out.flip()}
 override fun onFlush(){ringSide.fill(0f);ringL.fill(0f);ringR.fill(0f)
  combL.forEach{it.fill(0f)};combR.forEach{it.fill(0f)};apL.forEach{it.fill(0f)};apR.forEach{it.fill(0f)}
  combLpL.fill(0f);combLpR.fill(0f)
  sideLp=0f;bassLp=0f;airLpL=0f;airLpR=0f;reflLpL=0f;reflLpR=0f
  eqState=Array(2){Array(5){DoubleArray(4)}}}
 override fun onReset(){onFlush();coeffKey=""}
}
