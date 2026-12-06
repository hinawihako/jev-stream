# JEV-Stream 2.2 测试与修复报告

构建时间：2026-12-05
源基线：`JEV-Stream-2.1.apk`（com.jev.stream，versionCode 3）
产物：`out/JEV-Stream-2.2.apk`（versionCode 4，minSdk 24 / target 35）

---

## 一、测试结果

纯 JVM 测试套件（`tests/`，不依赖 Android 运行时）：

```
total 129 · passed 129 · failed 0
```

完整输出见 `qa/test-output.txt`。

该套件同时是一道架构约束：核心判断层（JEV、门控、检验层、上下文层、编排层）
全部不含 Android 依赖，若有人把 `android.*` 写进这些层，测试编译会直接失败。

| 组 | 覆盖内容 |
|---|---|
| T01–T04 | 环形缓冲不丢音、溢出计数、VAD 真静音、削波检测 |
| T05–T12 | 稳定前缀、输入闸门 8 条规则、整段改写、防抖、低电平降级、开播自检 |
| T13–T20 | 上下文增量、译文只追加不改写、滚动窗口裁剪、术语、指代、改写回滚、语种锁定 |
| T21–T33 | 门控放行/waitK/风险/超时降级、顺序闸门、JEV 静音采信、校准闭环、TTS 背压 |
| T34–T40 | 目标语言路由、识别语种标签、提示词组装、SSE 解析、语种识别回归 |
| T41–T45 | 编排层乱序归位、过期请求取消、译文去重、检验层×上下文层联动、延迟指标口径 |

## 二、测试中发现并修复的真实缺陷

这 4 个都是先写测试、测试报红之后才定位到的，不是预先计划内的改动。

**D1　校准器闭环从未生效（T31）**
`Calibrator.observe()` 用原始置信分桶，`calibrate()` 却先做温度缩放再分桶。
两边键空间不一致，观测永远落不进被读取的那个桶。叠加 2.1 本来就没人调用
`observeOutcome`，这个"可校准"实际是双重失效。
修法：`observe()` 改为与 `calibrate()` 同样先 `temperatureScale` 再分桶。

**D2　门控中性先验压低一切分数（T22）**
JEV 关闭或某片段没有任何未过期判断时，`jev` 仍保持 0.55 中性先验参与加权。
`jevWeight=0.45` 下综合分最高只能到 0.797，大量本该直接放行的内容卡在中间带。
修法：引入 `contributed` 标记，无有效判断时令 `w=0`，分数完全由 MT 质量决定。

**D3　终态片段绕过去重，句末整句重播（T43）**
`emit()` 里 `inc.trim().isEmpty() && !p.finalChunk` 的短路条件，使终态片段
即使没有新增内容也会把整句再播一遍。实测同一译文播出 2 次。
修法：终态同样走增量去重，没有新内容就不产出。

**D4　稳定前缀过度截断（T05）**
`trimToBoundary` 无条件回退到上一个词边界，即使该词在所有观测里都已说完
（后面跟着空格）。"we should keep" 被砍成 "we "，白白增加一轮延迟。
修法：先检查所有观测在公共前缀之后是否都是边界字符，是则直接采信。

## 三、相对 2.1 的修复清单

### 录音接收稳定性
- 新增常驻 `AudioCapture`（PCM16/16k/20ms 帧）+ `RingBuffer` 环形缓冲（默认 12s）。
  2.1 识别器每轮 `destroy→create→startListening`，250~400ms 窗口内语音直接丢失且无法补。
- `LiveMic` 改为预创建待命实例、回调里立即切换，旧实例异步销毁，重启间隙趋近 0，
  并通过 `Diagnostics.onRestart` 如实上报真实间隙。
- 显式下发识别语种（`EXTRA_LANGUAGE` / `LANGUAGE_PREFERENCE` /
  `ONLY_RETURN_LANGUAGE_PREFERENCE`）。2.1 全工程无 `EXTRA_LANGUAGE`，识别跟随系统 locale。
- `MicProbe` 改为复用同一条采集流，不再独占 `AudioRecord` 与识别器抢麦。
- 新增 `InterpreterService`（`foregroundServiceType=microphone`）+ `PARTIAL_WAKE_LOCK`，
  manifest 补 `FOREGROUND_SERVICE_MICROPHONE` / `WAKE_LOCK`，会话可活过锁屏与切后台。

### 反应速度
- `EnergyVad` 提供真静音时长，替代 2.1 的"两次识别回调时间差"（网络抖动会被当成停顿）。
  `AsrPartial.vadSilence` 标注来源，JEV 对 proxy 来源的静音打 0.45 折。
- 端点检测由 1600/1100/1200ms 收紧到 900/700/600ms，断句主责交给 VAD + JEV。
- `streamAudio` 开关：非终态也可产出 AUDIO。2.1 只有 `finalChunk` 才产 AUDIO，
  必须先等满 1.6s 静音才能听到译文，这是交替传译而非同传。
- `waitK` 真正接入门控（2.1 该字段管线零引用，设置页旋钮不接任何逻辑）。
- 只翻译增量而非每次全量重译；被新 partial 取代的旧请求直接取消（T42 实测
  5 个片段只发 1 次请求）。
- `StreamingHttpEngine` 支持 SSE 流式，首字可用；超时从 connect 2.5s + read 6s
  收到 2s + 15s(流式)。

### 输出正确性
- `OrderedEmitter` 按 seq 严格递增放行，空洞超时跳过。2.1 的 3 线程 HTTP 池
  零顺序约束，seq N+1 会先于 N 播出。
- 上下文层保证"只追加不改写"：已播出内容不会被重新播一遍或推翻。
- 目标语言不再写死。2.1 两条路径都是 `"ta" ? Tamil : Simplified Chinese`，选 en 得到中文。
- TTS 语种以配置为准，不再按字符数猜（2.1 日文含汉字会用中文嗓音读）。
- `TtsBackpressure`：队列超限 FLUSH、内容过旧 DROP，替代 2.1 的 `QUEUE_ADD` 无限排队。
- 翻译失败不再返回 `"[翻译服务不可用] " + 原文`（已确认该串在 2.2 dex 中消失），
  改为空文本 + error 标记，由门控按低置信拦下，绝不会被念出来。
- `backScore` 不再硬编码 0.72（它占 `quality()` 的 0.25 权重）；未做回译时如实给 0。
- `anyExpired` 改为 `expiredRecently(窗口)`，2.1 一次置位永不复位。
- 编排层各 Map 按 64 条窗口裁剪，修掉长会话缓慢增长。

### 前端检验层（新增）
`InputGate` 在 JEV 之前设 8 条规则，每条命中次数可见：

| 规则 | 作用 |
|---|---|
| R1 | 空内容 / 纯标点 |
| R2 | 与上次 partial 完全重复 |
| R3 | 整段改写检测（公共前缀 < 60% 判定 ASR 推翻前文） |
| R4 | 乱码比例超限 |
| R5 | 音频质量降级（电平过低 / 削波），降级但不丢内容 |
| R6 | 过期 seq |
| R7 | 稳定前缀增量提交 |
| R8 | 防抖节流 |

`Preflight` 把开播条件聚成清单，区分 BLOCK（不可开播）与 WARN（可开播但质量不保证），
覆盖权限、识别服务、识别语种是否下发、采集通道、电平、音频连续性、网络/模型、
TTS、前台服务、通知权限。

### 上下文层（新增）
`ContextStore` 负责四件事：滚动话轮窗口（条数 + 字符数双限）、术语记忆、
指代候选采集、已提交译文前缀。`PromptBuilder` 把前文与术语表真正送进翻译请求，
2.1 的提示词只有一句固定模板，不带任何上下文。

### 指标口径
2.1 的"首音延迟"记的是 `gate决策 - ASR回调`，不含端点检测的 1.6s 与 TTS 起播，
界面看到几百毫秒会误判已经够快。2.2 新增真端到端（采集 → TTS 首帧）并拆分
asr / mt / gate / tts 四段，界面优先显示端到端；旧口径保留并标 `*` 以便比对。
另新增：丢样数、识别重启次数与平均间隙、检验层拦截分布、改写次数、TTS 丢弃、乱序计数。

## 四、成品验证

```
签名            v2=true  v3=true（apksigner verify 通过）
zipalign        4 字节对齐通过
package         com.jev.stream
versionName     2.2 (code 4)
minSdk/target   24 / 35
dex 类总数      186
关键类抽检      22 / 22 全部存在
assets          6 个训练库文件完整保留
```

字节码级抽检（确认修复真的进了成品，而非只在源码）：

| 检查项 | 结果 |
|---|---|
| `android.speech.extra.LANGUAGE` 识别语种下发 | 存在 |
| `"stream":true` 流式请求 | 存在 |
| `com.jev.stream.START` 前台服务 | 存在 |
| `jev:session` wake lock | 存在 |
| `English` / `Tamil` 目标语言可达 | 存在 |
| `R7` 检验层规则 | 存在 |
| `wait-k` 门控原因串 | 存在 |
| `[DONE]` SSE 终止标记 | 存在 |
| `翻译服务不可用` 原文穿透（2.1 遗留） | 已移除 |

## 五、已知限制

1. **未做真机运行验证。** 本机无 Android 设备或模拟器（无 adb/emulator），
   所有验证止步于单元测试 + 字节码静态核对。安装后的实际表现，尤其是不同厂商
   `SpeechRecognizer` 实现对 `EXTRA_LANGUAGE` 和快速重启的兼容性，需要真机回归。
2. **离线 `trained` 引擎仍是演示级。** `assets/meta.json` 显示 7.7 万句对、训练 54 秒、
   高频词为 Tatoeba 日常例句。真实会议话术大概率仍落到 `passthrough`（置信 0.18~0.22，
   译文等于原文）。要达到可用的同传质量，必须在设置里配置联网流式引擎；
   本次已把流式链路和提示词准备好，但没有也无法替换离线模型本身。
3. **流式 ASR 未接入。** 仍使用系统 `SpeechRecognizer`。环形缓冲 + 快速重启
   把丢音窗口压到接近 0，但要彻底摆脱端点检测，需要换成真正的流式 ASR 服务
   （Google Cloud STT streaming / Azure / 讯飞实时转写等），这需要账号与网络配置。
4. **签名使用本地自建调试证书**（`build/jev.keystore`，SHA-256
   `f01871895777b9c0c0012b0ce663968846f388c936731e2d508359f592582308`）。
   与 2.1 签名不同，**无法覆盖安装，需先卸载 2.1**。正式分发请换成你自己的发布密钥。
5. **校准器需要积累才有效。** 闭环已打通（复核的通过/修改/拒绝会回灌），
   但 ECE 要在实际使用若干轮复核后才有意义，刚安装时仍显示 0。
