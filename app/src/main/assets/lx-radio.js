/*!
 * @name 万律归宗完整电台
 * @description 共207台（网络音乐电台置顶，含全国与国际台）；全国线路官方源>喜马拉雅>蜻蜓FM>中继源，国际台单条直播源；三个中广台补官方源并排第一
 * @version 1.1.4
 * @author 万律归宗
 */
'use strict';
var STATIONS = [
 {
  "category": "网络音乐电台",
  "name": "清晨音乐台",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/1011/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/1011/64.m3u8",
   "https://ls-hw.qtfm.cn/live/4915/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1011/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4915/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "怀集音乐",
  "aliases": [
   "怀集音乐",
   "怀集音乐之声"
  ],
  "url": "http://live.ximalaya.com/radio-first-page-app/live/966/64.m3u8",
  "urls": [
   "http://live.ximalaya.com/radio-first-page-app/live/966/64.m3u8",
   "https://ls.qingting.fm/live/4804.m3u8?bitrate=64"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "http://live.ximalaya.com/radio-first-page-app/live/966/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls.qingting.fm/live/4804.m3u8?bitrate=64"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "两广之声",
  "url": "https://ls-hw.qtfm.cn/live/20500149/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20500149/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20500149/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "CityFM",
  "url": "https://ls-hw.qtfm.cn/live/20500153/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20500153/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20500153/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "怀旧音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/2629/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/2629/64.m3u8"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/2629/64.m3u8"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲音乐台",
  "url": "http://asiafm.hk:8000/asiafm",
  "urls": [
   "http://asiafm.hk:8000/asiafm",
   "https://live.ximalaya.com/radio-first-page-app/live/764/64.m3u8",
   "https://ls-hw.qtfm.cn/live/4581.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://asiafm.hk:8000/asiafm"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/764/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4581.m3u8"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲经典台",
  "url": "http://goldfm.cn:8000/goldfm",
  "urls": [
   "http://goldfm.cn:8000/goldfm",
   "https://live.ximalaya.com/radio-first-page-app/live/1005/64.m3u8",
   "https://ls-hw.qtfm.cn/live/5021912/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://goldfm.cn:8000/goldfm"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1005/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/5021912/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM HD音乐台",
  "url": "http://asiafm.hk:8000/asiahd",
  "urls": [
   "http://asiafm.hk:8000/asiahd",
   "https://live.ximalaya.com/radio-first-page-app/live/1427/64.m3u8",
   "https://ls-hw.qtfm.cn/live/15318341/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://asiafm.hk:8000/asiahd"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1427/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/15318341/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲粤语台",
  "url": "http://yyt.asiafm.net:8000/asiafm",
  "urls": [
   "http://yyt.asiafm.net:8000/asiafm",
   "https://live.ximalaya.com/radio-first-page-app/live/999/64.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://yyt.asiafm.net:8000/asiafm"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/999/64.m3u8"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲热歌台",
  "url": "http://hot.asiafm.net:8000/asiafm",
  "urls": [
   "http://hot.asiafm.net:8000/asiafm",
   "https://live.ximalaya.com/radio-first-page-app/live/1908/64.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://hot.asiafm.net:8000/asiafm"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1908/64.m3u8"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲天空台",
  "url": "http://funradio.cn:8000/funradio",
  "urls": [
   "http://funradio.cn:8000/funradio",
   "https://live.ximalaya.com/radio-first-page-app/live/2152/64.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://funradio.cn:8000/funradio"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/2152/64.m3u8"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "中广音乐网 FM96",
  "aliases": [
   "i Radio FM96",
   "i Radio",
   "中广音乐网"
  ],
  "url": "http://stream.rcs.revma.com/ks4vsmg3qtzuv",
  "urls": [
   "http://stream.rcs.revma.com/ks4vsmg3qtzuv",
   "https://n03.rcs.revma.com/ndk05tyy2tzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://stream.rcs.revma.com/ks4vsmg3qtzuv"
   },
   {
    "provider": "直播源",
    "url": "https://n03.rcs.revma.com/ndk05tyy2tzuv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "中广流行网 FM103",
  "aliases": [
   "中广流行网FM103",
   "I Like Radio FM103",
   "中广流行网",
   "I Like Radio"
  ],
  "url": "https://stream.rcs.revma.com/aw9uqyxy2tzuv",
  "urls": [
   "https://stream.rcs.revma.com/aw9uqyxy2tzuv",
   "https://n03.rcs.revma.com/aw9uqyxy2tzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com/aw9uqyxy2tzuv"
   },
   {
    "provider": "直播源",
    "url": "https://n03.rcs.revma.com/aw9uqyxy2tzuv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "飞碟电台",
  "aliases": [
   "飞蝶电台",
   "UFO Network"
  ],
  "url": "https://stream.rcs.revma.com:443/em90w4aeewzuv",
  "urls": [
   "https://stream.rcs.revma.com:443/em90w4aeewzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com:443/em90w4aeewzuv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "飞扬 FM89.5",
  "url": "https://stream.rcs.revma.com:443/e0tdah74hv8uv",
  "urls": [
   "https://stream.rcs.revma.com:443/e0tdah74hv8uv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com:443/e0tdah74hv8uv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "TW Best Radio 90.3",
  "url": "https://stream.rcs.revma.com/zr7xzec59duvv",
  "urls": [
   "https://stream.rcs.revma.com/zr7xzec59duvv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com/zr7xzec59duvv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "TW Best Radio 93.5",
  "url": "https://n06.rcs.revma.com/vh0xgcc59duvv",
  "urls": [
   "https://n06.rcs.revma.com/vh0xgcc59duvv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://n06.rcs.revma.com/vh0xgcc59duvv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "TW Best Radio 98.9",
  "url": "https://stream.rcs.revma.com/fkdywbc59duvv",
  "urls": [
   "https://stream.rcs.revma.com/fkdywbc59duvv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com/fkdywbc59duvv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "HK Bridge Radio",
  "url": "https://das-edge11-live365-dal03.cdnstream.com/a57743_2",
  "urls": [
   "https://das-edge11-live365-dal03.cdnstream.com/a57743_2"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://das-edge11-live365-dal03.cdnstream.com/a57743_2"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "HK Apple Fm",
  "url": "https://ice.apple-fm.net:8443/apple-fm.mp3",
  "urls": [
   "https://ice.apple-fm.net:8443/apple-fm.mp3"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://ice.apple-fm.net:8443/apple-fm.mp3"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "HK Sunny IP",
  "url": "http://procyon.shoutca.st:8492/listen.mp3",
  "urls": [
   "http://procyon.shoutca.st:8492/listen.mp3"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://procyon.shoutca.st:8492/listen.mp3"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "891线上音乐",
  "aliases": [
   "891线上音乐",
   "FM891"
  ],
  "url": "https://live.fm891.net/96k.aac",
  "urls": [
   "https://live.fm891.net/96k.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.fm891.net/96k.aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "动听音乐台",
  "url": "https://ls-hw.qtfm.cn/live/5022107/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/5022107/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/5022107/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "顺德音乐之声",
  "aliases": [
   "顺德音乐",
   "顺德音乐之声",
   "佛山电台顺德广播"
  ],
  "url": "https://ls-hw.qtfm.cn/live/20500150/64k.m3u8",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20500150/64k.m3u8",
   "https://ls-hw.qtfm.cn/live/20500150/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20500150/64k.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20500150/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "云梦音乐台",
  "aliases": [
   "云梦音乐",
   "云梦音乐台"
  ],
  "url": "https://ls-hw.qtfm.cn/live/20500187/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20500187/64k.m3u8?format=aac",
   "https://lhttp.qtfm.cn/live/20500187/64k.mp3"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20500187/64k.m3u8?format=aac"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://lhttp.qtfm.cn/live/20500187/64k.mp3"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "中广新闻网 BccNews",
  "url": "http://stream.rcs.revma.com/78fm9wyy2tzuv",
  "urls": [
   "http://stream.rcs.revma.com/78fm9wyy2tzuv",
   "https://n03.rcs.revma.com/78fm9wyy2tzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://stream.rcs.revma.com/78fm9wyy2tzuv"
   },
   {
    "provider": "直播源",
    "url": "https://n03.rcs.revma.com/78fm9wyy2tzuv"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "Ifeng (Phoenix)",
  "aliases": [
   "Ifeng",
   "Phoenix",
   "凤凰"
  ],
  "url": "http://playtv-live.ifeng.com/live/06OLEEWQKN4_audio.m3u8",
  "urls": [
   "http://playtv-live.ifeng.com/live/06OLEEWQKN4_audio.m3u8"
  ],
  "lines": [
   {
    "provider": "凤凰",
    "url": "http://playtv-live.ifeng.com/live/06OLEEWQKN4_audio.m3u8"
   }
  ]
 },
 {
  "category": "网络音乐电台",
  "name": "News98",
  "url": "http://stream.rcs.revma.com/pntx1639ntzuv",
  "urls": [
   "http://stream.rcs.revma.com/pntx1639ntzuv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://stream.rcs.revma.com/pntx1639ntzuv"
   }
  ]
 },
 {
  "category": "马来西亚",
  "name": "【马来西亚】GoXuan 华语流行",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/RAKITAAAC.aac",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/RAKITAAAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/RAKITAAAC.aac"
   }
  ]
 },
 {
  "category": "马来西亚",
  "name": "【马来西亚】988 FM 华语",
  "url": "https://28103.live.streamtheworld.com/988_FMAAC.aac",
  "urls": [
   "https://28103.live.streamtheworld.com/988_FMAAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://28103.live.streamtheworld.com/988_FMAAC.aac"
   }
  ]
 },
 {
  "category": "马来西亚",
  "name": "【马来西亚】AFO Radio Chinese 华语",
  "url": "https://stream.rcs.revma.com/7x3gv2y4bshvv",
  "urls": [
   "https://stream.rcs.revma.com/7x3gv2y4bshvv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.rcs.revma.com/7x3gv2y4bshvv"
   }
  ]
 },
 {
  "category": "马来西亚",
  "name": "【马来西亚】MY FM 华语流行",
  "url": "https://stream.rcs.revma.com/hc3unrtbv4uvv",
  "urls": [
   "https://stream.rcs.revma.com/hc3unrtbv4uvv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.rcs.revma.com/hc3unrtbv4uvv"
   }
  ]
 },
 {
  "category": "马来西亚",
  "name": "【马来西亚】Melody FM 华语经典",
  "url": "https://stream.rcs.revma.com/2u1n6dtbv4uvv",
  "urls": [
   "https://stream.rcs.revma.com/2u1n6dtbv4uvv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.rcs.revma.com/2u1n6dtbv4uvv"
   }
  ]
 },
 {
  "category": "马来西亚",
  "name": "【马来西亚】CITYPlus FM 华语",
  "url": "https://stream.rcs.revma.com/9ykdmcawe1bwv",
  "urls": [
   "https://stream.rcs.revma.com/9ykdmcawe1bwv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.rcs.revma.com/9ykdmcawe1bwv"
   }
  ]
 },
 {
  "category": "新加坡",
  "name": "【新加坡】YES 933 华语流行",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/YES933_PREM.aac",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/YES933_PREM.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/YES933_PREM.aac"
   }
  ]
 },
 {
  "category": "新加坡",
  "name": "【新加坡】UFM 100.3 华语",
  "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/UFM_1003AAC.aac",
  "urls": [
   "http://playerservices.streamtheworld.com/api/livestream-redirect/UFM_1003AAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/UFM_1003AAC.aac"
   }
  ]
 },
 {
  "category": "新加坡",
  "name": "【新加坡】Capital 958 资本958 FM95.8（新闻）",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/CAPITAL958FM_PREM.aac",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/CAPITAL958FM_PREM.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/CAPITAL958FM_PREM.aac"
   }
  ]
 },
 {
  "category": "新加坡",
  "name": "【新加坡】LOVE 972 华语经典",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/LOVE972FM_PREM.aac",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/LOVE972FM_PREM.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/LOVE972FM_PREM.aac"
   }
  ]
 },
 {
  "category": "新加坡",
  "name": "【新加坡】Jia 883 华语",
  "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/883JIAAAC.aac",
  "urls": [
   "http://playerservices.streamtheworld.com/api/livestream-redirect/883JIAAAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/883JIAAAC.aac"
   }
  ]
 },
 {
  "category": "全国",
  "name": "CNR音乐之声",
  "url": "https://ngcdn001.cnr.cn/live/yyzs/index.m3u8",
  "urls": [
   "https://ngcdn001.cnr.cn/live/yyzs/index.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://ngcdn001.cnr.cn/live/yyzs/index.m3u8"
   }
  ]
 },
 {
  "category": "全国",
  "name": "CNR经典音乐广播",
  "url": "https://ngcdn001.cnr.cn/live/dszs/index.m3u8",
  "urls": [
   "https://ngcdn001.cnr.cn/live/dszs/index.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://ngcdn001.cnr.cn/live/dszs/index.m3u8"
   }
  ]
 },
 {
  "category": "全国",
  "name": "CNR文艺之声",
  "url": "https://ngcdn001.cnr.cn/live/wyzs/index.m3u8",
  "urls": [
   "https://ngcdn001.cnr.cn/live/wyzs/index.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://ngcdn001.cnr.cn/live/wyzs/index.m3u8"
   }
  ]
 },
 {
  "category": "北京",
  "name": "北京音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/95/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/95/64.m3u8",
   "https://ls-hw.qtfm.cn/live/332/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/95/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/332/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "上海",
  "name": "上海动感101",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/53/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/53/64.m3u8",
   "https://ls-hw.qtfm.cn/live/274/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/53/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/274/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "上海",
  "name": "上海经典音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/54/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/54/64.m3u8",
   "https://ls-hw.qtfm.cn/live/267/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/54/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/267/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "重庆",
  "name": "重庆音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/131/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/131/64.m3u8",
   "https://ls.qingting.fm/live/647.m3u8"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/131/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls.qingting.fm/live/647.m3u8"
   }
  ]
 },
 {
  "category": "河北",
  "name": "河北音乐广播",
  "url": "https://radio.pull.hebtv.com/live/hebyy.m3u8",
  "urls": [
   "https://radio.pull.hebtv.com/live/hebyy.m3u8",
   "https://live.ximalaya.com/radio-first-page-app/live/494/64.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://radio.pull.hebtv.com/live/hebyy.m3u8"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/494/64.m3u8"
   }
  ]
 },
 {
  "category": "河北",
  "name": "石家庄音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1654/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1654/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1654/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "山西",
  "name": "太原音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1185/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1185/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1185/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "山西",
  "name": "山西音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/4932/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/4932/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4932/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "辽宁",
  "name": "辽宁音乐广播",
  "url": "https://rscdn.ajmide.com/r_1637/nglive_1637.m3u8",
  "urls": [
   "https://rscdn.ajmide.com/r_1637/nglive_1637.m3u8",
   "https://ls-hw.qtfm.cn/live/1101/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://rscdn.ajmide.com/r_1637/nglive_1637.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1101/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "辽宁",
  "name": "大连音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1084/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1084/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1084/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "辽宁",
  "name": "沈阳经典音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/5022520/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/5022520/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/5022520/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "吉林",
  "name": "吉林音乐广播",
  "url": "https://live-jlr.jlntv.cn/live/fm927.m3u8",
  "urls": [
   "https://live-jlr.jlntv.cn/live/fm927.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://live-jlr.jlntv.cn/live/fm927.m3u8"
   }
  ]
 },
 {
  "category": "黑龙江",
  "name": "黑龙江音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/4969/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/4969/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4969/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "黑龙江",
  "name": "哈尔滨古典音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/5022338/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/5022338/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/5022338/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "江苏",
  "name": "江苏经典流行音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/538/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/538/64.m3u8",
   "https://ls-hw.qtfm.cn/live/4938/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/538/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4938/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "江苏",
  "name": "南京音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/71/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/71/64.m3u8",
   "https://ls-hw.qtfm.cn/live/4963/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/71/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4963/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "浙江",
  "name": "浙江音乐调频",
  "url": "http://ali-m-l.cztv.com/channels/lantian/fm968/128k.m3u8",
  "urls": [
   "http://ali-m-l.cztv.com/channels/lantian/fm968/128k.m3u8",
   "https://live.ximalaya.com/radio-first-page-app/live/637/64.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://ali-m-l.cztv.com/channels/lantian/fm968/128k.m3u8"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/637/64.m3u8"
   }
  ]
 },
 {
  "category": "浙江",
  "name": "杭州音乐时尚广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/1845/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/1845/64.m3u8"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1845/64.m3u8"
   }
  ]
 },
 {
  "category": "安徽",
  "name": "安徽音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/136/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/136/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1947/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/136/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1947/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "福建",
  "name": "厦门音乐广播",
  "url": "https://rscdn.ajmide.com/r_1275/nglive_1275.m3u8",
  "urls": [
   "https://rscdn.ajmide.com/r_1275/nglive_1275.m3u8",
   "https://ls-hw.qtfm.cn/live/1739/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://rscdn.ajmide.com/r_1275/nglive_1275.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1739/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "福建",
  "name": "福州音乐广播",
  "url": "http://live.zohi.tv/audio/s10001-FM893/index.m3u8",
  "urls": [
   "http://live.zohi.tv/audio/s10001-FM893/index.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://live.zohi.tv/audio/s10001-FM893/index.m3u8"
   }
  ]
 },
 {
  "category": "江西",
  "name": "江西文艺音乐广播",
  "url": "https://fm-live-pull.jxtvcn.com.cn/live-jxrtv/fm1034.m3u8",
  "urls": [
   "https://fm-live-pull.jxtvcn.com.cn/live-jxrtv/fm1034.m3u8",
   "https://live.ximalaya.com/radio-first-page-app/live/608/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1802/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://fm-live-pull.jxtvcn.com.cn/live-jxrtv/fm1034.m3u8"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/608/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1802/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "山东",
  "name": "山东音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/794/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/794/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1665/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/794/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1665/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "山东",
  "name": "青岛音乐体育广播",
  "url": "http://video10.qtv.com.cn/zhiboytgb/manifest.m3u8",
  "urls": [
   "http://video10.qtv.com.cn/zhiboytgb/manifest.m3u8",
   "https://ls-hw.qtfm.cn/live/1677/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://video10.qtv.com.cn/zhiboytgb/manifest.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1677/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "山东",
  "name": "济南音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1671/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1671/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1671/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "河南",
  "name": "河南音乐广播",
  "url": "https://stream.hndt.com/live/yinyue/playlist.m3u8",
  "urls": [
   "https://stream.hndt.com/live/yinyue/playlist.m3u8",
   "https://live.ximalaya.com/radio-first-page-app/live/465/64.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.hndt.com/live/yinyue/playlist.m3u8"
   },
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/465/64.m3u8"
   }
  ]
 },
 {
  "category": "河南",
  "name": "郑州音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/4921/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/4921/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4921/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "湖北",
  "name": "武汉经典音乐广播",
  "url": "https://ls.qingting.fm/live/1297.m3u8",
  "urls": [
   "https://ls.qingting.fm/live/1297.m3u8"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls.qingting.fm/live/1297.m3u8"
   }
  ]
 },
 {
  "category": "湖北",
  "name": "湖北经典音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1296/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1296/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1296/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "湖南",
  "name": "湖南音乐之声芒果音乐台",
  "url": "https://ls-hw.qtfm.cn/live/4979/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/4979/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4979/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "湖南",
  "name": "长沙音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/20847/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20847/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20847/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "广东",
  "name": "广东音乐之声",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/74/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/74/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1260/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/74/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1260/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "广东",
  "name": "深圳飞扬971",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/263/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/263/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1271/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/263/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1271/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "广东",
  "name": "广州金曲音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/20192/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20192/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20192/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "广西",
  "name": "广西音乐台",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/301/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/301/64.m3u8",
   "https://ls-hw.qtfm.cn/live/4875/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/301/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4875/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "广西",
  "name": "南宁交通音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/20767/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20767/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20767/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "海南",
  "name": "海南音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/530/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/530/64.m3u8",
   "https://ls-hw.qtfm.cn/live/4878/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/530/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4878/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "海南",
  "name": "海口音乐广播",
  "url": "https://live2.hkbtv.cn/live/fm916.m3u8",
  "urls": [
   "https://live2.hkbtv.cn/live/fm916.m3u8",
   "https://ls-hw.qtfm.cn/live/20010/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://live2.hkbtv.cn/live/fm916.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20010/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "四川",
  "name": "四川音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/2802/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/2802/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1110/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/2802/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1110/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "贵州",
  "name": "贵州音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/20067/64k.m3u8",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20067/64k.m3u8"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20067/64k.m3u8"
   }
  ]
 },
 {
  "category": "云南",
  "name": "云南音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/904/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/904/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1929/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/904/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1929/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "西藏",
  "name": "西藏都市生活广播",
  "url": "https://satellitepull.cnr.cn/live/wxxzdsshgb/playlist.m3u8",
  "urls": [
   "https://satellitepull.cnr.cn/live/wxxzdsshgb/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://satellitepull.cnr.cn/live/wxxzdsshgb/playlist.m3u8"
   }
  ]
 },
 {
  "category": "陕西",
  "name": "西安音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/1442/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/1442/64.m3u8",
   "https://ls-hw.qtfm.cn/live/1612.m3u8"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1442/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1612.m3u8"
   }
  ]
 },
 {
  "category": "陕西",
  "name": "陕西音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/4873/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/4873/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/4873/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "甘肃",
  "name": "兰州交通音乐广播",
  "url": "https://liveplus.lzr.com.cn/aac_jtyy/HD/live.m3u8",
  "urls": [
   "https://liveplus.lzr.com.cn/aac_jtyy/HD/live.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://liveplus.lzr.com.cn/aac_jtyy/HD/live.m3u8"
   }
  ]
 },
 {
  "category": "青海",
  "name": "青海交通音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/5009/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/5009/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/5009/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "宁夏",
  "name": "宁夏音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/1878/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/1878/64.m3u8",
   "https://ls-hw.qtfm.cn/live/15318294/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1878/64.m3u8"
   },
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/15318294/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "宁夏",
  "name": "银川交通音乐广播",
  "url": "https://rscdn.ajmide.com/r_1199/nglive_1199.m3u8",
  "urls": [
   "https://rscdn.ajmide.com/r_1199/nglive_1199.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://rscdn.ajmide.com/r_1199/nglive_1199.m3u8"
   }
  ]
 },
 {
  "category": "新疆",
  "name": "新疆音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/1364/64.m3u8",
  "urls": [
   "https://live.ximalaya.com/radio-first-page-app/live/1364/64.m3u8"
  ],
  "lines": [
   {
    "provider": "喜马拉雅",
    "url": "https://live.ximalaya.com/radio-first-page-app/live/1364/64.m3u8"
   }
  ]
 },
 {
  "category": "新疆",
  "name": "乌鲁木齐旅游音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1920/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1920/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1920/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "内蒙古",
  "name": "内蒙古音乐之声",
  "url": "https://ls-hw.qtfm.cn/live/1886.m3u8",
  "urls": [
   "https://ls-hw.qtfm.cn/live/1886.m3u8"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/1886.m3u8"
   }
  ]
 },
 {
  "category": "香港",
  "name": "香港电台第四台",
  "url": "https://rthkradio4-live.akamaized.net/hls/live/2040080/radio4/master.m3u8",
  "urls": [
   "https://rthkradio4-live.akamaized.net/hls/live/2040080/radio4/master.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://rthkradio4-live.akamaized.net/hls/live/2040080/radio4/master.m3u8"
   }
  ]
 },
 {
  "category": "香港",
  "name": "香港电台第二台",
  "url": "https://rthkradio2-live.akamaized.net/hls/live/2040078/radio2/master.m3u8",
  "urls": [
   "https://rthkradio2-live.akamaized.net/hls/live/2040078/radio2/master.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://rthkradio2-live.akamaized.net/hls/live/2040078/radio2/master.m3u8"
   }
  ]
 },
 {
  "category": "澳门",
  "name": "澳门电台",
  "url": "https://globallive.tdm.com.mo/live/rch2a.live/playlist.m3u8",
  "urls": [
   "https://globallive.tdm.com.mo/live/rch2a.live/playlist.m3u8",
   "https://globallive.tdm.com.mo/live/rch2a.live/chunklist.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://globallive.tdm.com.mo/live/rch2a.live/playlist.m3u8"
   },
   {
    "provider": "官方chunklist备线(可能轮换)",
    "url": "https://globallive.tdm.com.mo/live/rch2a.live/chunklist.m3u8"
   }
  ]
 },
 {
  "category": "澳门",
  "name": "澳门绿邨电台",
  "url": "https://macaofm995.com/hls1/fm995.m3u8",
  "urls": [
   "https://macaofm995.com/hls1/fm995.m3u8"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://macaofm995.com/hls1/fm995.m3u8"
   }
  ]
 },
 {
  "category": "澳门",
  "name": "澳门CityFM",
  "url": "https://ls-hw.qtfm.cn/live/20500153/64k.m3u8?format=aac",
  "urls": [
   "https://ls-hw.qtfm.cn/live/20500153/64k.m3u8?format=aac"
  ],
  "lines": [
   {
    "provider": "蜻蜓FM",
    "url": "https://ls-hw.qtfm.cn/live/20500153/64k.m3u8?format=aac"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "中广音乐网i Radio FM96",
  "aliases": [
   "i Radio FM96",
   "i Radio",
   "中广音乐网"
  ],
  "url": "http://stream.rcs.revma.com/ks4vsmg3qtzuv",
  "urls": [
   "http://stream.rcs.revma.com/ks4vsmg3qtzuv",
   "https://n03.rcs.revma.com/ndk05tyy2tzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://stream.rcs.revma.com/ks4vsmg3qtzuv"
   },
   {
    "provider": "直播源",
    "url": "https://n03.rcs.revma.com/ndk05tyy2tzuv"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "Hit FM台北之音",
  "aliases": [
   "Hit FM",
   "HitFM",
   "台北之音"
  ],
  "url": "https://breezeradio.com.cn/proxy/audio?url=https%3A%2F%2Fhitoradio-ott2b2.cdn.hinet.net%2Fott2b2-hitoradio%2Fn1077%2Fplaylist.m3u8",
  "urls": [
   "https://breezeradio.com.cn/proxy/audio?url=https%3A%2F%2Fhitoradio-ott2b2.cdn.hinet.net%2Fott2b2-hitoradio%2Fn1077%2Fplaylist.m3u8"
  ],
  "lines": [
   {
    "provider": "中继源",
    "url": "https://breezeradio.com.cn/proxy/audio?url=https%3A%2F%2Fhitoradio-ott2b2.cdn.hinet.net%2Fott2b2-hitoradio%2Fn1077%2Fplaylist.m3u8"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "ICRT FM100",
  "aliases": [
   "ICRT",
   "台北国际社区广播电台"
  ],
  "url": "http://stream.rcs.revma.com/x27mfpztxp3vv",
  "urls": [
   "http://stream.rcs.revma.com/x27mfpztxp3vv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://stream.rcs.revma.com/x27mfpztxp3vv"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "中广流行网I Like Radio FM103",
  "aliases": [
   "中广流行网FM103",
   "I Like Radio FM103",
   "中广流行网",
   "I Like Radio"
  ],
  "url": "https://stream.rcs.revma.com/aw9uqyxy2tzuv",
  "urls": [
   "https://stream.rcs.revma.com/aw9uqyxy2tzuv",
   "https://n03.rcs.revma.com/aw9uqyxy2tzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com/aw9uqyxy2tzuv"
   },
   {
    "provider": "直播源",
    "url": "https://n03.rcs.revma.com/aw9uqyxy2tzuv"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "台湾飞碟电台",
  "aliases": [
   "飞碟电台",
   "UFO Network"
  ],
  "url": "https://stream.rcs.revma.com:443/em90w4aeewzuv",
  "urls": [
   "https://stream.rcs.revma.com:443/em90w4aeewzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "https://stream.rcs.revma.com:443/em90w4aeewzuv"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "高雄港都电台",
  "url": "http://stream.rcs.revma.com/q2m07dc59duvv",
  "urls": [
   "http://stream.rcs.revma.com/q2m07dc59duvv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://stream.rcs.revma.com/q2m07dc59duvv"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】Z100 WHTZ 100.3 纽约流行",
  "url": "https://stream.revma.ihrhls.com/zc1469",
  "urls": [
   "https://stream.revma.ihrhls.com/zc1469"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc1469"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】KIIS-FM 102.7 洛杉矶流行",
  "url": "https://stream.revma.ihrhls.com/zc185",
  "urls": [
   "https://stream.revma.ihrhls.com/zc185"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc185"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】103.5 KTU 纽约流行",
  "url": "https://stream.revma.ihrhls.com/zc1473",
  "urls": [
   "https://stream.revma.ihrhls.com/zc1473"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc1473"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】103.5 KISS FM 芝加哥流行",
  "url": "https://stream.revma.ihrhls.com/zc849",
  "urls": [
   "https://stream.revma.ihrhls.com/zc849"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc849"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】Kiss 108 波士顿流行",
  "url": "https://stream.revma.ihrhls.com/zc1097",
  "urls": [
   "https://stream.revma.ihrhls.com/zc1097"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc1097"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】93.3 FLZ 坦帕流行",
  "url": "https://stream.revma.ihrhls.com/zc681",
  "urls": [
   "https://stream.revma.ihrhls.com/zc681"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc681"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】Star 94.1 亚特兰大流行",
  "url": "https://stream.revma.ihrhls.com/zc253",
  "urls": [
   "https://stream.revma.ihrhls.com/zc253"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc253"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】106.1 KISS FM 达拉斯流行",
  "url": "https://stream.revma.ihrhls.com/zc2245",
  "urls": [
   "https://stream.revma.ihrhls.com/zc2245"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc2245"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】Z104.3 巴尔的摩流行",
  "url": "https://stream.revma.ihrhls.com/zc1077",
  "urls": [
   "https://stream.revma.ihrhls.com/zc1077"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc1077"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】104.3 MYfm KBIG 洛杉矶流行",
  "url": "https://pacificmedia.cdnstream1.com/2785_64.aac",
  "urls": [
   "https://pacificmedia.cdnstream1.com/2785_64.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://pacificmedia.cdnstream1.com/2785_64.aac"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】B96 WBBM 芝加哥流行",
  "url": "https://live.amperwave.net/manifest/audacy-wbbmfmaac-imc",
  "urls": [
   "https://live.amperwave.net/manifest/audacy-wbbmfmaac-imc"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.amperwave.net/manifest/audacy-wbbmfmaac-imc"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】104.1 KRBE 休斯敦流行",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KRBEFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/KRBEFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KRBEFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】99.7 NOW KMVQ 旧金山流行",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KMVQFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/KMVQFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KMVQFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国流行",
  "name": "【美国】Q100 WWWQ 亚特兰大流行",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/WWWQFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/WWWQFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/WWWQFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】Hot 97 WQHT 纽约嘻哈",
  "url": "https://18313.live.streamtheworld.com/WQHTFMAAC.aac",
  "urls": [
   "https://18313.live.streamtheworld.com/WQHTFMAAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://18313.live.streamtheworld.com/WQHTFMAAC.aac"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】Power 105.1 纽约嘻哈",
  "url": "https://stream.revma.ihrhls.com/zc1481",
  "urls": [
   "https://stream.revma.ihrhls.com/zc1481"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc1481"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】Power 106 KPWR 洛杉矶嘻哈",
  "url": "https://14943.live.streamtheworld.com/KPWRAAC.aac",
  "urls": [
   "https://14943.live.streamtheworld.com/KPWRAAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://14943.live.streamtheworld.com/KPWRAAC.aac"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】Real 92.3 KRRL 洛杉矶嘻哈",
  "url": "https://stream.revma.ihrhls.com/zc181",
  "urls": [
   "https://stream.revma.ihrhls.com/zc181"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc181"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】V-103 WVEE 亚特兰大嘻哈",
  "url": "https://live.amperwave.net/manifest/audacy-wveefmaac-imc",
  "urls": [
   "https://live.amperwave.net/manifest/audacy-wveefmaac-imc"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.amperwave.net/manifest/audacy-wveefmaac-imc"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】97.9 The Box KBXX 休斯敦嘻哈",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KBXXFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/KBXXFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KBXXFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】K104 KKDA 达拉斯嘻哈",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KKDAFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/KKDAFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KKDAFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国嘻哈",
  "name": "【美国】Power 96 WPOW 迈阿密嘻哈",
  "url": "https://live.amperwave.net/manifest/audacy-wpowfmaac-imc",
  "urls": [
   "https://live.amperwave.net/manifest/audacy-wpowfmaac-imc"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.amperwave.net/manifest/audacy-wpowfmaac-imc"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】KROQ 106.7 洛杉矶摇滚",
  "url": "https://live.amperwave.net/manifest/audacy-kroqfmaac-imc",
  "urls": [
   "https://live.amperwave.net/manifest/audacy-kroqfmaac-imc"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.amperwave.net/manifest/audacy-kroqfmaac-imc"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】Q104.3 纽约经典摇滚",
  "url": "https://stream.revma.ihrhls.com/zc1465",
  "urls": [
   "https://stream.revma.ihrhls.com/zc1465"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc1465"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】ALT 98.7 KYSR 洛杉矶另类摇滚",
  "url": "https://stream.revma.ihrhls.com/zc201",
  "urls": [
   "https://stream.revma.ihrhls.com/zc201"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.revma.ihrhls.com/zc201"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】KEXP 90.3 西雅图独立音乐",
  "url": "https://kexp.streamguys1.com/kexp160.aac",
  "urls": [
   "https://kexp.streamguys1.com/kexp160.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://kexp.streamguys1.com/kexp160.aac"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】KCRW 89.9 洛杉矶独立音乐",
  "url": "https://streams.kcrw.com/kcrw_aac",
  "urls": [
   "https://streams.kcrw.com/kcrw_aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://streams.kcrw.com/kcrw_aac"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】98 Rock WIYY 巴尔的摩摇滚",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/WIYYFMAAC.aac",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/WIYYFMAAC.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/WIYYFMAAC.aac"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】99.9 KISW 西雅图摇滚",
  "url": "https://live.amperwave.net/manifest/audacy-kiswfmaac-imc",
  "urls": [
   "https://live.amperwave.net/manifest/audacy-kiswfmaac-imc"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.amperwave.net/manifest/audacy-kiswfmaac-imc"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】107.7 The End KNDD 西雅图另类摇滚",
  "url": "https://live.amperwave.net/manifest/audacy-knddfmaac-imc",
  "urls": [
   "https://live.amperwave.net/manifest/audacy-knddfmaac-imc"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live.amperwave.net/manifest/audacy-knddfmaac-imc"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】WMMR 93.3 费城摇滚",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/WMMRFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/WMMRFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/WMMRFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】93X KXXR 明尼阿波利斯摇滚",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KXXRFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/KXXRFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KXXRFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】95.5 KLOS 洛杉矶摇滚",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KLOSFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/KLOSFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/KLOSFMAAC_SC"
   }
  ]
 },
 {
  "category": "美国摇滚",
  "name": "【美国】91X XTRA 圣地亚哥另类摇滚",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/XTRAFMAAC_SC",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/XTRAFMAAC_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/XTRAFMAAC_SC"
   }
  ]
 },
 {
  "category": "日本",
  "name": "【日本】NHK World Radio 国际台（新闻）",
  "url": "https://nhkworld-radio.nhkworld.jp/hls/live/nhkworld-radio-media2/index.m3u8",
  "urls": [
   "https://nhkworld-radio.nhkworld.jp/hls/live/nhkworld-radio-media2/index.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://nhkworld-radio.nhkworld.jp/hls/live/nhkworld-radio-media2/index.m3u8"
   }
  ]
 },
 {
  "category": "日本",
  "name": "【日本】Shonan Beach FM 78.9 湘南海岸社区FM",
  "url": "http://shonanbeachfm.out.airtime.pro:8000/shonanbeachfm_a",
  "urls": [
   "http://shonanbeachfm.out.airtime.pro:8000/shonanbeachfm_a"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://shonanbeachfm.out.airtime.pro:8000/shonanbeachfm_a"
   }
  ]
 },
 {
  "category": "日本",
  "name": "【日本】Listen.moe J-Pop网络台",
  "url": "https://listen.moe/stream",
  "urls": [
   "https://listen.moe/stream"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://listen.moe/stream"
   }
  ]
 },
 {
  "category": "日本",
  "name": "【日本】asia DREAM Japan Hits J-Pop网络台",
  "url": "https://quincy.torontocast.com:2020/stream.mp3",
  "urls": [
   "https://quincy.torontocast.com:2020/stream.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://quincy.torontocast.com:2020/stream.mp3"
   }
  ]
 },
 {
  "category": "日本",
  "name": "【日本】BOX Japan City Pop 城市流行网络台",
  "url": "https://play.streamafrica.net/japancitypop",
  "urls": [
   "https://play.streamafrica.net/japancitypop"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://play.streamafrica.net/japancitypop"
   }
  ]
 },
 {
  "category": "日本",
  "name": "【日本】J1 日本音乐网络台",
  "url": "https://jenny.torontocast.com:8056/stream.nsv",
  "urls": [
   "https://jenny.torontocast.com:8056/stream.nsv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://jenny.torontocast.com:8056/stream.nsv"
   }
  ]
 },
 {
  "category": "韩国",
  "name": "【韩国】MBC FM4U 流行",
  "url": "http://211.33.246.4:32954/radio_fm/myStream.sdp/playlist.m3u8",
  "urls": [
   "http://211.33.246.4:32954/radio_fm/myStream.sdp/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://211.33.246.4:32954/radio_fm/myStream.sdp/playlist.m3u8"
   }
  ]
 },
 {
  "category": "韩国",
  "name": "【韩国】CBS Music FM 93.9 音乐",
  "url": "https://m-aac.cbs.co.kr/cbs939/_definst_/cbs939.stream/playlist.m3u8",
  "urls": [
   "https://m-aac.cbs.co.kr/cbs939/_definst_/cbs939.stream/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://m-aac.cbs.co.kr/cbs939/_definst_/cbs939.stream/playlist.m3u8"
   }
  ]
 },
 {
  "category": "韩国",
  "name": "【韩国】Arirang Radio 英语音乐",
  "url": "http://amdlive-ch03-ctnd-com.akamaized.net/arirang_3ch/arirang_3ch_audio/chunklist_b128000.m3u8",
  "urls": [
   "http://amdlive-ch03-ctnd-com.akamaized.net/arirang_3ch/arirang_3ch_audio/chunklist_b128000.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://amdlive-ch03-ctnd-com.akamaized.net/arirang_3ch/arirang_3ch_audio/chunklist_b128000.m3u8"
   }
  ]
 },
 {
  "category": "韩国",
  "name": "【韩国】TBS eFM 101.3 英语",
  "url": "https://cdnefm.tbs.seoul.kr/tbs/_definst_/tbs_efm_web_360.smil/playlist.m3u8",
  "urls": [
   "https://cdnefm.tbs.seoul.kr/tbs/_definst_/tbs_efm_web_360.smil/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://cdnefm.tbs.seoul.kr/tbs/_definst_/tbs_efm_web_360.smil/playlist.m3u8"
   }
  ]
 },
 {
  "category": "韩国",
  "name": "【韩国】EBS FM 104.5",
  "url": "http://ebsonairiosaod.ebs.co.kr/fmradiobandiaod/bandiappaac/playlist.m3u8",
  "urls": [
   "http://ebsonairiosaod.ebs.co.kr/fmradiobandiaod/bandiappaac/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://ebsonairiosaod.ebs.co.kr/fmradiobandiaod/bandiappaac/playlist.m3u8"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "【台湾】飞扬调频 FM89.5 音乐",
  "url": "https://n13.rcs.revma.com/e0tdah74hv8uv",
  "urls": [
   "https://n13.rcs.revma.com/e0tdah74hv8uv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://n13.rcs.revma.com/e0tdah74hv8uv"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "【台湾】好事联播网 Best Radio FM98.9 音乐",
  "url": "http://202.39.43.67:1935/live/RA000013/chunklist.m3u8",
  "urls": [
   "http://202.39.43.67:1935/live/RA000013/chunklist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://202.39.43.67:1935/live/RA000013/chunklist.m3u8"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "【台湾】中广新闻网 BCC News（新闻）",
  "url": "http://stream.rcs.revma.com/78fm9wyy2tzuv",
  "urls": [
   "http://stream.rcs.revma.com/78fm9wyy2tzuv",
   "https://n03.rcs.revma.com/78fm9wyy2tzuv"
  ],
  "lines": [
   {
    "provider": "官方源",
    "url": "http://stream.rcs.revma.com/78fm9wyy2tzuv"
   },
   {
    "provider": "直播源",
    "url": "https://n03.rcs.revma.com/78fm9wyy2tzuv"
   }
  ]
 },
 {
  "category": "台湾",
  "name": "【台湾】News98 九八新闻台 FM98.1（新闻）",
  "url": "https://n17a-eu.rcs.revma.com/pntx1639ntzuv",
  "urls": [
   "https://n17a-eu.rcs.revma.com/pntx1639ntzuv"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://n17a-eu.rcs.revma.com/pntx1639ntzuv"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】BBC Radio 1 流行",
  "url": "http://as-hls-ww-live.akamaized.net/pool_01505109/live/ww/bbc_radio_one/bbc_radio_one.isml/bbc_radio_one-audio%3d128000.norewind.m3u8",
  "urls": [
   "http://as-hls-ww-live.akamaized.net/pool_01505109/live/ww/bbc_radio_one/bbc_radio_one.isml/bbc_radio_one-audio%3d128000.norewind.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://as-hls-ww-live.akamaized.net/pool_01505109/live/ww/bbc_radio_one/bbc_radio_one.isml/bbc_radio_one-audio%3d128000.norewind.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】BBC Radio 2 流行经典",
  "url": "http://as-hls-ww-live.akamaized.net/pool_74208725/live/ww/bbc_radio_two/bbc_radio_two.isml/bbc_radio_two-audio%3d128000.norewind.m3u8",
  "urls": [
   "http://as-hls-ww-live.akamaized.net/pool_74208725/live/ww/bbc_radio_two/bbc_radio_two.isml/bbc_radio_two-audio%3d128000.norewind.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://as-hls-ww-live.akamaized.net/pool_74208725/live/ww/bbc_radio_two/bbc_radio_two.isml/bbc_radio_two-audio%3d128000.norewind.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】BBC Radio 6 Music 独立摇滚",
  "url": "http://as-hls-ww-live.akamaized.net/pool_81827798/live/ww/bbc_6music/bbc_6music.isml/bbc_6music-audio%3d320000.norewind.m3u8",
  "urls": [
   "http://as-hls-ww-live.akamaized.net/pool_81827798/live/ww/bbc_6music/bbc_6music.isml/bbc_6music-audio%3d320000.norewind.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://as-hls-ww-live.akamaized.net/pool_81827798/live/ww/bbc_6music/bbc_6music.isml/bbc_6music-audio%3d320000.norewind.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】BBC Radio 1Xtra 嘻哈",
  "url": "http://as-hls-ww-live.akamaized.net/pool_92079267/live/ww/bbc_1xtra/bbc_1xtra.isml/bbc_1xtra-audio%3d128000.norewind.m3u8",
  "urls": [
   "http://as-hls-ww-live.akamaized.net/pool_92079267/live/ww/bbc_1xtra/bbc_1xtra.isml/bbc_1xtra-audio%3d128000.norewind.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://as-hls-ww-live.akamaized.net/pool_92079267/live/ww/bbc_1xtra/bbc_1xtra.isml/bbc_1xtra-audio%3d128000.norewind.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】Capital FM 伦敦流行",
  "url": "https://media-ssl.musicradio.com/CapitalUK",
  "urls": [
   "https://media-ssl.musicradio.com/CapitalUK"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://media-ssl.musicradio.com/CapitalUK"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】Heart London 伦敦流行",
  "url": "http://ice-the.musicradio.com/HeartLondonMP3",
  "urls": [
   "http://ice-the.musicradio.com/HeartLondonMP3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://ice-the.musicradio.com/HeartLondonMP3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】KISS 英国流行嘻哈",
  "url": "https://live-bauerkiss.sharp-stream.com/kissnational.mp3?direct=true&aw_0_1st.skey=1602676850",
  "urls": [
   "https://live-bauerkiss.sharp-stream.com/kissnational.mp3?direct=true&aw_0_1st.skey=1602676850"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://live-bauerkiss.sharp-stream.com/kissnational.mp3?direct=true&aw_0_1st.skey=1602676850"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】Classic FM 古典",
  "url": "http://media-ice.musicradio.com/ClassicFMMP3",
  "urls": [
   "http://media-ice.musicradio.com/ClassicFMMP3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://media-ice.musicradio.com/ClassicFMMP3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】Absolute Radio 摇滚",
  "url": "https://stream-ar.hellorayo.co.uk/absoluteradio.aac?aw_0_1st.skey=1602676850&direct=true&rp_source=1",
  "urls": [
   "https://stream-ar.hellorayo.co.uk/absoluteradio.aac?aw_0_1st.skey=1602676850&direct=true&rp_source=1"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream-ar.hellorayo.co.uk/absoluteradio.aac?aw_0_1st.skey=1602676850&direct=true&rp_source=1"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【英国】Radio X 伦敦摇滚",
  "url": "http://media-the.musicradio.com/RadioXLondonMP3",
  "urls": [
   "http://media-the.musicradio.com/RadioXLondonMP3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://media-the.musicradio.com/RadioXLondonMP3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【法国】NRJ 流行",
  "url": "https://scdn.nrjaudio.fm/adwz2/fr/30001/mp3_128.mp3",
  "urls": [
   "https://scdn.nrjaudio.fm/adwz2/fr/30001/mp3_128.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://scdn.nrjaudio.fm/adwz2/fr/30001/mp3_128.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【法国】Skyrock 嘻哈",
  "url": "http://icecast.skyrock.net/s/natio_mp3_128k",
  "urls": [
   "http://icecast.skyrock.net/s/natio_mp3_128k"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://icecast.skyrock.net/s/natio_mp3_128k"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【法国】RTL2 摇滚流行",
  "url": "http://icecast.rtl2.fr/rtl2-1-44-128",
  "urls": [
   "http://icecast.rtl2.fr/rtl2-1-44-128"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://icecast.rtl2.fr/rtl2-1-44-128"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【法国】Radio Nova 另类",
  "url": "https://novazz.ice.infomaniak.ch/novazz-128.mp3",
  "urls": [
   "https://novazz.ice.infomaniak.ch/novazz-128.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://novazz.ice.infomaniak.ch/novazz-128.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】1LIVE 流行",
  "url": "https://wdr-1live-live.icecastssl.wdr.de/wdr/1live/live/mp3/128/stream.mp3",
  "urls": [
   "https://wdr-1live-live.icecastssl.wdr.de/wdr/1live/live/mp3/128/stream.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://wdr-1live-live.icecastssl.wdr.de/wdr/1live/live/mp3/128/stream.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】SWR3 流行",
  "url": "https://liveradio.swr.de/sw282p3/swr3/play.mp3",
  "urls": [
   "https://liveradio.swr.de/sw282p3/swr3/play.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://liveradio.swr.de/sw282p3/swr3/play.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】Bayern 3 流行",
  "url": "https://dispatcher.rndfnk.com/br/br3/live/mp3/mid",
  "urls": [
   "https://dispatcher.rndfnk.com/br/br3/live/mp3/mid"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://dispatcher.rndfnk.com/br/br3/live/mp3/mid"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】N-JOY 流行",
  "url": "https://icecast.ndr.de/ndr/njoy/live/mp3/128/stream.mp3",
  "urls": [
   "https://icecast.ndr.de/ndr/njoy/live/mp3/128/stream.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://icecast.ndr.de/ndr/njoy/live/mp3/128/stream.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】Fritz 另类摇滚",
  "url": "https://dispatcher.rndfnk.com/rbb/fritz/live/mp3/mid",
  "urls": [
   "https://dispatcher.rndfnk.com/rbb/fritz/live/mp3/mid"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://dispatcher.rndfnk.com/rbb/fritz/live/mp3/mid"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】radioeins 柏林另类",
  "url": "https://dispatcher.rndfnk.com/rbb/radioeins/live/mp3/mid",
  "urls": [
   "https://dispatcher.rndfnk.com/rbb/radioeins/live/mp3/mid"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://dispatcher.rndfnk.com/rbb/radioeins/live/mp3/mid"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【德国】Antenne Bayern 流行",
  "url": "https://stream.antenne.de/antenne/stream/mp3",
  "urls": [
   "https://stream.antenne.de/antenne/stream/mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.antenne.de/antenne/stream/mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【荷兰】Radio 538 流行",
  "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/RADIO538.mp3",
  "urls": [
   "http://playerservices.streamtheworld.com/api/livestream-redirect/RADIO538.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/RADIO538.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【荷兰】Qmusic 荷兰流行",
  "url": "https://stream.qmusic.nl/qmusic/mp3",
  "urls": [
   "https://stream.qmusic.nl/qmusic/mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.qmusic.nl/qmusic/mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【荷兰】NPO Radio 2 流行经典",
  "url": "http://icecast.omroep.nl/radio2-bb-mp3",
  "urls": [
   "http://icecast.omroep.nl/radio2-bb-mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://icecast.omroep.nl/radio2-bb-mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【荷兰】NPO 3FM 流行摇滚",
  "url": "https://icecast.omroep.nl/3fm-bb-mp3",
  "urls": [
   "https://icecast.omroep.nl/3fm-bb-mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://icecast.omroep.nl/3fm-bb-mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【荷兰】SLAM! 舞曲",
  "url": "http://stream.slam.nl/slam",
  "urls": [
   "http://stream.slam.nl/slam"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://stream.slam.nl/slam"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【荷兰】Radio 10 经典流行",
  "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIO10.mp3",
  "urls": [
   "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIO10.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIO10.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【西班牙】LOS40 流行",
  "url": "https://20103.live.streamtheworld.com/LOS40_SC",
  "urls": [
   "https://20103.live.streamtheworld.com/LOS40_SC"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://20103.live.streamtheworld.com/LOS40_SC"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【西班牙】Cadena Dial 流行",
  "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/CADENADIAL.mp3",
  "urls": [
   "http://playerservices.streamtheworld.com/api/livestream-redirect/CADENADIAL.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://playerservices.streamtheworld.com/api/livestream-redirect/CADENADIAL.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【西班牙】Europa FM 流行",
  "url": "https://one.cloudstreaming.eu/proxy/europa/stream",
  "urls": [
   "https://one.cloudstreaming.eu/proxy/europa/stream"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://one.cloudstreaming.eu/proxy/europa/stream"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【西班牙】Kiss FM 西班牙流行",
  "url": "https://adhandler.kissfmradio.cires21.com/get_link?url=https://bbkissfm.kissfmradio.cires21.com/bbkissfm.mp3",
  "urls": [
   "https://adhandler.kissfmradio.cires21.com/get_link?url=https://bbkissfm.kissfmradio.cires21.com/bbkissfm.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://adhandler.kissfmradio.cires21.com/get_link?url=https://bbkissfm.kissfmradio.cires21.com/bbkissfm.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【西班牙】RNE Radio 3 另类",
  "url": "https://dispatcher.rndfnk.com/crtve/rner3/main/mp3/high",
  "urls": [
   "https://dispatcher.rndfnk.com/crtve/rner3/main/mp3/high"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://dispatcher.rndfnk.com/crtve/rner3/main/mp3/high"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【意大利】RTL 102.5 流行",
  "url": "https://streamingv2.shoutcast.com/rtl-1025",
  "urls": [
   "https://streamingv2.shoutcast.com/rtl-1025"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://streamingv2.shoutcast.com/rtl-1025"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【意大利】Radio Deejay 流行",
  "url": "https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiodeejay/radiodeejay/play1.m3u8",
  "urls": [
   "https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiodeejay/radiodeejay/play1.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiodeejay/radiodeejay/play1.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【意大利】Radio Italia 意大利语流行",
  "url": "https://radioitaliasmi.akamaized.net/hls/live/2093120/RISMI/master.m3u8",
  "urls": [
   "https://radioitaliasmi.akamaized.net/hls/live/2093120/RISMI/master.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://radioitaliasmi.akamaized.net/hls/live/2093120/RISMI/master.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【意大利】RDS 流行",
  "url": "https://stream.rds.radio/audio/rds.stream_aac/playlist.m3u8",
  "urls": [
   "https://stream.rds.radio/audio/rds.stream_aac/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.rds.radio/audio/rds.stream_aac/playlist.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【意大利】Virgin Radio 意大利摇滚",
  "url": "https://icy.unitedradio.it/Virgin.mp3",
  "urls": [
   "https://icy.unitedradio.it/Virgin.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://icy.unitedradio.it/Virgin.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【瑞典】Sveriges Radio P3 流行",
  "url": "https://edge1.sr.se/p3-aac-320",
  "urls": [
   "https://edge1.sr.se/p3-aac-320"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://edge1.sr.se/p3-aac-320"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【瑞典】RIX FM 流行",
  "url": "https://fm01-ice.stream.khz.se/fm01_mp3",
  "urls": [
   "https://fm01-ice.stream.khz.se/fm01_mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://fm01-ice.stream.khz.se/fm01_mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【挪威】NRK P3 流行",
  "url": "https://cdn0-47115-liveicecast0.dna.contentdelivery.net/p3_mp3_h",
  "urls": [
   "https://cdn0-47115-liveicecast0.dna.contentdelivery.net/p3_mp3_h"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://cdn0-47115-liveicecast0.dna.contentdelivery.net/p3_mp3_h"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【丹麦】DR P3 流行",
  "url": "http://live-icy.dr.dk/A/A05H.mp3",
  "urls": [
   "http://live-icy.dr.dk/A/A05H.mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://live-icy.dr.dk/A/A05H.mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【芬兰】YleX 流行",
  "url": "https://icecast.live.yle.fi/radio/YleX/icecast.audio",
  "urls": [
   "https://icecast.live.yle.fi/radio/YleX/icecast.audio"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://icecast.live.yle.fi/radio/YleX/icecast.audio"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【爱尔兰】RTÉ 2fm 流行",
  "url": "https://liveaudio.rte.ie/hls-radio/2fm/chunklist.m3u8",
  "urls": [
   "https://liveaudio.rte.ie/hls-radio/2fm/chunklist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://liveaudio.rte.ie/hls-radio/2fm/chunklist.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【爱尔兰】Today FM 流行摇滚",
  "url": "https://stream.audioxi.com/TD",
  "urls": [
   "https://stream.audioxi.com/TD"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.audioxi.com/TD"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【比利时】Studio Brussel 另类摇滚",
  "url": "https://icecast.vrtcdn.be/stubru.aac",
  "urls": [
   "https://icecast.vrtcdn.be/stubru.aac"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://icecast.vrtcdn.be/stubru.aac"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【比利时】Qmusic 比利时流行",
  "url": "https://streams.radio.dpgmedia.cloud/redirect/qmusic_be/mp3",
  "urls": [
   "https://streams.radio.dpgmedia.cloud/redirect/qmusic_be/mp3"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://streams.radio.dpgmedia.cloud/redirect/qmusic_be/mp3"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【瑞士】SRF 3 流行",
  "url": "https://stream.srg-ssr.ch/m/drs3/aacp_96",
  "urls": [
   "https://stream.srg-ssr.ch/m/drs3/aacp_96"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream.srg-ssr.ch/m/drs3/aacp_96"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【瑞士】Couleur 3 法语音乐",
  "url": "http://stream.srg-ssr.ch/m/couleur3/mp3_128",
  "urls": [
   "http://stream.srg-ssr.ch/m/couleur3/mp3_128"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "http://stream.srg-ssr.ch/m/couleur3/mp3_128"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【奥地利】Hitradio Ö3 流行",
  "url": "https://orf-live.ors-shoutcast.at/oe3-q2a",
  "urls": [
   "https://orf-live.ors-shoutcast.at/oe3-q2a"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://orf-live.ors-shoutcast.at/oe3-q2a"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【奥地利】FM4 另类",
  "url": "https://orf-live.ors-shoutcast.at/fm4-q2a",
  "urls": [
   "https://orf-live.ors-shoutcast.at/fm4-q2a"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://orf-live.ors-shoutcast.at/fm4-q2a"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【波兰】RMF FM 流行",
  "url": "https://rs101-krk-cyfronet.rmfstream.pl/RMFFM48",
  "urls": [
   "https://rs101-krk-cyfronet.rmfstream.pl/RMFFM48"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://rs101-krk-cyfronet.rmfstream.pl/RMFFM48"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【波兰】Radio ZET 流行",
  "url": "https://hub.radiostream.pl/stream.pls?radio=8400&type=none&dist=zet&app=none&coding=aac&redirect=true",
  "urls": [
   "https://hub.radiostream.pl/stream.pls?radio=8400&type=none&dist=zet&app=none&coding=aac&redirect=true"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://hub.radiostream.pl/stream.pls?radio=8400&type=none&dist=zet&app=none&coding=aac&redirect=true"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【葡萄牙】Rádio Comercial 流行",
  "url": "https://stream-hls.bauermedia.pt/comercial.aac/playlist.m3u8",
  "urls": [
   "https://stream-hls.bauermedia.pt/comercial.aac/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://stream-hls.bauermedia.pt/comercial.aac/playlist.m3u8"
   }
  ]
 },
 {
  "category": "欧洲",
  "name": "【葡萄牙】Antena 3 流行摇滚",
  "url": "https://streaming-live.rtp.pt/liveradio/antena380a/playlist.m3u8",
  "urls": [
   "https://streaming-live.rtp.pt/liveradio/antena380a/playlist.m3u8"
  ],
  "lines": [
   {
    "provider": "直播源",
    "url": "https://streaming-live.rtp.pt/liveradio/antena380a/playlist.m3u8"
   }
  ]
 }
];
function norm(s){return String(s||'').toLowerCase().replace(/[\s·・\-—_]/g,'');}
function splitProvider(key){
  var m=String(key||'').match(/^(.*?)【(喜马拉雅|官方源|蜻蜓FM|中继源|直播源)】\s*$/);
  return m?{name:m[1],provider:m[2]}:{name:String(key||''),provider:null};
}
function findStation(key){
  var sp=splitProvider(key),k=norm(sp.name); if(!k) return null;
  var i,s;
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i];
    if(norm(s.name)===k) return {station:s,provider:sp.provider};}
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i];
    if((s.aliases||[]).some(function(a){return norm(a)===k;}))
      return {station:s,provider:sp.provider};}
  if(k.length<4 || k==='音乐广播' || k==='音乐电台' || k==='广播电台') return null;
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i];
    if(norm(s.category)===k) return null;}
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i];
    if(norm(s.name).indexOf(k)>=0)
      return {station:s,provider:sp.provider};}
  return null;
}
var ROTATE_WINDOW_MS=120000;
var lastPick={};
function pickUrl(found){
  var s=found.station,lines=s.lines||[{provider:'',url:s.url}],i;
  if(found.provider){
    for(i=0;i<lines.length;i++) if(lines[i].provider===found.provider){
      lastPick[s.name]={index:i,at:Date.now()}; return lines[i].url;}
  }
  var now=Date.now(),last=lastPick[s.name],idx=0;
  if(last && lines.length>1 && now-last.at<=ROTATE_WINDOW_MS)
    idx=(last.index+1)%lines.length;
  lastPick[s.name]={index:idx,at:now};
  return lines[idx].url;
}
function toItem(s){
  return {id:s.name, title:s.name, artist:'直播电台', album:s.category,
          artwork:'', url:s.url, urls:s.urls, lines:s.lines,
          qualities:{low:{url:s.url}}};
}
function searchStations(query){
  var k=norm(splitProvider(query).name);
  if(!k || k==='电台' || k==='radio' || k==='音乐电台' || k==='全国电台' || k==='国际电台' || k==='完整电台') return STATIONS.slice();
  return STATIONS.filter(function(s){
    return norm(s.name).indexOf(k)>=0 || norm(s.category).indexOf(k)>=0 ||
      (s.aliases||[]).some(function(a){return norm(a).indexOf(k)>=0;});});
}
function categories(){
  var cats=[];
  STATIONS.forEach(function(s){if(cats.indexOf(s.category)<0)cats.push(s.category);});
  return cats;
}
if(typeof globalThis!=='undefined') globalThis.__radioStations=STATIONS;

if(typeof lx!=='undefined' && lx && lx.on){
  var EVENT_NAMES=lx.EVENT_NAMES||{request:'request',inited:'inited'};
  lx.on(EVENT_NAMES.request,function(data){
    var action=data&&data.action;
    var info=(data&&data.info&&data.info.musicInfo)||{};
    if(action==='musicUrl'){
      var f=findStation(info.name)||findStation(info.songmid)||findStation(info.singer);
      if(f) return Promise.resolve(pickUrl(f));
      return Promise.reject(new Error('电台源只接管台名（如清晨音乐台/怀集音乐/顺德音乐/云梦音乐/AsiaFM/Z100/BBC Radio 1/中广流行网），普通歌曲请用其它音源'));
    }
    return Promise.reject(new Error('电台源不支持 '+action));
  });
  var sources={dt:{name:'电台',type:'music',actions:['musicUrl'],qualitys:['128k'],
    charts:categories().map(function(c){return {name:c,id:c,
      songs:STATIONS.filter(function(s){return s.category===c;}).map(function(s){
        return {id:s.name,name:s.name,singer:'直播电台',album:s.category};})};})}};
  lx.send(EVENT_NAMES.inited,{status:true,sources:sources});
}

if(typeof module!=='undefined' && module.exports!==undefined){
  module.exports={
    platform:'万律归宗完整电台',
    version:'1.1.2',
    author:'万律归宗',
    cacheControl:'no-cache',
    supportedSearchType:['music'],
    search:function(query,page,type){
      if(page && page>1) return Promise.resolve({isEnd:true,data:[]});
      var list=searchStations(query).map(toItem);
      return Promise.resolve({isEnd:true,data:list});
    },
    getMediaSource:function(musicItem,quality){
      var f=findStation(musicItem&&(musicItem.id||musicItem.title));
      var url=f?pickUrl(f):(musicItem&&musicItem.url);
      if(!url) return Promise.reject(new Error('未找到该电台直播流'));
      return Promise.resolve({url:url});
    },
    getTopLists:function(){
      return Promise.resolve([{title:'完整电台',data:categories().map(function(c){
        return {id:c,title:c};})}]);
    },
    getTopListDetail:function(topListItem){
      var c=topListItem&&(topListItem.id||topListItem.title);
      var list=STATIONS.filter(function(s){return s.category===c;}).map(toItem);
      return Promise.resolve({id:c,title:c,musicList:list});
    }
  };
}