/*!
 * @name 万律归宗电台
 * @description 各省音乐电台 + 网络音乐电台（清晨音乐/两广之声/AsiaFM等）直播流，测试版
 * @version 2.0.0
 * @author 万律归宗
 *
 * 用法（测试）：
 * 1) MusicFree：导入本插件，搜索“电台”或台名（如 清晨音乐、两广之声、asiaFM、湖南），点开即播直播；
 *    排行榜里按 网络音乐电台 / 各省 分组显示。
 * 2) 落雪 LX / 万律归宗音源导入：歌曲名与台名匹配时返回该台直播流；普通歌曲不接管。
 * 电台是直播流：不能选歌、不能拖进度。流地址 2026-12-28 逐个探活通过（200），个别台站方可能限流/改址。
 */
'use strict';
var STATIONS = [
 {
  "category": "网络音乐电台",
  "name": "清晨音乐台",
  "url": "https://lhttp.qingting.fm/live/4915/64k.mp3"
 },
 {
  "category": "网络音乐电台",
  "name": "两广之声音乐台",
  "url": "https://ls-hw.qtfm.cn/live/20500149/64k.m3u8?format=aac"
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲音乐台",
  "url": "https://ls-hw.qtfm.cn/live/4581.m3u8"
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲经典台",
  "url": "https://ls-hw.qtfm.cn/live/5021912/64k.m3u8?format=aac"
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM HD音乐台",
  "url": "https://lhttp.qtfm.cn/live/15318341/64k.mp3"
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲粤语台",
  "url": "http://yyt.asiafm.net:8000/asiafm"
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲热歌台",
  "url": "http://hot.asiafm.net:8000/asiafm"
 },
 {
  "category": "网络音乐电台",
  "name": "AsiaFM亚洲天空台",
  "url": "http://funradio.cn:8000/funradio"
 },
 {
  "category": "网络音乐电台",
  "name": "怀旧音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/2629/64.m3u8"
 },
 {
  "category": "网络音乐电台",
  "name": "动听音乐台",
  "url": "https://lhttp-hw.qtfm.cn/live/5022107/64k.mp3"
 },
 {
  "category": "全国",
  "name": "CNR音乐之声",
  "url": "https://ngcdn001.cnr.cn/live/yyzs/index.m3u8"
 },
 {
  "category": "北京",
  "name": "北京音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/332/64k.m3u8?format=aac"
 },
 {
  "category": "上海",
  "name": "上海动感101",
  "url": "https://lhttp-hw.qtfm.cn/live/274/64k.mp3"
 },
 {
  "category": "上海",
  "name": "上海经典音乐广播",
  "url": "https://lhttp-hw.qtfm.cn/live/267/64k.mp3"
 },
 {
  "category": "广东",
  "name": "广东音乐之声",
  "url": "https://lhttp.qtfm.cn/live/1260/64k.mp3"
 },
 {
  "category": "广东",
  "name": "深圳飞扬971",
  "url": "https://ls-hw.qtfm.cn/live/1271/64k.m3u8?format=aac"
 },
 {
  "category": "湖南",
  "name": "湖南音乐之声芒果音乐台",
  "url": "https://lhttp-hw.qtfm.cn/live/4979/64k.mp3"
 },
 {
  "category": "江苏",
  "name": "江苏经典流行音乐广播",
  "url": "https://lhttp.qtfm.cn/live/4938/64k.mp3"
 },
 {
  "category": "江苏",
  "name": "南京音乐广播",
  "url": "http://live.xmcdn.com/live/71/64.m3u8"
 },
 {
  "category": "浙江",
  "name": "浙江音乐调频",
  "url": "http://ali-m-l.cztv.com/channels/lantian/fm968/128k.m3u8"
 },
 {
  "category": "山东",
  "name": "山东音乐广播",
  "url": "http://audiolive302.iqilu.com/sdradioYinyue/sdradio07/playlist.m3u8"
 },
 {
  "category": "河北",
  "name": "河北音乐广播",
  "url": "https://radio.pull.hebtv.com/live/hebyy.m3u8"
 },
 {
  "category": "辽宁",
  "name": "辽宁音乐广播",
  "url": "https://rscdn.ajmide.com/r_1637/nglive_1637.m3u8"
 },
 {
  "category": "吉林",
  "name": "吉林音乐广播",
  "url": "https://live-jlr.jlntv.cn/live/fm927.m3u8"
 },
 {
  "category": "黑龙江",
  "name": "黑龙江音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/4969/64k.m3u8?format=aac"
 },
 {
  "category": "四川",
  "name": "四川音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1110/64k.m3u8?format=aac"
 },
 {
  "category": "重庆",
  "name": "重庆音乐广播",
  "url": "http://ls.qingting.fm/live/647.m3u8"
 },
 {
  "category": "陕西",
  "name": "西安音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1612.m3u8"
 },
 {
  "category": "河南",
  "name": "河南音乐广播",
  "url": "https://stream.hndt.com/live/yinyue/playlist.m3u8"
 },
 {
  "category": "湖北",
  "name": "武汉经典音乐广播",
  "url": "http://ls.qingting.fm/live/1297.m3u8"
 },
 {
  "category": "福建",
  "name": "厦门音乐广播",
  "url": "https://rscdn.ajmide.com/r_1275/nglive_1275.m3u8"
 },
 {
  "category": "广西",
  "name": "广西音乐台",
  "url": "https://ls-hw.qtfm.cn/live/4875/64k.m3u8?format=aac"
 },
 {
  "category": "内蒙古",
  "name": "内蒙古音乐之声",
  "url": "https://ls-hw.qtfm.cn/live/1886.m3u8"
 },
 {
  "category": "新疆",
  "name": "新疆音乐广播",
  "url": "https://live.ximalaya.com/radio-first-page-app/live/1364/64.m3u8?transcode=ts"
 },
 {
  "category": "贵州",
  "name": "贵州音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/20067/64k.m3u8"
 },
 {
  "category": "安徽",
  "name": "安徽音乐广播",
  "url": "https://lhttp.qtfm.cn/live/1947/64k.mp3"
 },
 {
  "category": "山西",
  "name": "太原音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1185/64k.m3u8?format=aac"
 },
 {
  "category": "甘肃",
  "name": "兰州交通音乐广播",
  "url": "https://liveplus.lzr.com.cn/aac_jtyy/HD/live.m3u8"
 },
 {
  "category": "云南",
  "name": "云南音乐广播",
  "url": "https://ls-hw.qtfm.cn/live/1929/64k.m3u8?format=aac"
 },
 {
  "category": "海南",
  "name": "海南音乐广播",
  "url": "http://lhttp.qingting.fm/live/4878/64k.mp3"
 },
 {
  "category": "宁夏",
  "name": "宁夏音乐广播",
  "url": "https://lhttp.qtfm.cn/live/15318294/64k.mp3"
 }
];
function norm(s){return String(s||'').toLowerCase().replace(/[\s·・\-—_]/g,'');}
function findStation(key){
  var k=norm(key); if(!k) return null;
  var i,s;
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i]; if(norm(s.name)===k) return s;}
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i];
    if(norm(s.name).indexOf(k)>=0 || k.indexOf(norm(s.name))>=0) return s;}
  for(i=0;i<STATIONS.length;i++){s=STATIONS[i];
    if(norm(s.category)===k) return s;}
  return null;
}
function toItem(s){
  return {id:s.name, title:s.name, artist:'直播电台', album:s.category,
          artwork:'', url:s.url, qualities:{low:{url:s.url}}};
}
function searchStations(query){
  var k=norm(query);
  if(!k || k==='电台' || k==='radio' || k==='音乐电台') return STATIONS.slice();
  return STATIONS.filter(function(s){
    return norm(s.name).indexOf(k)>=0 || norm(s.category).indexOf(k)>=0;});
}
/* 供万律归宗排行榜后续读取：分类 -> 电台列表 */
if(typeof globalThis!=='undefined') globalThis.__radioStations=STATIONS;

/* ---------- 落雪 LX 格式 ---------- */
if(typeof lx!=='undefined' && lx && lx.on){
  var EVENT_NAMES=lx.EVENT_NAMES||{request:'request',inited:'inited'};
  lx.on(EVENT_NAMES.request,function(data){
    var action=data&&data.action;
    var info=(data&&data.info&&data.info.musicInfo)||{};
    if(action==='musicUrl'){
      var s=findStation(info.name)||findStation(info.songmid)||findStation(info.singer);
      if(s) return Promise.resolve(s.url);
      return Promise.reject(new Error('电台源只接管台名（如清晨音乐台/两广之声/AsiaFM），普通歌曲请用其它音源'));
    }
    return Promise.reject(new Error('电台源不支持 '+action));
  });
  // 音乐JS格式:声明 dt(电台)平台+排行榜子目录(按分类),App自动识别显示,
  // 子目录点开即41台按分类列出,点台走musicUrl返回直播流。不冒充其它平台,
  // 普通歌曲竞速时本源排在声明平台之后、拒绝不记失败账。
  var cats=[];
  STATIONS.forEach(function(s){if(cats.indexOf(s.category)<0)cats.push(s.category);});
  var sources={dt:{name:'电台',type:'music',actions:['musicUrl'],qualitys:['128k'],
    charts:cats.map(function(c){return {name:c,id:c};})}};
  lx.send(EVENT_NAMES.inited,{status:true,sources:sources});
}

/* ---------- MusicFree 插件格式 ---------- */
if(typeof module!=='undefined' && module.exports!==undefined){
  module.exports={
    platform:'万律归宗电台',
    version:'1.0.0',
    author:'万律归宗',
    cacheControl:'no-cache',
    supportedSearchType:['music'],
    search:function(query,page,type){
      var list=searchStations(query).map(toItem);
      return Promise.resolve({isEnd:true,data:list});
    },
    getMediaSource:function(musicItem,quality){
      var s=findStation(musicItem&&(musicItem.id||musicItem.title));
      var url=(s&&s.url)||(musicItem&&musicItem.url);
      if(!url) return Promise.reject(new Error('未找到该电台直播流'));
      return Promise.resolve({url:url});
    },
    getTopLists:function(){
      var cats=[];
      STATIONS.forEach(function(s){if(cats.indexOf(s.category)<0)cats.push(s.category);});
      return Promise.resolve([{title:'音乐电台',data:cats.map(function(c){
        return {id:c,title:c};})}]);
    },
    getTopListDetail:function(topListItem){
      var c=topListItem&&(topListItem.id||topListItem.title);
      var list=STATIONS.filter(function(s){return s.category===c;}).map(toItem);
      return Promise.resolve({id:c,title:c,musicList:list});
    }
  };
}
