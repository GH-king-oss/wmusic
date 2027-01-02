# 0.3.316 Skill 独立审核材料（只交材料，审核由 Skill 独立做）

基线 0.3.315，本地 ~/workspace/wmusic，未推送（推送等用户授权卡）。
用户确认清单 10 项 + Skill 核验 315 不合格 3 阻断合并修。

## 改动明细
1. 每批零重合（分类+三模式）：VariantStore 上一批全部 workKey 持久化
   （recent_window.last_batch），选套硬排除上一批+电台历史+护栏+冷却+
   时长门，缺口从候选池填补，填不满少出不重复；开播批由 Player.noteBatch
   记账（playListV2/换一批/播完切换），预备批 record=false 不冒充上一批。
   成品兜底 fetchFinished 同样过滤上一批，不够 5 首不硬凑。
2. 候选池扩容：tools/gen_variants316.py 只用现有金词（每二级前 2 词，
   薄类用其余金词槽位，金词不扩）搜四平台，每类候选池 80 首进快照 pools
   并接线（选套填补+成品组队候选）。后台 GoldPool 造池排除听过
   （Brain.heardWorkKeys），候选排序没听过优先，池目标 80。
3. 每键 2 套轮换统一：162 键恰 2 套（热键不再 5 套、普通不再 3 套），
   cover 注入恒 2 套且须与另一套零重合否则拒绝。
4. 冷启动秒播不等预热：MainActivity.onCreate 即 VariantStore.loadAsync
   与首帧并行；点击未加载完同步读快照；预解析先解析变体队首，
   成品索引重建排在队首解析之后。快照歌曲表数组紧凑编码 469KB/3689 首。
5. 下一批不等补满 100：批目标分类 20/纯模式 30（batchTarget），
   fill/collect/switch 全按批目标；首曲加载中不备批（READY 后 ensureRefill
   备），队列剩<=2 不延后；备批队首+备选提前解析，播完直接换不空窗。
6. 队首地址钉住区：UrlCache.pinHeads（162 键x2 套队首，唯一 309 首），
   钉住地址不被普通 400 条 LRU 挤掉，TTL 过期照常失效由周期预解析刷新。
7. JS 导入阻断修（弹窗覆盖/共存已在 315）：
   - 升级不删用户导入电台 JS：只删记录在案的旧内置文件
     （radio_builtin_file）；无记录旧版仅当台单脚本<=1 份才清内置名旧拷贝，
     >=2 份（含用户导入）共存不动；手动更新同规则。
   - STATIONS 子串劫持：须真声明 `var/let/const STATIONS = [` 且台单
     能解析出有效台行才算电台 JS（RadioStations.isRadioScript），
     注释/变量名带子串不劫持；导入台单解析为空回落包内台单不变空。
   - 开关停用缓存失效：saveSources 统一 RadioStations.invalidate()，
     启用/停用/排序立即生效。
   - 无名源误报：无 @name 的脚本 peekImport 不弹同名覆盖弹窗。
8. 澳门电台备线：lx-radio.js 澳门电台加 chunklist 备线
   （provider 标注「官方chunklist备线(可能轮换)」），主线在前；
   本机抓取主线 playlist 失败，备线未实测通断，真机为准。
9. 酷我提示换平台死代码：Lx.call 汇总错误保留「提示音频」内部标记
   （旧版 userErr 清洗后标记消失，noticeSeen 恒 false），界面显示仍走
   userErr 清洗；换线路全败后换平台同首路径可达。
10. 歌单重叠修零：同键两套 workKey 零重合（315 分类套间重叠 12/12），
    批内无重复；gold_candidates.min.json 死体积已删，候选池并入快照
    pools 并接线。

## 实验室验证（本机，非真机）
- tools/batch316_lab.py 三遍 ALL PASS：162 键x2 套、分类 20/模式 30、
  候选池每类 80、同键零重合、冷启动快照解析模型中位约 35ms(共享VM波动大)、
  连续 40 次点击（分类/模式/组合）每批零重合、同分类连点 6 批零重合、
  下一批预备与历史零重合 3 步、队首钉住区 LRU 模型 309 钉住不被挤、
  提示音频标记可达、STATIONS 子串/坏台单不劫持、澳门备线、207 台不变、
  源码接线与括号平衡。
- 局限：无真机/无真模拟器，模拟操作为算法模型；秒播耗时、chunklist
  通断、提示音频真机换平台、冷启动首点，以真机为准，不宣称已修好。

## 待真机测
连点分类/模式每批是否零重复、换一批/播完下一批是否秒换不空窗、
冷启动首点速度、澳门电台主备线、酷我过期是否换平台播同一首、
导入电台 JS 升级后是否保留、停用开关台单是否立即变化、无名源导入
是否不再误弹同名弹窗。

## 二次回炉（Skill 复核不合格 3 漏网，全链路统一硬排除 lastBatch）

本地 ~/workspace/wmusic，未推送（推送等用户授权卡通知常驻）。版本仍 0.3.316/616。

1. 点击兜底 decide 路径：Brain.decide 入口统一硬排除上一批全部 workKey
   （VariantStore.lastBatch，含 recoEnabled=false 分支），不靠调用方自觉。
   覆盖全部 10 处调用点：fetchCategory 金池 fromPool / 800ms fallback 全局 /
   冷启动实时搜 partial+final、fetchMode 池组队 / 熟歌暂定 / 网络 partial+final、
   成品组队 buildFinishedOne、新歌续拉；续批时上一批=当前批，补满/下一批
   同样不与当前批重复。Brain.rank 同规则。暂定预解析 prov 三处
   （fromPool/800ms fallback/fetchMode 池）先滤上一批再预解析。
   decide 被上一批全滤空时 fetchCategory 800ms fallback 落冷启动实时搜、
   fetchMode 池路径落网络多路拉真新歌，不返回空批、不拿上一批凑数。
   主页点新歌：点中首歌为用户明确选择保留，自动跟上的尾巴滤上一批。
   用户明确点击的固定列表（搜索/收藏/榜单/歌单 playListSimple）不属自动
   组队，不硬排除（用户点哪首播哪首）。
2. skipFailed fallback：GoldPool.fallbackSongs 内置硬排除上一批 + 调用方
   exclude 集，过滤在 take(limit) 之前（被排除热门歌不占名额，干净歌顶上）；
   Player.skipFailed 传电台全部历史 radioHistoryNames（含已备下一批）+
   当前队列 workKey，队列判重由 key 升级 workKey（同歌异音源也算重复）。
   fetchCategory 的 fallbackSongs(30) 同样内置排除。freshCandidates 补
   lastBatch 过滤。插入歌仍 extendBatch+记历史，连跳两次兜底互不重复。
3. 恢复 playListV2：radio 且 start>0（仅中央播放恢复上次队列）整批保留
   queue=uniq、index=start，不再 drop(start) 截断；记账改 extendBatch
   合并，不再 noteBatch 覆盖，idx 前已上屏歌不从硬排除集消失；恢复后
   下一次点击不重复 idx 前歌。新批 start=0 仍 noteBatch 覆盖记账，
   lastBatch 不无限膨胀。

实验室：tools/batch316_rework2_lab.py 三遍 94/94 ALL PASS——三路径各模拟
三遍（候选最坏排序：上一批/历史歌排最前），含旧逻辑对照（路径1 旧版
20/20 重复、路径2 旧版漏 7 首、路径3 旧版 idx 前歌全消失）证明漏网
真实且新逻辑零重合；静态核查 10 处 decide 调用点经中央门、fallback
过滤在 take 前、恢复无 drop。原 tools/batch316_lab.py 回归 53/53 ALL PASS。
局限：无真机/无真模拟器/本机无 kotlinc 与 gradlew 未本地编译，编译与
真机零重合/恢复队列完整性以推送后构建+真机为准，不宣称已修好。

待真机测：连点分类/模式走兜底路径（金池未命中/断网恢复）是否零重复、
连续坏源跳歌插入兜底歌是否与已播/下一批重复、杀进程重开中央播放恢复
后队列是否整批在（idx 前歌可回看）且再点分类不重复恢复批。

## 三次回炉（Skill 复核 3 漏网）

本地 ~/workspace/wmusic，未推送（推送等用户授权）。版本仍 0.3.316/616。

1. select 提前记账删：VariantStore.select 的 record 分支删 noteBatch，
   只记轮换窗口（recent/useCount，saveRecent 持久化，last_batch 原样
   写回）；lastBatch 只认实际开播——Player 四处：playListV2 新批、
   changeBatch 本地、changeBatch 网络、播完 switchToNextBatch。
   连点时第一次 select 结果被 pickGen 作废/加载失败未开播，不再顶掉
   真正在播批的硬排除，第二次选套仍与在播批零重合。
2. 恢复显式标记：playListV2 新增 restore:Boolean=false 参数，恢复走
   if(restore) 不靠 start>0 猜；中央播放恢复调用方显式 restore=true
   （仅一处）。idx=0 恢复（刚开播就杀进程）也整批保留（含补满/兜底
   尾巴超批目标部分）、index=idx、extendBatch 合并记账不覆盖；
   新批 restore=false 仍 take 批目标+noteBatch 覆盖，lastBatch 不膨胀。
   Player.init 直接恢复路径不变（本就整批+extendBatch）。
3. changeBatch 网络代次守卫：网络路径启动捕获 gen=radioGen，
   provider 返回后 IO 线程与切主线程前双道复检，不一致整批丢弃——
   不碰 queue/index/lastBatch，不合并 reasons（合并移入主线程守卫后
   成功分支），不恢复 oldQueue 盖新批，不弹「换一批失败」toast。
   覆盖期间点新分类/模式（beginPending/playListV2）、播完自动切批
   （switchToNextBatch）、取消分类（updateRadioContext）三类中断，
   均 radioGen++。代次一致时正常换批/空批保留旧队列不变；
   本地同步换批路径不变。changingBatch 仍 finally 复位，丢弃后可再点。

实验室：tools/batch316_rework3_lab.py 三模拟各三遍 61/61 ALL PASS——
模拟1 连点作废（旧逻辑在播批 20/20 重复、新零重合、未开播不冒充）；
模拟2 idx=0 恢复 26 首整批（旧逻辑截断 20+覆盖丢 9 首记账、下批
重复 9 首、新整批保留零重合，idx=25 与新批覆盖不膨胀回归）；
模拟3 三类中断各一遍（旧逻辑迟到批盖新批、新双道守卫丢弃无 toast，
代次一致正常换批/空批保留）。静态核查：Variants 内 noteBatch 只剩
定义、Player 开播四处、restore 标记仅一处调用、双道守卫与 reasons
合并顺序、括号平衡。回归：batch316_rework2_lab 94/94、
batch316_lab 53/53、batch316_rework_lab 50/50 ALL PASS。
局限：无真机/无真模拟器/本机无 kotlinc 与 gradlew 未本地编译，
编译与真机行为以推送后构建+真机为准，不宣称已修好。

待真机测：连点两个分类/模式后播的批是否与此前在播批零重复；
刚开播（第 1 首）杀进程重开中央播放，队列是否整批在且再点分类
不重复恢复批；换一批网络慢时立刻点新分类，新批是否不被迟到批
盖掉且无「换一批失败」误弹。

## 四次回炉（Skill 三次复核第 3 项漏网：changeBatch 明确操作中断）

本地 ~/workspace/wmusic，未推送（推送等用户授权）。版本仍 0.3.316/616。
只改 Player.kt 一处功能逻辑，未动 UI/导航/其它功能；MainActivity 未改
（队列弹窗仍读 Player.changingBatch 两处：按钮 enabled 与「换批中…」文案）。

改动（Player.kt）：
1. 独立代次令牌：新增 changeBatchGen / changeBatchOwner（当前占位飞行
   令牌，0=无）/ changeBatchLock 与 invalidateChangeBatch()
   （changeBatchGen++、owner=0、changingBatch=false，synchronized 内）。
   invalidate 不碰 radioGen / nextBatch / queue，后台 collectNextBatch
   备批（radioGen 守卫）不被误杀，备批保留。
2. 明确操作 bump 令牌（真改变 queue/index 才 bump）：
   - playAt：下标有效且非当前歌时 bump（点当前歌无操作不 bump）。
   - removeFromQueue / restoreToQueue：守卫通过、真移除/真恢复时 bump
     （移除当前歌、恢复已在队列的歌不 bump）。
   - next：auto=false 时 bump（手动下一首，含队尾系统推进调 next()）；
     自然播完 next(auto=true) 不 bump，等着的换批回来照常整批换。
   - prev：真移动三分支 bump（radio index>0、随机历史、非随机
     queue.size>1）；批首停本首、单首绕回自身不 bump。
   - 已 radioGen++ 的路径同样 invalidate 清占位：beginPending、
     playListV2、updateRadioContext（provider 非空分支）、
     switchToNextBatch、changeBatch 本地切批。
3. changeBatch 改令牌持有式：
   - 入口按 owner 占位拦（changeBatchOwner!=0 才 onDone(false)），
     不再按 changingBatch 布尔拦；中断已清占位时，旧网络飞行未回来
     也可立刻再点：本地备批就绪直接本地切，无备批起新网络飞行。
     真飞行占位中重复点仍拦（防双飞行）。
   - 本地切批先 invalidate 作废旧飞行，再 radioGen++ 整批换（其余不变）。
   - 网络飞行登记 token（synchronized 内 changeBatchGen++ 并设
     owner=token、changingBatch=true），捕获 gen=radioGen 不变；
     provider 返回后 IO 线程与切主线程前双道复检
     gen!=radioGen || token!=changeBatchGen，不一致整批丢弃：不碰
     queue/index/lastBatch/reasons，不弹失败 toast。
   - 空批分支删快照恢复（oldQueue/oldIndex 全文件已无）：只设 error
     提示 + onDone(false)，queue/index 原样保留——等待期间的移除、
     playAt 位置、appendNew/skipFailed 插入歌不被抹掉（appendNew 与
     skipFailed 插入本身不 bump 令牌）。无中断空批仍保留当前队列
     提示失败；无中断成功批照常整批换 + noteBatch 记账。
   - finally 令牌持有式清占位：synchronized 内仅 owner==token 时
     owner=0、changingBatch=false；被中断的旧飞行回来不清新飞行的
     占位，也不弹 toast。

实验室：新增 tools/batch316_rework4_lab.py，三模拟各三遍 103/103
ALL PASS——模拟1 等待中五种明确操作（playAt/手动 next/prev/remove/
restore）各一轮：占位即清、radioGen 不动、备批保留，迟到批丢弃不
顶掉、无误弹、lastBatch 不变；旧逻辑对照点歌被迟到批整批顶掉
（index 打回 0）。无操作（点当前歌/移除当前歌/批首 prev）与自然
播完 next(auto) 不作废，换批照常兑现。模拟2 移除后空批不恢复无
误弹；appendNew/skipFailed 插入后空批只提示、插入全保留；旧逻辑
对照移除歌被快照恢复、插入歌被抹、位置打回。无中断空批/成功批
原语义回归。模拟3 中断后本地备批就绪立刻切、旧飞行迟到丢弃不盖
回；无备批立刻起新飞行、旧飞行不清新占位、新飞行兑现；真飞行中
重复点仍拦；换分类类中断后同样可再点。旧逻辑对照中断后误弹
失败、本地备批切不了。静态核查：令牌字段/锁、invalidate 不碰
radioGen/备批/队列、owner 入口、本地作废、双道双守卫、空批无
快照、finally 持有式、各 bump 点、collectNextBatch 无 invalidate、
appendNew 不 bump、UI 两处引用不变、版本不变、括号平衡。
回归：batch316_lab 53/53、batch316_rework_lab 50/50、
batch316_rework2_lab 94/94、batch316_rework3_lab 61/61 ALL PASS。
局限：无真机/无真模拟器，本机无 kotlinc/gradle/java 且无 gradlew，
未本地编译；实验室为算法模型+源码静态核查，编译与真机行为以推送
后构建+真机为准，不宣称已修好。

待真机测：点换一批网络慢时在队列弹窗点一首歌开播，迟到批回来
是否不顶掉刚点的歌且无「换一批失败」误弹；等待中移除一首后空批
/失败回来，移除的歌是否不回来；中断后立刻再点换一批，本地备批
就绪是否直接切、无备批是否正常起新换批；手动下一首/上一首后
迟到批是否不盖当前歌；自然播完期间换批回来是否照常整批换。

## 五次回炉（Skill 阻断 1 项）+ 至臻母带复刻落代码

本地 ~/workspace/wmusic，未推送（推送等用户授权卡）。版本仍 0.3.316/616，
未改界面布局/导航/名字（至臻开关判定与提示文案随功能改）。

### 1. 电台删除保护计数（Skill 阻断）
- Speed.kt radioScriptCount 改数全部台单脚本（不分启用/停用）；
  importedScript 播放选用仍只认启用，未动。
- Lx.kt ensureRadioSource/updateSources 删除保护：全部台单 >=2 份，
  或启用中的导入台单与包内不同，即视为用户台单——升级/手动更新
  共存不动、不塞回内置。覆盖用户台单启用+内置停用、用户台单启用
  +内置已删（只剩用户同名台单）两种场景；代价是无记录时仅剩一份
  启用中的同名旧拷贝无法区分是用户台单还是旧内置，按保护用户优先
  不升级该拷贝。仅剩停用旧内置照常升级并保留停用；记录在案
  （radio_builtin_file）只换记录那份；首装导入、删内置无用户
  不塞回，均不变。

### 2. 至臻母带（用户已确认执行，名字不变）
- 可单独使用：原声下直接生效（原拦截提示已去），切原声不清除
  至臻状态、切回音效自动恢复，原声/原声+至臻/音效/音效+至臻
  四种相互切换；重启恢复含原声基底；旧黑钻槽位存档迁移为
  原声+至臻开。
- 用 wmusic 自有链实现同等响度/曲线方向（对照来源仅作参数对照，
  未移植其代码结构；材料不罗列完整参数表）：EQ 增量分频段放大
  （低频段显著、临场段次之、空气段收、超低克制、浑浊净空保持，
  人声基底临场增量收一档）；空间/动态只加不减（低于目标向上补
  六成余、高于目标保留，全景/现场声场不被削，超重低音核心不被
  稀释）；makeup 不再反扣、净增响度（超重低音增幅收一档，至臻
  增量不触发耳机余量反扣）；胶水压缩适度加强；限幅天花板抬高
  但保留真峰值安全余量不贴顶，开关过渡平滑。
- MediaPlayer 兜底链同步：原声+至臻不绕过（不再全关释放音效），
  EQ 增量同方向、响度净增同档、声场/低音/混响含至臻。

### 实验室（本机合成信号，非真机）
- 新增 tools/master316_lab.py，86/86 ALL PASS，三遍（三种合成
  信号：鼓点/贝斯/人声谐波/伴奏/高频，参数从源码解析）：
  电台两场景旧逻辑对照误删+复活、新逻辑用户台单在+内置不复活
  （升级与手动更新各一），四项回归场景；状态机九步（原声开至臻、
  切音效/切原声保留/切回恢复、重启恢复、四种切换、旧槽位迁移）
  含旧逻辑拦截对照；方向比值与空间只加不减逐基底核查。
- 净效果（叠至臻 vs 同基底未叠，三遍范围）：原声 RMS +3.00~+3.40dB、
  低频（20-160Hz）+4.76~+5.03、临场（2-5kHz）+5.06~+5.57、
  真峰值 -0.89~-1.39dBTP；对实验室仿真目标（RMS +3.26/低频 +4.48/
  临场 +6.21/真峰值 -0.76）误差 RMS 0.13~0.26、低频 0.28~0.55、
  临场 0.64~1.15、真峰值 0.13~0.63，未完全对齐、临场仍低约 1dB。
  其余基底（HiFi/人声/全景/现场/超重低音 A/B）三遍 RMS、低频、
  临场、人声带均为净增强，真峰值均 <0dBTP；人声基底低频净增
  最大（约 +6.3dB），超重低音 RMS 净增约 +2.3~+2.5dB。
- 回归：batch316 五套全过（53/50/94/61/103，ALL PASS）。
- 局限：本机无 kotlinc/gradle/java 且无 gradlew，未本地编译；
  无真机/无真模拟器，音频为简化链模型（后环绕去相关/HRIR、
  殿堂/IR 卷积、限幅攻放近似），净数据只代表本模型，不宣称
  修好或 1比1 已达成，真机同歌同音量对比为准。

### 待真机测
导入电台 JS 启用+内置停用/删除后升级与手动更新，用户台单是否
保留、内置是否不复活；原声开至臻是否直接生效、切原声/切回
音效/杀进程重开至臻状态是否保留；原声+至臻与各音效+至臻同歌
同音量听感（响度/低频/临场/破音），人声+至臻低频是否过量。

## 构建失败修复（Run #364 / 53246466155，commit 1788bfd）

- 首条 error 注解：GoldPool.kt:421 Function 'fallbackSongs' without
  a body must be abstract。根因：泛型闭合 `>` 紧贴赋值 `=` 写成
  `Set<String>=emptySet()`，Kotlin 词法把 `>=` 当比较运算符，
  解析在 `=` 处报 Expecting a '>'，函数体被吞、连带报无函数体。
  同类共 6 处（0.3.315 两次失败 Variants heads 亦同因）：
  GoldPool fallbackSongs 参数默认值、Speed parseStations 返回类型
  `Map<String,List<String>>>=`、Variants lastBatch/poolFor/select
  参数默认值/heads 返回类型。修复仅在 `>` 与 `=` 间加一个空格
  （`> =`），不改功能/UI/版本号（仍 0.3.316/616）。
- 本机验证：临时装 Temurin JRE17 + kotlinc 2.0.21（与 CI 同版）
  全量编译 15 个 kt：修复前 syntax error 集中于上述 6 处；
  修复后 syntax/without-a-body 错误为 0。加 android.jar
  (platform-35) 后 Brain/GoldPool/Speed/Variants/Core/Reco 等
  11 文件零错误；Dsp/Lx/Player/MainActivity 剩余报错均为本机缺
  media3/quickjs/coroutines/compose 库的连带 unresolved，
  非本次改动引入，CI 为准。
- 实验室复跑：batch316 五套 + master316 全部 ALL PASS，无回归。
- 待 CI 构建结果与真机验证，不宣称已修好。
