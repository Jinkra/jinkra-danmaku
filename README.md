# Jinkra弹幕姬

Minecraft **Fabric 1.20.1 / 1.21–1.21.1** 纯客户端 Mod。将直播间消息显示在原版 ChatHud；无需修改 Minecraft 服务端。

- **B站**：内置，使用B站原生 WebSocket 协议直连。
- **抖音等其他平台**：通过“本地桥接”接收本机弹幕抓取工具推送的 JSON（见下文），可与B站同时连接。
- 其他模组可注册自己的直播平台（见“扩展直播平台”）。

当前版本：**1.3.0**。

## 功能

- 普通弹幕、房管和主播发言、礼物、大航海、SuperChat；进场、关注/分享、点赞、开播/下播（共10类，均可单独开关和设置样式）。
- 粉丝勋章显示（`[勋章名|等级]`，使用勋章颜色，可关闭）；表情包弹幕标注为 `[表情]`。
- 礼物连击合并：同一用户同一礼物在窗口内（默认3秒，可设0/2/3/5/10秒）合并为一条；`SEND_GIFT`、`SEND_GIFT_V2`、`COMBO_SEND` 重复下发同一份礼物时按来源分别累计、取最大值，不重复计数。
- 开播/下播事件只在状态变化时提示；匿名连接遇到打码用户名时提示一次可扫码登录。
- 支持匿名连接及游戏内二维码登录。默认凭据仅存内存；可选“记住登录”（仅 Windows，使用系统 DPAPI 加密，密文绑定当前 Windows 用户），启动时自动向B站核验，失效自动清除，退出登录即删除。
- 房间号配置、手动连接/断开、最多5次退避重连（每次连接成功后重新计数）。
- 消息过滤、礼物提示、分类开关、头衔/用户名/正文颜色和文字样式设置；界面适配小窗口（GUI 高度 240）。
- 安装 Mod Menu 时可从模组列表打开配置。
- 礼物 `SEND_GIFT_V2`、互动 `INTERACT_WORD_V2` 的 Protobuf 解码（字段编号经真实直播数据核对）。
- 事件名、字段结构及解析/入队/显示计数诊断。
- 多平台：配置界面“平台”按钮切换B站 / 本地桥接，可同时连接多个平台；同时连接时每条消息前显示来源（如 `[抖音]`、`[B站]`）。

## 安装

1. 安装对应版本的 Minecraft、Fabric Loader 0.16.14 或更高版本，以及 Fabric API（1.20.1 需 ≥0.92.5；1.21.x 需 ≥0.102.0）。
2. 将对应版本的 `jinkra-danmaku-1.3.0+mc<版本>.jar`（位于 `versions/<版本>/build/libs/`）放入客户端 `mods` 目录，移除旧版本；不要安装 `-sources.jar`。
3. 进入世界按 **J**，输入数字房间号，点击连接。快捷键可在原版按键设置中修改。
4. 如需登录，打开“B站扫码登录”，用B站手机客户端扫码确认，返回后重新连接直播间。

过滤滚动弹幕会隐藏普通弹幕、房管和主播发言，不影响付费事件。礼物输出受“礼物提示”和“礼物”分类开关共同控制。进场和点赞在热门直播间极其频繁，默认关闭。退出世界自动断开；未进入世界时不能连接。

配置路径：游戏目录下 `config/jinkra-danmaku.json`；开启“记住登录”后另有 `config/jinkra-danmaku-login.bin`（加密）。启动时不会自动连接。

## 默认颜色

| 类型 | 头衔颜色 | 格式 |
|---|---|---|
| 普通弹幕 | 白色 | 【弹幕】[勋章|等级] 用户名：内容 |
| 房管 | 绿色 | 【房管】用户名：内容 |
| 主播 | 金色 | 【主播】用户名：内容 |
| SuperChat | 整条深红色 | 【SuperChat ¥金额】用户名：内容 |
| 礼物 | 紫色 | 【礼物】用户名 赠送 礼物名 x数量个！ |
| 大航海 | 橙色 | 【大航海】用户名 开通舰长/提督/总督！ |
| 进场（默认关） | 灰色 | 【进场】[勋章|等级] 用户名 进入直播间 |
| 关注/分享 | 青色 | 【关注】用户名 关注了主播 / 【分享】用户名 分享了直播间 |
| 点赞（默认关） | 粉色 | 【点赞】用户名 为主播点赞了 |
| 开播/下播 | 黄色 | 【直播】直播间开播了！ / 主播已下播 |

除 SuperChat 外，用户名默认白色、正文默认浅灰色。主播身份优先于房管身份。SuperChat 额外提示可关闭。

## 开发与构建

使用 **JDK 21** 运行 Gradle 8.14.3。公共代码在根目录 `src/`，每个 Minecraft 版本是 `versions/<版本>/` 下的子项目，只放版本差异代码（如 `compat/BaseScreen`）。1.20.1 产物为 Java 17 字节码，1.21.1 为 Java 21。

```powershell
.\gradlew.bat build                          # 构建并测试全部版本
.\gradlew.bat :1.20.1:runClient              # 运行指定版本的开发客户端
.\gradlew.bat :1.21.1:runTestClient "-Djinkra.test.room=房间号"
```

`runTestClient` 会加载开发专用的自动化测试模组（`src/testmod`，不进入发布 jar）：自动建世界、注入模拟直播事件并校验聊天框、对各界面截图、可选连接真实直播间，结果写入 `versions/<版本>/run-test/autotest-result.txt`，截图在同目录 `screenshots/`。

Linux/macOS 使用 `./gradlew`。首次构建需访问 Fabric Maven、TerraformersMC Maven、Maven Central 和 Mojang 下载服务。Gradle 使用 `file.encoding=COMPAT` 兼容 Windows 中文项目路径；Java 源码编码为 UTF-8。GitHub Actions（`.github/workflows/build.yml`）在每次推送时构建并测试全部版本。

依赖：Fabric Loom 1.10.5、Fabric Loader 0.16.14；1.20.1 使用 Yarn 1.20.1+build.10、Fabric API 0.92.5、Mod Menu 7.2.2（仅编译期）；1.21.1 使用 Yarn 1.21.1+build.3、Fabric API 0.116.18、Mod Menu 11.0.3（仅编译期）。Brotli decoder 0.1.2、ZXing core 3.5.3、Protobuf Java 3.25.8 嵌套打包。Gson、JNA 随游戏提供，WebSocket 使用 JDK API，JUnit 5.11.4 仅用于测试。

## 抖音（本地桥接）

抖音网页版直播连接需要由抖音前端混淆 JS 实时计算的签名，且频繁变化。为了稳定、不内置第三方专有代码，本模组不直接连接抖音，而是连接**你在本机运行的弹幕抓取工具**提供的 WebSocket 推送，模组只接收、不发送任何数据。

1. 在电脑上运行一个抖音弹幕抓取工具，例如 [BarrageGrab](https://gitee.com/DonkeySmall/BarrageGrab)（AGPL-3.0，第三方项目，按其说明安装证书并打开直播间网页或直播伴侣）。它默认在 `ws://127.0.0.1:8888` 推送。
2. 进入世界按 **J**，点击“平台”切换到“本地桥接（抖音等）”，确认地址后点“连接 / 重连”。
3. 抓取工具未启动时会每隔 3–30 秒自动重试（受“自动重连”开关控制）。

支持的推送格式（字段名不区分大小写）：

- **BarrageGrab 格式**：`{"Type":3,"Data":{"User":{"NickName":"…","FansClub":{"ClubName":"…","Level":3}},"Content":"…"}}`。Type：1 进场、2 关注、3 弹幕、4 点赞（`Count`）、5 礼物（`GiftName`、`GiftCount`、`RepeatCount`）、6 分享、8 直播状态、9 粉丝团；7/10 统计类忽略。连击礼物的 `RepeatCount` 按累计值合并，不会重复计数。`Data` 为 JSON 字符串时也能识别。
- **通用格式**（方便其他抓取工具或自写脚本接入快手、虎牙等）：

  ```json
  {"platform":"douyin","type":"danmaku","user":"昵称","content":"内容","medal":{"name":"粉丝团","level":3}}
  {"platform":"kuaishou","type":"gift","user":"昵称","gift":"棒棒糖","count":3,"total":false}
  ```

  勋章 `color` 可为数字或 `"#RRGGBB"`。`type`：danmaku / superchat / gift / guard / enter / follow / share / like / live。`platform` 决定来源标识（douyin→抖音、kuaishou→快手、huya→虎牙、douyu→斗鱼……，其他值原样显示）。礼物的 `total=true` 表示 `count` 是连击累计值。

桥接消息同样经过过滤、分类开关、样式、礼物合并和 `§` 格式码清理。单条消息上限 256 KB，二进制帧忽略。抓取工具的稳定性和合规性由该工具及其使用者负责。

## 扩展直播平台

其他 Fabric 模组可以实现 `dev.jinkra.danmaku.platform.LivePlatform` 并在自己的 `fabric.mod.json` 中注册：

```json
"entrypoints": { "jinkra_danmaku:platform": ["com.example.MyPlatform"] }
```

平台需提供 id、显示名、目标校验和 `LiveConnection`（连接/断开/状态/诊断），把解析好的 `MessageParser.Line` 交给 `Host.deliver(...)`；队列、过滤、礼物合并、来源标识和显示由弹幕姬统一处理。注册的平台会出现在配置界面的“平台”切换中。

容错：扩展平台按模组逐个加载，标识不合法（仅限 `a-z0-9_.-`，最长32）、名称/标识为空、与已有平台重复、构造或创建连接抛异常的平台会被跳过并写入日志，不影响其他平台；名称和标识会清理 `§` 格式码并截断；连接方法的异常和空返回值被隔离；`deliver` 交来的行中分类越界、字段为空或含 `§` 的会被丢弃（请用 `MessageParser.Line.of(...)` 和 `MessageParser.clean(...)` 构造）。

## 代码结构

```text
src/main/java/dev/jinkra/danmaku/
  JinkraClient.java          客户端入口、消息队列、礼物合并和ChatHud输出
  GiftAggregator.java       礼物连击合并与跨事件去重
  ModMenuIntegration.java   Mod Menu 配置入口
  ConfigScreen.java         房间与连接设置
  LoginScreen.java          本地生成的扫码登录界面
  StyleScreen.java          分类和样式配置
  ModConfig.java            配置读写
  MessageParser.java        消息分类与文本解析
  GiftDiagnostics.java      有界事件诊断
  BridgeParser.java         本地桥接 JSON 解析（BarrageGrab / 通用格式）
  platform/
    LivePlatform.java       直播平台扩展接口
    LiveConnection.java     平台连接接口
    BilibiliPlatform.java   B站平台
    BridgePlatform.java     本地桥接平台（抖音等）
  net/
    BridgeConnection.java   本地桥接 WebSocket 客户端（只读、自动重试）
    BilibiliConnection.java 官方API、认证、心跳、断线重连
    BilibiliAccount.java    官方扫码登录和内存凭据
    PacketCodec.java        包头、批量包、zlib/Brotli解压
    GiftV2Decoder.java      新版礼物Protobuf解码
    InteractV2Decoder.java  进场/关注/分享Protobuf解码
    CredentialStore.java    可选的登录凭据加密保存（Windows DPAPI）
    WbiSigner.java          WBI签名
src/main/resources/fabric.mod.json
src/test/java/dev/jinkra/danmaku/   单元测试（每个版本子项目都会运行）
src/testmod/                         开发专用的游戏内自动化测试模组
versions/<版本>/                     各 Minecraft 版本子项目及版本差异代码
tools/LiveProbe.java         手动网络诊断工具
```

所有消息均通过 `client.inGameHud.getChatHud().addMessage(...)` 添加到本地聊天框，不向 Minecraft 服务端发送聊天消息。

## 协议与验证边界

- B站连接只访问B站官方 HTTPS / WSS 服务，不依赖第三方代理或网页爬虫。本地桥接只连接用户填写的地址（默认本机），不访问抖音服务器。
- op=7 认证、op=8 认证响应、op=2 每25秒心跳、op=3 心跳响应、op=5 事件。
- 支持 WebSocket 分片、同帧多包和 zlib/Brotli 压缩；限制数据大小与解压量。
- 后台处理网络，游戏线程显示聊天。消息队列512条，每 tick 默认输出10条，可设置1至30条；溢出时报告跳过数量。
- 当前支持标准事件及部分别名/字段兜底。礼物按“用户+礼物”在合并窗口内跨事件去重；匿名时不同用户的打码名可能相同，可能被合并。通知类（NOTICE_MSG）礼物广播不参与合并。
- 构建和本地回归测试通过不等于所有直播场景均已实测。1.1.4 针对日志中确认的 `SEND_GIFT_V2` 增加解码，实际直播输出仍需验证。
- 匿名状态可能出现昵称脱敏、UID隐藏、限流或拒绝连接。客户端无法恢复B站未下发的数据；扫码登录也不保证所有事件均可获取。
- 事件诊断不记录消息内容或凭据；Minecraft 自身可能将已经显示的聊天内容写入日志。日志、本地配置和构建缓存不提交到仓库。

## 第三方来源与许可证

协议实现参考 `xfgryujk/blivedm`，保留 MIT 声明于 [BLIVEDM-LICENSE.txt](BLIVEDM-LICENSE.txt)。嵌套打包的依赖：Brotli decoder（MIT）、ZXing core（Apache-2.0）、Protobuf Java（BSD-3-Clause），清单随 jar 附在 `META-INF/jinkra-danmaku-THIRD-PARTY.txt`。项目自有代码尚未指定开源许可证；第三方许可证仅覆盖各自对应部分。
