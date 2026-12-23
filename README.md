# 万律归宗 wmusic 0.2.0
竖版大字体音乐App：星光菜单选中放大发光。

已实现：主页三模式/22分类随机/排行榜TOP/新歌、搜索（热门顶部拉开距离/亮灯框/语音/历史/结果）、
落雪音源在线+本地导入（QuickJS沙箱，lx.request代理、crypto md5/aes）、平台公开接口搜索，
MediaPlayer直连播放+下一首解析/头部512KB内存预取、后台前台服务+通知+MediaSession、
歌词LRC同步滚动、粒子封面、上划下一首下划上一首、收藏/下载(本地文件,批量删除)/歌单本地存储、
酷我听感音效切换（全景环绕5.1/纯净人声/超重低音/HiFi/虚拟现场）+耳机曲线
AKG K240 MKII/Sony XM5/AirPods Pro（可不勾选外放）。

未完成/待真机验证：精简mpv音频内核未替换（现MediaPlayer兜底，FLAC/杜比等格式受系统限制）、
音源脚本兼容度需真机导入实测、音效为听感近似非酷我私有算法、图标为矢量占位待换定稿高清图。
不内置破解源、不绕会员，播放链接由用户导入音源解析。

## 0.3.0
- 定稿图标（icon.b64 构建解码 PNG）
- mpv 音频内核优先（vo=null/vid=no 精简音频，af 音效），6秒无进度自动 MediaPlayer 兜底
- 落雪 rsaEncrypt / zlib inflate/deflate 兼容
