package com.wmusic.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 5金词歌池+首条索引(0.3.295,用户3文件定版):
 * 旧二级分类关键词已删,召回只用每二级固定5个金词(source_layer=gold,准金/补量/动态词冻结不建)。
 * 点击只读本地first_track_index/金池,不实时搜平台;平台搜索只在后台造池(独立线程,单飞,限流)。
 * 首条索引单独轻量文件,冷启动不解析全量池;池文件pool_tracks与索引分离,URL走UrlCache(url_ttl独立)。
 * 形态类(音乐视频/播客/ASMR/短视频二创/纯人声/乐器翻奏)走同一金池但不混入其它分类首条(按分类隔离)。 */
object GoldPool{
 // gold_keywords: level1|level2 -> 5金词(槽1锚点/2风格/3场景情绪/4声学/5语种年代桶,权重1.0/0.9/0.8/0.8/0.7)
 // 0.3.307重做:由用户更新版金词文件(5金词池目录)脚本整表生成,279二级×5=1395词逐字核对;
 // 一级名用App分类名(复古风/ASMR两处长名映射),旧词不保留。
 val goldKeywords:Map<String,List<String>> by lazy{mapOf(
"甜美女声|甜歌女声" to listOf("甜歌女声","女声甜歌","治愈女声","清甜女声","轻柔女声"),
"甜美女声|气声治愈女声" to listOf("气声治愈","治愈女声","气声女声","温柔女声","舒缓女声"),
"甜美女声|甜美翻唱" to listOf("甜美翻唱","女声翻唱","甜歌翻唱","轻柔翻唱","治愈翻唱"),
"甜美女声|少女感甜歌" to listOf("少女甜歌","甜妹女声","青春甜歌","轻甜女声","元气甜歌"),
"甜美女声|清甜民谣女声" to listOf("清甜民谣","民谣女声","清新民谣","治愈民谣","吉他女声"),
"DJ/电音|车载DJ" to listOf("车载DJ","车载舞曲","车载电音","车载串烧","车载节奏"),
"DJ/电音|夜店DJ" to listOf("夜店DJ","酒吧舞曲","夜店电音","派对DJ","俱乐部舞曲"),
"DJ/电音|EDM舞曲" to listOf("EDM舞曲","电子舞曲","电音舞曲","俱乐部电音","派对电音"),
"DJ/电音|Remix串烧" to listOf("Remix串烧","混音串烧","舞曲串烧","电音串烧","DJ串烧"),
"DJ/电音|抖音DJ热歌" to listOf("短视频DJ","DJ热歌","网络DJ","热门DJ","DJ舞曲"),
"DJ/电音|电音派对" to listOf("电音派对","派对电音","派对舞曲","狂欢电音","电音现场"),
"浪漫情歌|告白情歌" to listOf("告白情歌","表白情歌","浪漫情歌","甜蜜情歌","心动情歌"),
"浪漫情歌|对唱情歌" to listOf("对唱情歌","男女对唱","情歌对唱","合唱情歌","双人情歌"),
"浪漫情歌|热恋情歌" to listOf("热恋情歌","甜蜜情歌","恋爱情歌","情侣情歌","浪漫对唱"),
"浪漫情歌|婚礼情歌" to listOf("婚礼情歌","婚礼音乐","婚礼背景","浪漫婚礼","婚礼对唱"),
"浪漫情歌|暗恋情歌" to listOf("暗恋情歌","暗恋歌单","青涩情歌","心事情歌","温柔暗恋"),
"深夜电台|情感电台" to listOf("情感电台","深夜电台","情感节目","夜话电台","陪伴电台"),
"深夜电台|点歌电台" to listOf("点歌电台","深夜点歌","点歌节目","电台点歌","音乐电台"),
"深夜电台|夜话陪伴" to listOf("夜话陪伴","夜晚陪伴","深夜陪伴","陪伴音频","夜间电台"),
"深夜电台|深夜故事" to listOf("深夜故事","睡前故事","夜晚故事","故事电台","睡前音频"),
"KTV必点|经典合唱" to listOf("经典合唱","合唱金曲","KTV合唱","合唱必点","怀旧合唱"),
"KTV必点|新歌热唱" to listOf("新歌热唱","KTV新歌","流行新歌","热唱新歌","新歌必点"),
"KTV必点|高音挑战" to listOf("高音挑战","高音歌曲","KTV高音","飙高音","高音必点"),
"KTV必点|情歌对唱KTV" to listOf("情歌对唱","KTV对唱","对唱金曲","合唱情歌","对唱必点"),
"KTV必点|粤语KTV" to listOf("粤语KTV","粤语合唱","粤语金曲","粤语必点","粤语对唱"),
"粤语|经典粤语" to listOf("经典粤语","粤语经典","粤语金曲","怀旧粤语","粤语老歌"),
"粤语|粤语新歌" to listOf("粤语新歌","粤语新单","粤语新曲","粤语流行","粤语热歌"),
"粤语|粤语情歌" to listOf("粤语情歌","粤语浪漫","粤语对唱","粤语慢歌","粤语甜歌"),
"粤语|粤语男声" to listOf("粤语男声","粤语男歌手","粤语男唱","粤语男声情歌","粤语男声流行"),
"粤语|粤语女声" to listOf("粤语女声","粤语女歌手","粤语女唱","粤语女声情歌","粤语女声流行"),
"快乐时光|聚会暖场" to listOf("聚会暖场","聚会音乐","暖场音乐","派对暖场","聚会BGM"),
"快乐时光|轻快甜歌" to listOf("轻快甜歌","快乐甜歌","轻快女声","甜歌音乐","元气甜歌"),
"快乐时光|旅行路上" to listOf("旅行音乐","旅行BGM","路上音乐","自驾音乐","旅行歌单"),
"快乐时光|做家务BGM" to listOf("家务音乐","做家务BGM","轻快家务","居家音乐","轻松BGM"),
"抖音|短视频热歌" to listOf("短视频热歌","网络热歌","流行热歌","热门BGM","短视频音乐"),
"抖音|翻唱弹唱" to listOf("翻唱弹唱","女声翻唱","男声翻唱","吉他弹唱","翻唱音乐"),
"抖音|DJ热歌" to listOf("DJ热歌","网络DJ","DJ舞曲","混音热歌","DJ串烧"),
"抖音|抖音神曲" to listOf("网络神曲","流行神曲","洗脑神曲","爆款音乐","热门神曲"),
"抖音|短视频BGM" to listOf("短视频BGM","视频配乐","卡点BGM","短视频音乐","热门BGM"),
"Chill放松|慵懒R&B" to listOf("慵懒R&B","Chill R&B","慢拍R&B","放松R&B","柔滑R&B"),
"Chill放松|Lo-fi" to listOf("Lo-fi","Lo-fi音乐","学习Lo-fi","放松Lo-fi","氛围Lo-fi"),
"Chill放松|咖啡厅" to listOf("咖啡厅音乐","咖啡厅BGM","咖啡馆音乐","休闲音乐","轻爵士"),
"Chill放松|午后放松" to listOf("午后音乐","午后放松","慵懒音乐","休闲BGM","慢节奏"),
"Chill放松|无歌词Chill" to listOf("无歌词Chill","纯音乐Chill","氛围Chill","放松纯音","轻音乐"),
"图书馆|学习专注" to listOf("学习专注","学习BGM","专注音乐","学习纯音乐","安静学习"),
"图书馆|安静纯音乐" to listOf("安静纯音乐","图书馆纯音乐","安静音乐","轻音乐","纯音乐"),
"图书馆|阅读背景" to listOf("阅读音乐","阅读BGM","读书音乐","安静阅读","背景音乐"),
"图书馆|自习室BGM" to listOf("自习室BGM","自习音乐","轻音乐","安静BGM","学习背景"),
"深夜EMO|失恋情歌" to listOf("失恋情歌","伤感情歌","失恋音乐","分手情歌","失恋歌单"),
"深夜EMO|孤独氛围" to listOf("孤独氛围","孤独音乐","夜晚孤独","孤独歌单","安静孤独"),
"深夜EMO|伤感R&B" to listOf("伤感R&B","深夜R&B","慢拍R&B","抒情R&B","伤感节奏"),
"深夜EMO|熬夜歌单" to listOf("熬夜音乐","深夜音乐","熬夜歌单","夜间音乐","深夜伤感"),
"深夜EMO|emo说唱" to listOf("emo说唱","伤感说唱","情绪说唱","深夜说唱","旋律说唱"),
"助眠|白噪音" to listOf("白噪音","助眠白噪音","睡眠白噪音","白噪音音乐","安睡白噪音"),
"助眠|雨声自然" to listOf("雨声助眠","自然助眠","雨声音乐","自然声","睡眠雨声"),
"助眠|催眠钢琴" to listOf("催眠钢琴","助眠钢琴","钢琴助眠","慢钢琴","睡眠钢琴"),
"助眠|睡眠轻音乐" to listOf("睡眠轻音乐","助眠轻音乐","睡眠音乐","安静音乐","轻音乐"),
"助眠|冥想放松" to listOf("冥想音乐","放松音乐","冥想BGM","正念音乐","舒缓音乐"),
"动感健身|有氧燃脂" to listOf("有氧燃脂","燃脂BGM","有氧音乐","燃脂音乐","运动节奏"),
"动感健身|跑步节拍" to listOf("跑步节拍","跑步BGM","跑步音乐","节奏跑步","运动节拍"),
"动感健身|力量训练" to listOf("力量训练","健身房音乐","训练BGM","力量音乐","健身节奏"),
"动感健身|健身操" to listOf("健身操音乐","健身操BGM","操课音乐","有氧操","健身舞曲"),
"动感健身|运动热身" to listOf("运动热身","热身音乐","热身BGM","动感热身","运动音乐"),
"洗澡|浴室K歌" to listOf("浴室K歌","洗澡K歌","浴室音乐","K歌音乐","轻松K歌"),
"洗澡|轻快嗨歌" to listOf("轻快嗨歌","洗澡嗨歌","轻快音乐","嗨歌","快乐音乐"),
"洗澡|洗澡BGM" to listOf("洗澡BGM","洗澡音乐","浴室BGM","轻快BGM","沐浴音乐"),
"洗澡|浴室放松" to listOf("浴室放松","浴室音乐","放松BGM","洗澡放松","舒缓音乐"),
"音乐视频|官方MV" to listOf("官方MV","MV精选","音乐MV","官方音乐视频","MV合集"),
"音乐视频|现场Live" to listOf("现场Live","Live现场","现场音乐","演唱会现场","音乐现场"),
"音乐视频|翻唱视频" to listOf("翻唱视频","翻唱MV","翻唱现场","视频翻唱","音乐翻唱"),
"音乐视频|演唱会片段" to listOf("演唱会片段","演唱会Live","现场片段","演唱会视频","Live片段"),
"好运|开运喜庆" to listOf("开运喜庆","好运音乐","喜庆音乐","开运音乐","吉祥音乐"),
"好运|节日贺岁" to listOf("节日贺岁","贺岁音乐","喜庆贺岁","新年音乐","贺岁金曲"),
"好运|接财运" to listOf("接财运","接财神","财运音乐","招财音乐","吉祥财运"),
"好运|婚礼喜庆" to listOf("婚礼喜庆","婚礼音乐","喜庆婚礼","婚礼背景","婚礼金曲"),
"通勤必听|车载流行" to listOf("车载流行","车载音乐","车载BGM","车载歌单","流行车载"),
"通勤必听|地铁通勤" to listOf("地铁通勤","通勤BGM","通勤音乐","地铁音乐","上班通勤"),
"通勤必听|提神节奏" to listOf("提神节奏","提神音乐","节奏音乐","清醒BGM","动感通勤"),
"通勤必听|堵车不烦躁" to listOf("堵车音乐","轻松通勤","堵车BGM","舒缓通勤","车内放松"),
"通勤必听|上班路上" to listOf("上班路上","上班BGM","通勤音乐","路上音乐","上班音乐"),
"怀旧老歌|华语经典" to listOf("华语经典","华语老歌","华语怀旧","经典老歌","怀旧金曲"),
"怀旧老歌|粤语经典" to listOf("粤语经典","粤语老歌","粤语怀旧","粤语金曲","怀旧粤语"),
"怀旧老歌|90年代" to listOf("90年代","九十年代","年代金曲","怀旧流行","经典年代"),
"怀旧老歌|80年代" to listOf("80年代","八十年代","年代经典","怀旧金曲","经典老歌"),
"怀旧老歌|千禧金曲" to listOf("千禧金曲","千禧音乐","年代金曲","怀旧流行","经典千禧"),
"国风|古风流行" to listOf("古风流行","古风音乐","古风歌曲","国风流行","古风旋律"),
"国风|戏腔国风" to listOf("戏腔国风","戏腔音乐","国风戏腔","戏曲流行","戏腔古风"),
"国风|江湖国风" to listOf("江湖国风","江湖音乐","武侠国风","国风江湖","侠气国风"),
"国风|国风民乐" to listOf("国风民乐","民乐国风","民族器乐","国风器乐","民乐演奏"),
"国风|新中式" to listOf("新中式","新中式音乐","国风背景","中式氛围","东方音乐"),
"欧美|欧美流行" to listOf("欧美流行","英文流行","欧美热歌","欧美音乐","流行英文"),
"欧美|欧美经典" to listOf("欧美经典","英文老歌","欧美怀旧","经典英文","欧美金曲"),
"欧美|Billboard热歌" to listOf("欧美热歌","欧美热单","欧美流行","欧美榜单热歌","英文热歌"),
"欧美|欧美说唱/Hip-Hop" to listOf("欧美说唱","英文说唱","Hip-Hop","欧美嘻哈","英文嘻哈"),
"欧美|欧美乡村/Country" to listOf("欧美乡村","Country","乡村音乐","英文乡村","欧美民谣"),
"欧美|欧美独立/另类" to listOf("欧美独立","Indie","另类音乐","独立流行","独立摇滚"),
"欧美|英伦摇滚/Britpop" to listOf("英伦摇滚","Britpop","英伦乐队","英伦流行","英伦独立"),
"欧美|欧美电子舞曲" to listOf("欧美电音","欧美舞曲","英文舞曲","电子舞曲","欧美电子"),
"欧美|欧美摇滚" to listOf("欧美摇滚","英文摇滚","欧美乐队","经典摇滚","欧美摇滚乐"),
"欧美|欧美金属/朋克" to listOf("欧美金属","欧美朋克","金属音乐","朋克摇滚","欧美硬核"),
"欧美|欧美R&B" to listOf("欧美R&B","英文R&B","R&B","灵魂R&B","欧美节奏布鲁斯"),
"欧美|英文情歌" to listOf("英文情歌","欧美情歌","浪漫英文","英文慢歌","欧美抒情"),
"欧美|欧美放克/Disco" to listOf("欧美放克","Disco","放克音乐","迪斯科","欧美舞曲"),
"欧美|雷鬼/Reggae" to listOf("雷鬼","Reggae","雷鬼音乐","加勒比音乐","雷鬼节奏"),
"欧美|欧美音乐剧/百老汇" to listOf("音乐剧","百老汇","音乐剧音乐","音乐剧原声","音乐剧选段"),
"欧美|欧美短视频热歌" to listOf("欧美短视频热歌","欧美热歌","欧美流行热歌","欧美翻唱热歌","欧美BGM热歌"),
"欧美|欧美新歌速递" to listOf("欧美新歌","欧美新单","欧美新曲","欧美新作","欧美新声"),
"欧美|欧美怀旧金曲" to listOf("欧美怀旧","英文老歌","欧美经典","怀旧金曲","欧美老歌"),
"欧美|欧美民谣弹唱" to listOf("欧美民谣","英文民谣","欧美弹唱","民谣弹唱","英文弹唱"),
"欧美|欧美电音细分" to listOf("Phonk","House","Techno","Dubstep","Synthwave"),
"说唱|中文说唱" to listOf("中文说唱","华语说唱","中文嘻哈","华语嘻哈","中文Rap"),
"说唱|旋律说唱" to listOf("旋律说唱","Melodic Rap","说唱旋律","情绪说唱","中文旋律说唱"),
"说唱|Trap" to listOf("Trap","Trap说唱","中文Trap","陷阱说唱","Trap音乐"),
"说唱|老派说唱" to listOf("老派说唱","Old School","经典说唱","老派嘻哈","复古说唱"),
"说唱|女声说唱" to listOf("女声说唱","女Rapper","女声嘻哈","女性说唱","女声Rap"),
"轻音乐|钢琴纯音" to listOf("钢琴纯音","钢琴轻音乐","钢琴音乐","纯钢琴","钢琴曲"),
"轻音乐|自然氛围" to listOf("自然氛围","自然音乐","自然声","氛围音乐","自然轻音乐"),
"轻音乐|工作背景" to listOf("工作背景","工作BGM","工作音乐","办公音乐","背景轻音乐"),
"轻音乐|吉他轻音乐" to listOf("吉他轻音乐","吉他纯音乐","吉他音乐","木吉他","轻吉他"),
"轻音乐|治愈纯音乐" to listOf("治愈纯音乐","治愈轻音乐","治愈音乐","舒缓纯音","放松纯音"),
"华语流行|华语热歌榜" to listOf("华语热歌","华语流行","流行热歌","华语新歌","网络热歌"),
"华语流行|新歌速递" to listOf("华语新歌","流行新歌","新歌速递","新歌热播","新歌精选"),
"华语流行|华语男声流行" to listOf("华语男声","男声流行","华语男歌手","男声热歌","男声情歌"),
"华语流行|华语女声流行" to listOf("华语女声","女声流行","华语女歌手","女声热歌","女声情歌"),
"华语流行|网络热门歌曲" to listOf("网络热歌","网络流行","网络音乐","网络新歌","网络热播"),
"民谣|华语民谣" to listOf("华语民谣","民谣音乐","民谣歌曲","中文民谣","民谣歌单"),
"民谣|城市民谣" to listOf("城市民谣","都市民谣","城市音乐","民谣城市","城市弹唱"),
"民谣|校园民谣" to listOf("校园民谣","青春民谣","校园音乐","学生民谣","校园歌曲"),
"民谣|吉他弹唱" to listOf("吉他弹唱","民谣弹唱","木吉他弹唱","弹唱音乐","吉他民谣"),
"民谣|方言民谣" to listOf("方言民谣","地方民谣","方言音乐","民谣方言","地方音乐"),
"ACG/二次元|动漫歌曲" to listOf("动漫音乐","二次元音乐","动漫主题曲","动画音乐","二次元歌曲"),
"ACG/二次元|游戏原声" to listOf("游戏原声","游戏BGM","游戏音乐","游戏配乐","原声音乐"),
"ACG/二次元|虚拟歌手" to listOf("虚拟歌手","Vocaloid","虚拟音乐","虚拟人声","虚拟歌姬"),
"ACG/二次元|国创动漫音乐" to listOf("国创动漫","国漫音乐","国创音乐","动漫原声","国漫原声"),
"ACG/二次元|二次元翻唱" to listOf("二次元翻唱","动漫翻唱","虚拟翻唱","二次元音乐","动漫音乐"),
"影视OST/原声|电视剧OST" to listOf("电视剧OST","影视原声","电视剧音乐","影视音乐","原声音乐"),
"影视OST/原声|电影原声" to listOf("电影原声","电影音乐","电影主题曲","影视配乐","原声带"),
"影视OST/原声|古装剧OST" to listOf("古装剧OST","古风影视","古装音乐","影视古风","古装原声"),
"影视OST/原声|爆款影视金曲" to listOf("影视金曲","热门影视音乐","影视热歌","影视主题曲","影视音乐"),
"影视OST/原声|综艺舞台原声" to listOf("综艺舞台","综艺音乐","舞台原声","综艺Live","舞台音乐"),
"儿歌亲子|经典儿歌" to listOf("经典儿歌","儿童音乐","儿歌大全","儿童歌曲","童年儿歌"),
"儿歌亲子|哄睡儿歌" to listOf("哄睡儿歌","宝宝睡前","睡前儿歌","安抚音乐","婴儿音乐"),
"儿歌亲子|英文儿歌" to listOf("英文儿歌","英语启蒙","儿童英文","英文童谣","英语儿歌"),
"儿歌亲子|早教律动" to listOf("早教音乐","亲子律动","早教律动","儿童律动","亲子音乐"),
"儿歌亲子|动画主题曲" to listOf("动画主题曲","卡通音乐","动画儿歌","卡通歌曲","儿童动画"),
"摇滚/乐队|华语摇滚" to listOf("华语摇滚","中文摇滚","华语乐队","摇滚音乐","中文摇滚乐"),
"摇滚/乐队|独立乐队" to listOf("独立乐队","乐队现场","独立音乐","乐队音乐","独立摇滚"),
"摇滚/乐队|硬摇滚/金属" to listOf("硬摇滚","金属音乐","重金属","硬核摇滚","摇滚金属"),
"摇滚/乐队|朋克/车库" to listOf("朋克摇滚","车库摇滚","朋克音乐","车库音乐","朋克"),
"摇滚/乐队|校园乐队" to listOf("校园乐队","大学生乐队","校园摇滚","学生乐队","青春乐队"),
"R&B/灵魂乐|华语R&B" to listOf("华语R&B","中文R&B","华语节奏布鲁斯","华语慢摇","R&B华语"),
"R&B/灵魂乐|欧美R&B" to listOf("欧美R&B","英文R&B","R&B英文","欧美节奏布鲁斯","欧美慢摇"),
"R&B/灵魂乐|灵魂乐Soul" to listOf("灵魂乐","Soul","灵魂音乐","Soul音乐","灵魂R&B"),
"R&B/灵魂乐|Neo-Soul" to listOf("Neo-Soul","新灵魂乐","新灵魂","Neo Soul","现代灵魂"),
"R&B/灵魂乐|90年代R&B" to listOf("90年代R&B","复古R&B","年代R&B","经典R&B","怀旧R&B"),
"K-Pop/韩流|韩团热歌" to listOf("韩团热歌","Kpop","韩流热歌","韩团音乐","Kpop热歌"),
"K-Pop/韩流|韩剧OST" to listOf("韩剧OST","韩剧原声","韩剧音乐","韩剧主题曲","韩剧配乐"),
"K-Pop/韩流|韩国Solo" to listOf("韩国Solo","韩流Solo","韩国歌手","韩流个人","Solo韩流"),
"K-Pop/韩流|女团舞曲" to listOf("女团舞曲","Kpop女团","韩流女团","女团热歌","韩团舞曲"),
"K-Pop/韩流|韩流经典" to listOf("韩流经典","二代团","韩流怀旧","经典韩流","韩流金曲"),
"日系/日语|J-Pop热歌" to listOf("J-Pop","日语流行","日系流行","日语热歌","JPop"),
"日系/日语|日剧OST" to listOf("日剧OST","日剧原声","日剧主题曲","日剧音乐","日剧配乐"),
"日系/日语|日语摇滚" to listOf("日语摇滚","日系摇滚","日本摇滚","日语乐队","日系乐队"),
"日系/日语|City Pop" to listOf("City Pop","城市流行","日系复古","日本城市流行","CityPop"),
"日系/日语|日系治愈" to listOf("日系治愈","日语温柔","治愈日语","日系温柔","日语治愈"),
"爵士/蓝调|爵士人声" to listOf("爵士人声","Jazz女声","爵士演唱","人声爵士","爵士歌手"),
"爵士/蓝调|咖啡厅爵士" to listOf("咖啡厅爵士","爵士BGM","咖啡馆爵士","休闲爵士","轻爵士"),
"爵士/蓝调|蓝调Blues" to listOf("蓝调","Blues","蓝调音乐","布鲁斯","蓝调歌曲"),
"爵士/蓝调|器乐爵士" to listOf("器乐爵士","爵士钢琴","爵士萨克斯","爵士器乐","爵士演奏"),
"爵士/蓝调|摇摆复古" to listOf("摇摆爵士","Swing","复古爵士","摇摆音乐","复古摇摆"),
"古典音乐|古典名曲" to listOf("古典音乐","古典名曲","古典乐","古典入门","古典精选"),
"古典音乐|钢琴古典" to listOf("古典钢琴","钢琴名曲","钢琴古典乐","古典钢琴曲","钢琴演奏"),
"古典音乐|交响乐" to listOf("交响乐","交响名曲","管弦乐","交响音乐","交响经典"),
"古典音乐|小提琴/大提琴" to listOf("小提琴名曲","大提琴","弦乐","小提琴","大提琴古典"),
"古典音乐|室内乐/巴洛克" to listOf("巴洛克","室内乐","巴洛克音乐","室内乐名曲","古典室内乐"),
"游戏BGM/电竞|热门游戏原声" to listOf("游戏原声","游戏BGM","游戏音乐","热门游戏音乐","游戏配乐"),
"游戏BGM/电竞|电竞燃曲" to listOf("电竞BGM","电竞音乐","游戏燃曲","开黑音乐","电竞节奏"),
"游戏BGM/电竞|MOBA/FPS高燃" to listOf("MOBA音乐","FPS音乐","高燃电竞","竞技BGM","对战音乐"),
"游戏BGM/电竞|主机游戏配乐" to listOf("主机游戏原声","单机游戏BGM","主机配乐","游戏原声","主机音乐"),
"游戏BGM/电竞|像素/8bit" to listOf("8bit","像素音乐","像素BGM","芯片音乐","复古游戏音乐"),
"戏曲/传统曲艺|京剧/昆曲" to listOf("京剧","昆曲","京剧名段","昆曲经典","戏曲名段"),
"戏曲/传统曲艺|越剧/黄梅戏" to listOf("越剧","黄梅戏","越剧经典","黄梅戏名段","地方戏曲"),
"戏曲/传统曲艺|相声/评书" to listOf("相声","评书","经典相声","评书合集","曲艺"),
"戏曲/传统曲艺|民乐演奏" to listOf("民乐","民乐合奏","民族器乐","民乐名曲","民族音乐"),
"戏曲/传统曲艺|地方戏曲" to listOf("地方戏曲","豫剧","秦腔","粤剧","地方戏"),
"广场舞/中老年|广场舞热门" to listOf("广场舞","广场舞舞曲","广场舞金曲","广场舞音乐","广场舞热曲"),
"广场舞/中老年|交谊舞/慢三" to listOf("交谊舞","慢三","慢四","交谊舞曲","舞厅音乐"),
"广场舞/中老年|怀旧广场舞" to listOf("怀旧广场舞","经典广场舞","广场舞怀旧","老歌广场舞","经典舞曲"),
"广场舞/中老年|民族舞曲" to listOf("民族舞曲","广场舞民族","藏族舞曲","蒙古舞曲","民族广场舞"),
"广场舞/中老年|健身操舞曲" to listOf("健身操音乐","中老年健身操","健身操舞曲","广场健身操","操舞音乐"),
"校园/青春毕业|校园青春" to listOf("校园青春","青春音乐","校园音乐","青春歌曲","学生时代"),
"校园/青春毕业|毕业季" to listOf("毕业季","毕业音乐","毕业歌","毕业季音乐","校园毕业"),
"校园/青春毕业|同桌/暗恋" to listOf("校园暗恋","同桌音乐","青春暗恋","校园心事","暗恋音乐"),
"校园/青春毕业|热血校园" to listOf("热血校园","校园热血","运动会BGM","校园运动","青春热血"),
"校园/青春毕业|怀旧校园广播" to listOf("校园广播","学生时代","校园怀旧","广播音乐","青春回忆"),
"喜庆婚礼/庆典|婚礼背景" to listOf("婚礼音乐","婚礼背景","婚礼BGM","浪漫婚礼","婚礼配乐"),
"喜庆婚礼/庆典|接亲堵门" to listOf("接亲音乐","接亲BGM","堵门音乐","婚礼游戏","接亲游戏"),
"喜庆婚礼/庆典|年会/庆典" to listOf("年会音乐","庆典BGM","年会开场","庆典音乐","活动音乐"),
"喜庆婚礼/庆典|生日派对" to listOf("生日音乐","生日派对","生日BGM","派对音乐","生日歌"),
"喜庆婚礼/庆典|开业乔迁" to listOf("开业庆典","乔迁音乐","开业音乐","庆典音乐","喜庆音乐"),
"红歌/合唱/主旋律|经典红歌" to listOf("经典红歌","红歌","红歌音乐","红色经典","红歌精选"),
"红歌/合唱/主旋律|合唱团" to listOf("合唱","合唱团","经典合唱","合唱音乐","合唱金曲"),
"红歌/合唱/主旋律|军歌/进行曲" to listOf("军歌","进行曲","军旅音乐","军歌音乐","进行曲音乐"),
"红歌/合唱/主旋律|国庆/主旋律" to listOf("主旋律","国庆音乐","主旋律音乐","爱国音乐","庆典音乐"),
"红歌/合唱/主旋律|校园合唱" to listOf("校园合唱","合唱比赛","学生合唱","校园音乐","合唱曲"),
"独立音乐/小众|独立流行" to listOf("独立流行","Indie Pop","独立音乐","独立流行乐","小众流行"),
"独立音乐/小众|独立摇滚" to listOf("独立摇滚","Indie Rock","独立乐队","独立摇滚乐","独立音乐"),
"独立音乐/小众|卧室音乐" to listOf("卧室音乐","Bedroom Pop","卧室流行","独立卧室","居家音乐"),
"独立音乐/小众|后摇/氛围" to listOf("后摇","氛围音乐","后摇音乐","氛围后摇","器乐氛围"),
"独立音乐/小众|冷门宝藏" to listOf("冷门音乐","小众音乐","宝藏音乐","小众好听","独立宝藏"),
"复古风（City Pop/蒸汽波/Y2K）|City Pop" to listOf("City Pop","城市流行","日系复古","日本城市流行","CityPop"),
"复古风（City Pop/蒸汽波/Y2K）|蒸汽波" to listOf("蒸汽波","Vaporwave","蒸汽波音乐","复古蒸汽","氛围蒸汽"),
"复古风（City Pop/蒸汽波/Y2K）|复古迪斯科" to listOf("复古迪斯科","Disco","迪斯科","复古舞曲","迪斯科经典"),
"复古风（City Pop/蒸汽波/Y2K）|Y2K千禧风" to listOf("Y2K","千禧风","千禧音乐","复古千禧","Y2K音乐"),
"复古风（City Pop/蒸汽波/Y2K）|80/90复古电子" to listOf("复古电子","80年代电子","90年代电子","合成器","复古合成器"),
"小语种/拉美|西语/拉美" to listOf("西语音乐","拉美音乐","Reggaeton","西语流行","拉美流行"),
"小语种/拉美|法语香颂" to listOf("法语香颂","法语音乐","法语流行","香颂","法语歌"),
"小语种/拉美|泰语/越南语" to listOf("泰语音乐","越南语音乐","东南亚音乐","泰语流行","越南流行"),
"小语种/拉美|俄语/德语" to listOf("俄语音乐","德语音乐","俄语流行","德语流行","俄语歌"),
"小语种/拉美|小语种BGM" to listOf("小语种音乐","小语种BGM","小众语种","世界音乐","异域音乐"),
"播客/有声内容|情感播客" to listOf("情感播客","深夜播客","情感节目","陪伴播客","夜话播客"),
"播客/有声内容|有声书" to listOf("有声书","有声小说","有声读物","热门有声","免费有声"),
"播客/有声内容|相声评书" to listOf("相声","评书","相声评书","评书合集","曲艺音频"),
"播客/有声内容|广播剧" to listOf("广播剧","热门广播剧","广播剧推荐","声音剧","剧集音频"),
"播客/有声内容|知识谈话" to listOf("知识播客","谈话播客","知识音频","谈话节目","人文播客"),
"白噪音/环境音|雨声" to listOf("雨声","雨声白噪音","下雨声","雨声助眠","雨声音乐"),
"白噪音/环境音|海浪/溪流" to listOf("海浪声","溪流声","海浪白噪音","溪流白噪音","水声助眠"),
"白噪音/环境音|森林/篝火" to listOf("森林白噪音","篝火声","森林声","篝火白噪音","自然声"),
"白噪音/环境音|城市环境音" to listOf("城市白噪音","城市环境音","咖啡馆环境音","街道声","环境音"),
"白噪音/环境音|风扇/空调声" to listOf("风扇声","空调声","风扇白噪音","空调白噪音","机器白噪音"),
"冥想/瑜伽/正念|冥想引导" to listOf("冥想引导","正念冥想","冥想音频","引导冥想","冥想音乐"),
"冥想/瑜伽/正念|瑜伽音乐" to listOf("瑜伽音乐","瑜伽BGM","瑜伽轻音乐","瑜伽配乐","瑜伽氛围"),
"冥想/瑜伽/正念|颂钵疗愈" to listOf("颂钵","颂钵疗愈","声音疗愈","疗愈音乐","颂钵音乐"),
"冥想/瑜伽/正念|呼吸放松" to listOf("呼吸放松","正念呼吸","呼吸音乐","放松呼吸","呼吸BGM"),
"冥想/瑜伽/正念|睡前冥想" to listOf("睡前冥想","睡眠冥想","冥想引导","睡前放松","冥想音乐"),
"旅行/户外/露营|公路旅行" to listOf("公路旅行","自驾音乐","旅行音乐","公路音乐","自驾BGM"),
"旅行/户外/露营|露营篝火" to listOf("露营音乐","露营BGM","篝火音乐","户外露营","露营篝火"),
"旅行/户外/露营|海边度假" to listOf("海边音乐","度假音乐","海滩BGM","海边度假","海滩音乐"),
"旅行/户外/露营|骑行/徒步" to listOf("骑行音乐","徒步音乐","骑行BGM","徒步BGM","户外音乐"),
"旅行/户外/露营|城市漫游" to listOf("城市漫游","Citywalk","城市音乐","漫游BGM","城市BGM"),
"小酒馆/微醺/清吧|微醺R&B" to listOf("微醺R&B","小酒馆R&B","微醺音乐","酒馆R&B","慢拍R&B"),
"小酒馆/微醺/清吧|清吧民谣" to listOf("清吧民谣","酒馆民谣","民谣酒馆","清吧音乐","小酒馆民谣"),
"小酒馆/微醺/清吧|深夜酒馆爵士" to listOf("酒馆爵士","清吧爵士","深夜爵士","爵士BGM","酒馆音乐"),
"小酒馆/微醺/清吧|暧昧氛围" to listOf("暧昧氛围","微醺氛围","暧昧音乐","氛围音乐","微醺BGM"),
"小酒馆/微醺/清吧|独饮慢歌" to listOf("独饮音乐","一个人喝酒","慢歌","独饮慢歌","酒馆慢歌"),
"胎教/孕产|胎教音乐" to listOf("胎教音乐","孕妇胎教","胎教歌单","胎教BGM","胎教"),
"胎教/孕产|古典胎教" to listOf("古典胎教","胎教古典","古典音乐","胎教名曲","古典胎教音乐"),
"胎教/孕产|宝宝安抚" to listOf("宝宝安抚","婴儿安抚","安抚音乐","宝宝音乐","婴儿音乐"),
"胎教/孕产|孕妈放松" to listOf("孕妈放松","孕期舒缓","孕产音乐","孕期音乐","孕妈音乐"),
"胎教/孕产|自然声胎教" to listOf("自然声胎教","胎教白噪音","自然胎教","胎教自然声","胎教氛围"),
"ASMR/音效素材|助眠ASMR" to listOf("助眠ASMR","ASMR睡眠","睡眠ASMR","放松ASMR","午睡ASMR"),
"ASMR/音效素材|场景ASMR" to listOf("场景ASMR","学习陪伴ASMR","雨声ASMR","森林ASMR","咖啡馆ASMR"),
"ASMR/音效素材|人声ASMR" to listOf("人声ASMR","耳语ASMR","轻声ASMR","读故事ASMR","双耳人声ASMR"),
"ASMR/音效素材|角色扮演ASMR" to listOf("角色扮演ASMR","医生ASMR","理发店ASMR","按摩ASMR","角色人声ASMR"),
"ASMR/音效素材|沉浸式ASMR" to listOf("沉浸式ASMR","冥想引导ASMR","催眠引导ASMR","解压ASMR","专注ASMR"),
"搞笑/神曲/恶搞|搞笑神曲" to listOf("搞笑神曲","沙雕音乐","搞笑音乐","神曲","搞笑歌"),
"搞笑/神曲/恶搞|鬼畜恶搞" to listOf("鬼畜音乐","恶搞音乐","鬼畜","恶搞歌曲","鬼畜音频"),
"搞笑/神曲/恶搞|方言搞笑" to listOf("方言搞笑","搞笑方言","方言音乐","方言神曲","方言歌"),
"搞笑/神曲/恶搞|土味神曲" to listOf("土味神曲","网络神曲","土味音乐","网络音乐","土味歌"),
"搞笑/神曲/恶搞|整活BGM" to listOf("整活BGM","搞笑BGM","整活音乐","搞笑配乐","视频配乐"),
"短视频二创形态|变速版" to listOf("变速版","加速版","减速版","混音变速","卡点变速"),
"短视频二创形态|DJ版" to listOf("DJ版","车载DJ版","夜店DJ版","Remix版","DJ串烧"),
"短视频二创形态|女声翻唱" to listOf("女声翻唱","甜美女声翻唱","治愈女声翻唱","清亮女声翻唱","女声弹唱"),
"短视频二创形态|男声翻唱" to listOf("男声翻唱","深情男声翻唱","沙哑男声翻唱","民谣男声翻唱","男声弹唱"),
"短视频二创形态|清唱版" to listOf("清唱版","纯人声清唱","无伴奏清唱","女声清唱","男声清唱"),
"短视频二创形态|现场版" to listOf("现场版","Live版","演唱会现场","音乐节现场","现场弹唱"),
"纯人声/合唱|阿卡贝拉" to listOf("阿卡贝拉","纯人声合唱","无伴奏合唱","人声乐团","和声清唱"),
"纯人声/合唱|清唱" to listOf("清唱","纯人声清唱","无伴奏清唱","女声清唱","男声清唱"),
"纯人声/合唱|合唱团" to listOf("合唱团","经典合唱","校园合唱","红歌合唱","合唱音乐"),
"乐器/翻奏|钢琴" to listOf("钢琴翻奏","钢琴演奏","钢琴纯音","流行钢琴","钢琴弹唱"),
"乐器/翻奏|吉他" to listOf("吉他翻奏","吉他弹奏","吉他弹唱","民谣吉他","指弹吉他"),
"乐器/翻奏|古筝" to listOf("古筝翻奏","古筝演奏","古筝音乐","古筝纯音","古筝弹奏"),
"乐器/翻奏|二胡" to listOf("二胡翻奏","二胡演奏","二胡音乐","二胡纯音","二胡名曲"),
"乐器/翻奏|笛子" to listOf("笛子翻奏","笛子演奏","笛子音乐","笛子纯音","竹笛演奏"),
"乐器/翻奏|琵琶" to listOf("琵琶翻奏","琵琶演奏","琵琶音乐","琵琶纯音","琵琶名曲"),
"乐器/翻奏|小提琴" to listOf("小提琴翻奏","小提琴演奏","小提琴音乐","小提琴纯音","小提琴名曲"),
"乐器/翻奏|架子鼓" to listOf("架子鼓翻奏","架子鼓演奏","架子鼓音乐","鼓演奏","架子鼓"),
"乐器/翻奏|尤克里里" to listOf("尤克里里翻奏","尤克里里弹唱","尤克里里演奏","尤克里里音乐","尤克里里"),
"乐器/翻奏|乐器翻奏/伴奏" to listOf("乐器翻奏","乐器伴奏","器乐翻奏","伴奏音乐","纯音乐演奏"))}
 private val slotWeight=listOf(1.0,0.9,0.8,0.8,0.7)
 // App二级名与金词文件名的3处差异映射(0.3.307核对发现,不改分类显示名)
 private val subAlias=mapOf("触发音/敲击" to "场景ASMR","转场卡点音效" to "沉浸式ASMR",
  "环境道具音效" to "角色扮演ASMR")
 fun words(cat:String,sub:String):List<String> =
  goldKeywords["$cat|$sub"]?:goldKeywords["$cat|${subAlias[sub]}"]?:listOf(sub)
 data class Entry(val song:Song,val level1:String,val level2:String,val keyword:String,
  val hit:Int,val quality:Double,val match:Double,val at:Long)
 private val pool=java.util.concurrent.ConcurrentHashMap<String,List<Entry>>()
 private val index=java.util.concurrent.ConcurrentHashMap<String,Pair<Long,List<Song>>>() // cat|mode -> (生成时,首条+备选)
 private val cooldown=java.util.concurrent.ConcurrentHashMap<String,Long>()
 private val building=java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String,Boolean>())
 @Volatile private var loaded=false
 @Volatile private var poolLoaded=false // 全量池后台读完才允许写pool文件,防半成品覆盖落盘池
 private val exec=java.util.concurrent.Executors.newFixedThreadPool(2){r->Thread(r,"gold-pool").apply{isDaemon=true}}
 private val urgentExec=java.util.concurrent.Executors.newSingleThreadExecutor{r->Thread(r,"gold-urgent").apply{isDaemon=true}} // 点击冷分类插队造索引,不排预热队列
 private val loadLock=Object()
 const val FRESH_MS=12*3600*1000L // 索引12小时新鲜,隔夜不全量重造;过期仍可作首条(后台刷新),不阻塞点击
 private fun dir(c:Context)=File(c.filesDir,"goldpool").apply{mkdirs()}
 private fun atomicWrite(f:File,text:String){val tmp=File(f.parentFile,f.name+".tmp")
  tmp.writeText(text);if(!tmp.renameTo(f)){f.writeText(text);tmp.delete()}}
 fun load(c:Context){if(loaded)return;synchronized(loadLock){if(loaded)return
  runCatching{val o=JSONObject(Store.getStr(c,"gold_cooldown","{}"))
   o.keys().forEach{k->cooldown[k]=o.optLong(k)}}
  // 先读首条索引(轻),全量池随后读;两者任一损坏只丢该文件不崩
  runCatching{val a=JSONArray(File(dir(c),"first_track_index.json").readText())
   for(i in 0 until a.length()){val o=a.getJSONObject(i)
    val songs=mutableListOf<Song>();val sa=o.optJSONArray("songs")?:JSONArray()
    for(j in 0 until sa.length())songs+=Song.from(sa.getJSONObject(j))
    if(songs.isNotEmpty())index[o.optString("cat")+"|"+o.optString("mode")]=o.optLong("at") to songs}}
  loaded=true // 索引读完才放行快路径,防并发点击看到空索引误判冷池
  // 全量池文件可达2MB+,后台读不堵点击;读完前点击只用首条索引组队(fromPool已合并索引歌)
  val app=c.applicationContext
  exec.execute{if(!File(dir(app),"pool_tracks.json").exists())poolLoaded=true // 首装无池文件可直接写
   runCatching{val a=JSONArray(File(dir(app),"pool_tracks.json").readText())
   val byCat=mutableMapOf<String,MutableList<Entry>>()
   for(i in 0 until a.length()){val o=a.getJSONObject(i)
    val e=Entry(Song.from(o.getJSONObject("song")),o.optString("level1"),o.optString("level2"),
     o.optString("source_keyword"),o.optInt("gold_hit_count",1),o.optDouble("quality_score",0.5),
     o.optDouble("category_match",0.8),o.optLong("generated_at"))
    if(e.song.name.isNotBlank())byCat.getOrPut(e.level1){mutableListOf()}+=e}
   byCat.forEach{(k,v)->val cur=pool[k];if(cur==null||cur.size<v.size)pool[k]=v}
   poolLoaded=true}}}}
 @Volatile private var lastSaveMs=0L
 @Synchronized private fun save(c:Context){
  val nowMs=System.currentTimeMillis()
  if(nowMs-lastSaveMs<1500)return // 合并写盘,防造池期间数百次全量序列化
  lastSaveMs=nowMs;runCatching{
  val pa=JSONArray();pool.entries.sortedByDescending{it.value.maxOfOrNull{e->e.at}?:0L}.take(60)
   .forEach{(_,list)->list.take(80).forEach{e->pa.put(JSONObject()
    .put("pool_id",e.level1+"_"+e.level2+"_gold_v1").put("level1",e.level1).put("level2",e.level2)
    .put("mode","default").put("track_id",e.song.key).put("song",e.song.toJson())
    .put("source_layer","gold").put("source_keyword",e.keyword).put("gold_hit_count",e.hit)
    .put("category_match",e.match).put("playable_status","full")
    .put("url_cache_key",e.song.key).put("quality_score",e.quality)
    .put("dedup_fingerprint",Reco.workKey(e.song)).put("duration",e.song.duration)
    .put("pool_version","v1").put("generated_at",e.at).put("status","active"))}}
  if(poolLoaded)atomicWrite(File(dir(c),"pool_tracks.json"),pa.toString())
  val ia=JSONArray();index.forEach{(k,v)->val p=k.split("|",limit=2)
   val sa=JSONArray();v.second.forEach{sa.put(it.toJson())}
   ia.put(JSONObject().put("cat",p[0]).put("mode",p.getOrElse(1){"默认"})
    .put("at",v.first).put("source_layer","gold").put("songs",sa))}
  atomicWrite(File(dir(c),"first_track_index.json"),ia.toString())}}
 private fun cooled(song:Song)= (cooldown[song.key]?:0L)>System.currentTimeMillis()
 /** 成品索引点击过滤用:只读内存冷却表,不触发load文件IO。 */
 fun isCooled(song:Song)=cooled(song)
 /** 失败负缓存+冷却30分钟:同一首不重复进首条;Player连跳3首后切fallback */
 fun markFailed(c:Context,song:Song){load(c)
  cooldown[song.key]=System.currentTimeMillis()+30*60*1000L
  runCatching{val o=JSONObject();cooldown.entries.filter{it.value>System.currentTimeMillis()}
   .forEach{o.put(it.key,it.value)};Store.putStr(c,"gold_cooldown",o.toString())}}
 /** 点击读首条索引:首条+备选2-3首(不同歌曲,优先不同音源),冷却歌剔除。无索引返回空。 */
 fun first(c:Context,cat:String,mode:String):List<Song>{load(c)
  val v=index["$cat|$mode"]?:index["$cat|默认"]?:return emptyList()
  return v.second.filter{!cooled(it)}}
 // 预置首曲索引(0.3.312第一批):assets/first_tracks.json随包发布,53分类x12首,
 // 生成时只用金词锚点搜四平台+严格过滤(tools/gen_first_tracks.py),每类前3首
 // 不同音源作首曲/备选;冷启动/清数据点击只读这份索引,零搜索。运行时金池
 // 只后台补批/续批,不挡首曲。冷却(解析失败30分钟)歌剔除,不重复踩死链。
 @Volatile private var seed:Map<String,List<Song>>?=null
 fun seedLoad(c:Context):Map<String,List<Song>>{
  seed?.let{return it};synchronized(loadLock){seed?.let{return it}
   val m=runCatching{val o=JSONObject(c.assets.open("first_tracks.json")
     .bufferedReader().use{it.readText()}).optJSONObject("cats")?:JSONObject()
    val out=mutableMapOf<String,List<Song>>()
    o.keys().forEach{cat->val a=o.optJSONArray(cat)?:JSONArray()
     val list=mutableListOf<Song>()
     for(i in 0 until a.length()){val s=Song.from(a.getJSONObject(i))
      if(s.name.isNotBlank()&&s.id.isNotBlank())list+=s}
     if(list.isNotEmpty())out[cat]=list};out}.getOrDefault(emptyMap())
   seed=m;return m}}
 fun seedSongs(c:Context,cat:String):List<Song>{load(c)
  return seedLoad(c)[cat].orEmpty().filter{!cooled(it)&&!QueueGate.tooShort(it,cat)}}
 // 模式种子:只取音乐类(形态/助眠/ASMR/播客/儿歌等不混入三模式听歌,防串类),
 // 每类前3首(不同音源),带真实分类进decide按模式配额选。
 private val nonMusicCats=setOf("ASMR/音效素材","播客/有声内容","白噪音/环境音",
  "儿歌亲子","胎教/孕产","冥想/瑜伽/正念","助眠","戏曲/传统曲艺","音乐视频",
  "搞笑/神曲/恶搞","纯人声/合唱","乐器/翻奏","短视频二创形态","深夜电台")
 fun seedModeSongs(c:Context):List<Pair<String,Song>>{load(c)
  return seedLoad(c).entries.filter{it.key !in nonMusicCats}
   .flatMap{(cat,list)->list.take(3).filter{!cooled(it)&&!QueueGate.tooShort(it,cat)}.map{cat to it}}}
 fun indexAgeMs(c:Context,cat:String,mode:String):Long{load(c)
  val v=index["$cat|$mode"]?:index["$cat|默认"]?:return Long.MAX_VALUE
  return System.currentTimeMillis()-v.first}
 fun poolSize(c:Context,cat:String):Int{load(c);return pool[cat]?.count{!cooled(it.song)}?:0}
 /** 金池候选(点击本地组队用,不走网络):按金词命中/质量/分类相关排序 */
 fun candidates(c:Context,cat:String):List<Reco.Candidate>{load(c)
  val heard=Brain.heardWorkKeys(c)
  return pool[cat].orEmpty().filter{!cooled(it.song)&&!QueueGate.tooShort(it.song,cat)}
   .sortedWith(compareBy<Entry>({if(Reco.workKey(it.song) in heard)1 else 0})
    .thenByDescending{it.hit*2.0+it.quality+it.match})
   .mapIndexed{r,e->Reco.Candidate(e.song,"search",cat,r)}}
 fun allCandidates(c:Context):List<Reco.Candidate>{load(c)
  return pool.values.flatten().filter{!cooled(it.song)&&!QueueGate.tooShort(it.song,it.level1)}
   .sortedByDescending{it.hit*2.0+it.quality+it.match}.take(300)
   .mapIndexed{r,e->Reco.Candidate(e.song,"search",e.level1,r)}}
 /** 三模式秒播:全量池后台读完前,53类首条索引歌直接作模式候选(内存Map,毫秒级) */
 fun indexCandidates(c:Context):List<Reco.Candidate>{load(c)
  val seen=mutableSetOf<String>();val out=mutableListOf<Reco.Candidate>()
  index.entries.filter{it.key.endsWith("|默认")}.forEach{(k,v)->
   val cat=k.substringBefore("|")
   v.second.filter{!cooled(it)&&!QueueGate.tooShort(it,cat)&&seen.add(it.key)}
    .forEach{song->out+=Reco.Candidate(song,"search",cat,out.size)}}
  return out}
 /** fallback链:相似分类金池热歌(其它分类池) -> 全局(调用方再接榜单/熟歌);不混入gold池 */
 fun fallbackSongs(c:Context,cat:String,limit:Int=20,
  exclude:Set<String> =emptySet()):List<Song>{load(c)
  // 上一批零重合硬排除(0.3.316二次回炉):fallback本身统一剔除上一批+
  // 调用方排除集(skipFailed传电台全部历史+当前队列),过滤在take(limit)
  // 之前,被排除的热门歌不占名额,后面干净的歌顶上,不少出也不重复。
  val banned=VariantStore.lastBatch(c)+exclude
  return pool.entries.filter{it.key!=cat}.flatMap{it.value}
   .filter{!cooled(it.song)&&!QueueGate.tooShort(it.song,it.level1)&&
    Reco.workKey(it.song) !in banned}.sortedByDescending{it.hit*2.0+it.quality}
   .distinctBy{Reco.workKey(it.song)}.take(limit).map{it.song}}
 private fun deriveIndex(cat:String,entries:List<Entry>){
  val ranked=entries.filter{!cooled(it.song)}
   .sortedByDescending{it.hit*2.0+it.quality+it.match}
  val picked=mutableListOf<Song>();val usedWork=mutableSetOf<String>();val usedSrc=mutableSetOf<String>()
  // 首条+备选:不同歌曲;备选优先不同音源(同歌不同版本不算备选)
  for(e in ranked){if(picked.size>=4)break
   val w=Reco.workKey(e.song);if(w in usedWork)continue
   if(picked.isNotEmpty()&&e.song.source in usedSrc&&ranked.any{Reco.workKey(it.song) !in usedWork&&it.song.source !in usedSrc})continue
   usedWork+=w;usedSrc+=e.song.source;picked+=e.song}
  if(picked.isEmpty())return
  val now=System.currentTimeMillis()
  listOf("默认","熟悉","新鲜").forEach{m->index["$cat|$m"]=now to picked}}
 private val clipRe=Regex("试听|片段|铃声|伴奏版|纯音乐版")
 private val longOk=setOf("深夜电台","播客/有声内容","ASMR/音效素材","白噪音/环境音","助眠","冥想/瑜伽/正念","胎教/孕产","戏曲/传统曲艺","音乐视频")
 /** 后台造池:每二级5金词并行搜Top20,合并去重/版本分开/质量闸门,Top30/二级入池;
  * 每完成一个二级即更新首条索引(点击800ms等待可命中),全程不占用户链路。单飞+2线程限流。 */
 fun buildAsync(c:Context,cat:String,filter:(String,List<Song>)->List<Song>,force:Boolean=false,
  firstSubOnly:Boolean=false){
  load(c);val app=c.applicationContext
  // 索引优先两阶段(0.3.307):先53类各造首个P0二级出首条索引(点击秒出),再排队造整池;
  // 两阶段分开单飞键,整池任务排在索引任务之后由同一队列顺序执行,不互相堵死。
  val urgent=force&&firstSubOnly
  val bkey=cat+when{urgent->"#idxU";firstSubOnly->"#idx";else->"#full"}
  if(!building.add(bkey))return
  (if(urgent)urgentExec else exec).execute{try{
   // 执行时再查新鲜度(排队期间可能已造好/落盘池已读入):索引新鲜跳索引阶段,池>=40跳整池
   if(!force&&((firstSubOnly&&indexAgeMs(app,cat,"默认")<FRESH_MS)||(!firstSubOnly&&poolSize(app,cat)>=80)))return@execute
   val mc=MusicCats.firstOrNull{it.name==cat}?:return@execute
   val subsAll=mc.subs.sortedBy{when(it.pri){"P0"->0;"P1"->1;else->2}}
   val subs=if(firstSubOnly)subsAll.take(1) else subsAll
   val heard=Brain.heardWorkKeys(app) // 后台补新:听过的排除,不当新候选入池
   val acc=mutableListOf<Entry>()
   for(sub in subs){
    val ws=words(cat,sub.name)
    val ex=java.util.concurrent.Executors.newFixedThreadPool(5)
    val cs=java.util.concurrent.ExecutorCompletionService<Pair<Int,List<Song>>>(ex)
    try{ws.forEachIndexed{i,w->cs.submit(java.util.concurrent.Callable{
      i to runCatching{MusicApi.search(w,1,timeoutMs=3500,minResults=12).take(20)}
       .getOrDefault(emptyList())})}
     val byWork=LinkedHashMap<String,Entry>()
     repeat(ws.size){val f=runCatching{cs.poll(4000,java.util.concurrent.TimeUnit.MILLISECONDS)}
       .getOrNull()?:return@repeat
      val (slot,list)=runCatching{f.get()}.getOrDefault(-1 to emptyList())
      if(slot<0)return@repeat
      filter(cat,list).forEachIndexed{r,song->
       if(Reco.workKey(song) in heard)return@forEachIndexed
       if(song.name.isBlank()||clipRe.containsMatchIn(song.name))return@forEachIndexed
       if(cat !in longOk&&song.duration in 1..59)return@forEachIndexed
       if(cat !in longOk&&song.duration>900)return@forEachIndexed
       val w=Reco.variantKey(song) // 版本不同不合并:原版/翻唱/DJ/变速/Live分开
       val q=(0.45+slotWeight[slot]*0.25+(1.0-r/20.0)*0.2+
        (if(song.cover.isNotEmpty())0.05 else 0.0)+
        (if(song.duration in 90..600)0.05 else 0.0)).coerceIn(0.0,1.0)
       val old=byWork[w]
       if(old==null)byWork[w]=Entry(song,cat,sub.name,ws[slot],1,q,0.8,System.currentTimeMillis())
       else byWork[w]=old.copy(hit=old.hit+1,quality=maxOf(old.quality,q))}}
     acc+=byWork.values.sortedByDescending{it.hit*2.0+it.quality}.take(30)
    }finally{ex.shutdownNow()}
    if(acc.isNotEmpty()){ // 增量落索引:首个二级完成点击即可读首条
     val old=pool[cat].orEmpty()
     // 索引阶段不缩水已有池、也不把池撑过40冒充整池;整池新结果够量才替换旧池
     val cap=if(firstSubOnly)maxOf(30,old.size) else 150
     val oldFresh=old.filter{Reco.workKey(it.song) !in heard}
     val src=if(!firstSubOnly&&acc.size>=40)acc
      else acc+(if(oldFresh.size>=20)oldFresh else old)
     val merged=src.distinctBy{Reco.variantKey(it.song)}
      .sortedByDescending{it.hit*2.0+it.quality+it.match}.take(cap)
     pool[cat]=merged;deriveIndex(cat,merged);save(app)}}
   Stage.log(app,"gold pool built $cat size=${pool[cat]?.size?:0} idxOnly=$firstSubOnly")
  }catch(e:Throwable){Stage.log(app,"gold pool fail $cat ${e.message}")}
  finally{building.remove(bkey)}}}
}
