package com.wmusic.app
/** 播放/音源/音效接口骨架，未实现部分不冒充完成。
 * Mine 框架思路（粒子可视化自研）+ 落雪 LX 音源兼容（QuickJS 沙箱、在线/本地导入）。
 * mpv 精简：只留音频解码/网络/af 滤镜，去视频 vo/字幕渲染；直连秒播，下一首头部内存缓存预取。
 * 音效按酷我听感：全景环绕5.1主入口、纯净人声、超重低音、一键HiFi、虚拟现场，手动开默认关。
 * 耳机官方曲线：AKG K240 MKII / Sony XM5 / AirPods Pro，可不勾选（外放关）。 */
enum class Effect{ PANORAMA_51, VOCAL, BASS, HIFI, LIVE }
enum class Headphone{ NONE, AKG_K240_MKII, SONY_XM5, AIRPODS_PRO }
interface AudioEngine{ fun play(url:String); fun pause(); fun setEffect(e:Effect?); fun setHeadphone(h:Headphone) }
interface SourceEngine{ suspend fun importOnline(url:String); suspend fun importLocal(path:String); suspend fun resolve(songId:String):String? }
