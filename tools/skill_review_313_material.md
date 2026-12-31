# 0.3.313 Skill 独立审核材料（只交材料，审核由 Skill 独立做）

## 本批改动（本地未推送，推送授权多次被拒，待用户审核授权卡）
原 313 已含：秒播/封面/按钮漏字/弹窗/间距/音源 CDN 共存等（见 batch313/source313/cover313/sim313）。
本次新增：搜索接通 JS 声明的四平台外平台。

## 新增改动明细
1. Core.kt `searchJobs()`：搜索平台 = 启用源 JS 声明集 ∩ 已知接口(kg/wy/tx/kw/mg/qs)
   + 未知声明平台（搜 JS 声明自带歌曲）。没声明不搜；无音乐声明才四平台兜底。
   修旧缺口：jobs 写死四平台，mg/qs 声明了也搜不到；只声明 mg 时旧 allow() 反而放行四平台。
2. Core.kt `searchMg/parseMg`：咪咕公开接口 search_all.do，id=copyrightId，
   与 Lx.kt mg 解析分支 songmid/copyrightId 对齐。
3. Core.kt `searchQs/parseQs`：汽水 luna pc/search/track（api.qishui.com→beta-luna 兜底），
   id=track id；上游可能要求 a_bogus 签名，空回不报错、回退声明自带歌曲、其它平台照常。
4. Speed.kt `declaredCodes()` 只算启用源（setEnabledFiles 由 LxEngine.sources/saveSources 同步）；
   停用源声明不算数。`declaredSongs(code)` 供未知平台/空回兜底。
5. 搜索缓存键含声明集：启停音源后不复用旧平台集结果。线程池按 jobs 数。
6. 导航未动（只字显示：srcLabel 显示声明平台名，如咪咕音乐/汽水音乐）；MainActivity 未改。

## 实验室验证（2026-12-31 本机）
- tools/search313_lab.py 三遍全 PASS：声明集过滤模拟（六源/只mg/只qs/未声明不搜/
  无声明兜底/未知平台/停用源不算）、mg/qs fixture 解析、代码回归。
- 回归全 PASS：batch313_lab / source313_lab / sim313 / cover313_lab / total312_lab（总清单逐项）。
- 局限：实验室出口代理 403，咪咕/汽水接口直连空回，fixture 镜像解析不冒充真机出歌；
  汽水签名风控、mg/qs 真实出歌与解析出声须真机验。无真模拟器。

## 请 Skill 独立审
功能（声明集/启停/缓存/空回）、UI（平台名显示、导航未动）、性能（并行 jobs、早退不变）、
bug（长 id、时长秒/毫秒、track 包裹层、无 id 跳过）。有 bug 打包前修并重测。
