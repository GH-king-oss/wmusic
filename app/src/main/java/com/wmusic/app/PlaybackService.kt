package com.wmusic.app
import android.app.Service;import android.content.Intent;import android.os.IBinder
/** 后台播放服务骨架：后续接 MediaSession + 精简 mpv 音频内核。 */
class PlaybackService:Service(){override fun onBind(i:Intent?):IBinder?=null}
