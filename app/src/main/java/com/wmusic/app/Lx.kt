package com.wmusic.app
import android.content.Context
data class LxSource(val name:String,val author:String,val version:String,val file:String,var enabled:Boolean=true)
object LxEngine{
 @Volatile var status:String="stub"
 fun sources(c:Context):MutableList<LxSource> = mutableListOf()
 fun saveSources(c:Context,l:List<LxSource>){}
 fun importScript(c:Context,script:String,origin:String):LxSource = LxSource("x","","","")
 fun importOnline(c:Context,url:String):LxSource = importScript(c,"","")
 fun delete(c:Context,s:LxSource){}
 fun resolveUrl(c:Context,song:Song,quality:String="320k"):String = throw IllegalStateException("stub")
 fun lyric(c:Context,song:Song):String = ""
}
