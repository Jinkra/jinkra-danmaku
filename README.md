# Jinkra弹幕姬

把直播间的弹幕、礼物、SuperChat 等消息实时显示在 Minecraft 聊天框里的 **Fabric 纯客户端模组**。主播边玩边看弹幕，不用切出游戏，也不需要服务端安装任何东西。

- 支持 **Minecraft 1.20.1** 和 **1.21 – 1.21.1**
- **B站**：内置，官方协议直连，可匿名或扫码登录
- **抖音**（以及快手、虎牙等）：通过本机弹幕抓取工具的“本地桥接”接入，可与 B站同时连接
- 其他模组可以注册自己的直播平台

当前版本：**1.3.0**

![B站与抖音同时连接](docs/images/chat-multi-platform.jpg)

## 目录

- [功能](#功能)
- [快速开始](#快速开始)
- [设置说明](#设置说明)
- [抖音与其他平台（本地桥接）](#抖音与其他平台本地桥接)
- [给模组开发者：扩展直播平台](#给模组开发者扩展直播平台)
- [开发与构建](#开发与构建)
- [隐私、安全与已知限制](#隐私安全与已知限制)
- [许可证与第三方声明](#许可证与第三方声明)

## 功能

**消息显示**
- 10 类消息：普通弹幕、房管、主播、SuperChat、礼物、大航海、进场、关注/分享、点赞、开播/下播，每类可单独开关、设置颜色和粗体/斜体/下划线。
- 粉丝勋章显示为 `[勋章名|等级]`，颜色过暗时自动提亮；表情包弹幕标注为 `[表情]`。
- 开播/下播只在状态变化时提示一次。

**礼物合并**
- 同一用户的同一礼物在合并窗口内（默认 3 秒，可选 关/2/3/5/10 秒）合并成一条，例如“赠送 小花花 x5个”。
- B站同一份礼物常被多种事件重复下发（`SEND_GIFT` / `SEND_GIFT_V2` / `COMBO_SEND`），会自动去重，不会重复计数；抖音连击按累计值合并。

**多平台**
- 配置界面的“平台”按钮在 B站、本地桥接和其他模组注册的平台之间切换，每个平台的房间号/地址分开保存。
- 可同时连接多个平台；同时连接时每条消息前显示来源，如 `[B站]`、`[抖音]`。只连 B站时显示保持原样。

**B站账号**
- 默认匿名连接。匿名时 B站会把部分用户名打码（显示为 `*`），会提示一次可扫码登录。
- 游戏内扫码登录，凭据默认只保存在内存中。
- 可选“记住登录”（仅 Windows，使用系统 DPAPI 加密），启动时向 B站核验，失效或退出登录时自动删除。

**其他**
- 断线自动重连（B站最多 5 次退避重试，连上后重新计数；本地桥接每 3–30 秒重试）。
- 界面适配小窗口（GUI 高度 240）；安装 [Mod Menu](https://modrinth.com/mod/modmenu) 时可从模组列表打开设置。

| 只连 B站 | 抖音（本地桥接） |
|---|---|
| ![B站消息](docs/images/chat-bilibili.jpg) | ![抖音消息](docs/images/chat-douyin.jpg) |

## 快速开始

### 安装

1. 安装 [Fabric Loader](https://fabricmc.net/use/) **0.16.14** 或更高版本，以及 [Fabric API](https://modrinth.com/mod/fabric-api)：
   - 1.20.1 需要 Fabric API **0.92.5** 或更高
   - 1.21 – 1.21.1 需要 Fabric API **0.102.0** 或更高
2. 下载与游戏版本对应的 `jinkra-danmaku-1.3.0+mc<版本>.jar`，放入 `.minecraft/mods`。
   - 不要放 `-sources.jar`；升级时删除旧版本 jar。
3. （可选）安装 Mod Menu，可以从模组列表打开设置。

### 连接 B站直播间

1. 进入任意世界（单人或服务器均可），按 **J** 打开设置（可在原版“按键设置”中修改）。
2. 确认“平台：B站”，输入直播间**数字房间号**，点“连接 / 重连”。
3. 状态显示“已连接”后，弹幕会出现在聊天框。
4. 想看到完整用户名：点“B站扫码登录”，用 B站手机客户端扫码确认，返回后重新连接。

> 退出世界会自动断开；未进入世界时不能连接（聊天框不可见）。游戏启动时不会自动连接。

### 连接抖音

见 [抖音与其他平台（本地桥接）](#抖音与其他平台本地桥接)。

## 设置说明

![设置界面](docs/images/config.jpg)

**主界面（按 J）**

| 选项 | 说明 |
|---|---|
| 平台 | 在 B站 / 本地桥接（抖音等）/ 扩展平台之间切换 |
| 连接 / 重连、断开连接 | 只作用于当前选中的平台 |
| 过滤滚动弹幕 | 隐藏普通弹幕、房管和主播发言，不影响礼物、SuperChat 等付费消息 |
| 礼物提示 | 礼物消息总开关（与“礼物”分类开关同时生效） |
| 消息与文字样式 | 打开样式设置 |
| B站扫码登录 | 扫码登录、退出登录、记住登录 |

**消息与文字样式**

![样式界面](docs/images/style.jpg)

用左右箭头切换分类，可设置该类的开关、头衔色、用户名色、正文色（`#RRGGBB`，填完点“应用颜色”）、粗体/斜体/下划线。还有以下全局选项：

| 选项 | 说明 |
|---|---|
| SC提示 | SuperChat 到来时额外提示一行 |
| 每tick | 每个游戏刻最多输出几条消息（1–30，默认 10），弹幕很多时防止刷屏卡顿 |
| 自动重连 | 断线后是否自动重连 |
| 粉丝勋章 | 是否显示 `[勋章名|等级]` |
| 礼物连击合并 | 合并窗口：关 / 2 / 3 / 5 / 10 秒 |
| 发送聊天预览 | 在聊天框显示一条当前分类的样例 |

**默认样式**

| 分类 | 头衔颜色 | 示例 |
|---|---|---|
| 普通弹幕 | 白色 | 【弹幕】[勋章\|等级] 用户名：内容 |
| 房管 | 绿色 | 【房管】用户名：内容 |
| 主播 | 金色 | 【主播】用户名：内容 |
| SuperChat | 整条深红色 | 【SuperChat ¥30】用户名：内容 |
| 礼物 | 紫色 | 【礼物】用户名 赠送 礼物名 x数量个！ |
| 大航海 | 橙色 | 【大航海】用户名 开通舰长！ |
| 进场（默认关） | 灰色 | 【进场】[勋章\|等级] 用户名 进入直播间 |
| 关注/分享 | 青色 | 【关注】用户名 关注了主播 |
| 点赞（默认关） | 粉色 | 【点赞】用户名 为主播点赞了 |
| 开播/下播 | 黄色 | 【直播】直播间开播了！ |

用户名默认白色，正文默认浅灰色。进场和点赞在热门直播间非常频繁，默认关闭。

**配置文件**

- `config/jinkra-danmaku.json`：全部设置（旧版本配置会自动迁移）。
- `config/jinkra-danmaku-login.bin`：仅在开启“记住登录”后存在，已加密，只能被当前 Windows 用户解密。

## 抖音与其他平台（本地桥接）

抖音网页版直播的连接签名由抖音前端的混淆脚本实时计算，而且经常变化。为了保持模组稳定、不内置第三方专有代码，弹幕姬**不直接连接抖音**，而是接收**你在本机运行的弹幕抓取工具**推送的消息。弹幕姬只接收、不发送任何数据，也不访问抖音服务器。

### 使用步骤

1. 在电脑上运行一个抖音弹幕抓取工具，例如 [BarrageGrab](https://gitee.com/DonkeySmall/BarrageGrab)（第三方项目，AGPL-3.0；按它的说明安装证书，再打开直播间网页或直播伴侣）。它默认在 `ws://127.0.0.1:8888` 推送。
2. 进入世界按 **J**，点“平台”切换到 **本地桥接（抖音等）**，确认地址后点“连接 / 重连”。
3. 抓取工具还没启动也没关系：弹幕姬会每隔 3–30 秒自动重试，工具启动后自动连上（可在样式设置中关闭自动重连）。

可以同时连接 B站和抖音，消息前会显示 `[B站]` / `[抖音]`。

### 支持的推送格式

字段名不区分大小写；无法识别的消息会被忽略。

**BarrageGrab 格式**

```json
{"Type": 3, "Data": {"User": {"NickName": "昵称", "FansClub": {"ClubName": "粉丝团", "Level": 3}}, "Content": "弹幕内容"}}
```

| Type | 含义 | 用到的字段 |
|---|---|---|
| 1 | 进场 | `User` |
| 2 | 关注 | `User` |
| 3 | 弹幕 | `User`、`Content` |
| 4 | 点赞 | `User`、`Count` |
| 5 | 礼物 | `User`、`GiftName`、`GiftCount`、`RepeatCount`（连击累计次数） |
| 6 | 分享 | `User` |
| 8 | 直播状态 | `Content`（如“直播已结束”） |
| 9 | 粉丝团 | `Content` |
| 7、10 | 统计类 | 忽略 |

`User.FansClub` 显示为粉丝勋章。`Data` 被再次编码成 JSON 字符串时也能识别。

**通用格式**：方便其他抓取工具或自写脚本接入快手、虎牙等平台。

```json
{"platform": "douyin", "type": "danmaku", "user": "昵称", "content": "内容", "medal": {"name": "粉丝团", "level": 3, "color": "#FE2C55"}}
{"platform": "kuaishou", "type": "gift", "user": "昵称", "gift": "棒棒糖", "count": 3, "total": false}
```

- `type`：`danmaku` / `superchat` / `gift` / `guard` / `enter` / `follow` / `share` / `like` / `live`
- `platform`：决定来源标识。`douyin`→抖音、`kuaishou`→快手、`huya`→虎牙、`douyu`→斗鱼、`bilibili`→B站、`tiktok`、`youtube`、`twitch`；其他值原样显示（最长 8 字）。
- 礼物：`count` 为数量；`total: true` 表示 `count` 是连击累计值（会取最大值合并），否则按增量相加。
- 勋章：`color` 可以是数字或 `"#RRGGBB"`，可省略。

桥接消息同样经过过滤、分类开关、样式、礼物合并和 `§` 格式码清理；用户名最长 32 字，单条消息上限 256 KB，二进制帧忽略。抓取工具的稳定性与合规性由该工具及其使用者负责。

## 给模组开发者：扩展直播平台

其他 Fabric 模组可以把新的直播平台接入弹幕姬，复用它的消息队列、过滤、样式、礼物合并、来源标识和设置界面。

1. 实现 `dev.jinkra.danmaku.platform.LivePlatform`：

```java
public final class MyPlatform implements LivePlatform {
    @Override public String id() { return "myplatform"; }        // 仅 a-z0-9_.-，最长 32
    @Override public String name() { return "我的平台"; }          // 平台按钮上的名称
    @Override public String tag() { return "我的"; }              // 消息前的来源标识
    @Override public String targetLabel() { return "频道号"; }
    @Override public String defaultTarget() { return ""; }
    @Override public String validate(String target) { return target.isBlank() ? "请输入频道号" : null; }
    @Override public LiveConnection create(Host host) { return new MyConnection(this, host); }
}
```

2. 在 `LiveConnection` 中实现连接、断开、`status()`（已连接时返回 `"已连接"`，未连接时以 `"断开"` 开头）和 `diagnostics()`。收到消息后在任意线程调用：

```java
host.deliver(platform, null, List.of(
    MessageParser.Line.of(MessageParser.DANMAKU, "【弹幕】", null, MessageParser.clean(user), "：" + MessageParser.clean(text), null)));
```

3. 在你的 `fabric.mod.json` 中注册：

```json
"entrypoints": { "jinkra_danmaku:platform": ["com.example.MyPlatform"] }
```

注册后平台会出现在设置界面的“平台”切换中。

**容错**：平台按模组逐个加载。标识不合法、名称或标识为空、与已有平台重复、构造或创建连接时抛异常的平台会被跳过并写入日志，不影响其他平台。名称和标识会清理 `§` 并截断；连接方法的异常和空返回值被隔离；`deliver` 交来的行如果分类越界、字段为空或含 `§` 会被丢弃。

## 开发与构建

需要 **JDK 21** 运行 Gradle（8.14.3）。公共代码在根目录 `src/`；每个 Minecraft 版本是 `versions/<版本>/` 下的子项目，只放版本差异代码（如 `compat/BaseScreen`）。1.20.1 产物为 Java 17 字节码，1.21.1 为 Java 21。

```bash
./gradlew build                                   # 构建全部版本并运行单元测试
./gradlew :1.20.1:runClient                       # 启动指定版本的开发客户端
./gradlew :1.21.1:runTestClient -Djinkra.test.room=房间号
```

Windows 使用 `.\gradlew.bat`。产物在 `versions/<版本>/build/libs/`。

**测试**
- 单元测试（`src/test`）：消息解析、礼物合并、Protobuf 解码、桥接格式、扩展平台容错、配置迁移、凭据存储等，每个版本子项目都会运行。
- 游戏内自动化测试（`runTestClient`，加载 `src/testmod`，不进入发布 jar）：自动创建世界，注入模拟的 B站事件、模拟抓取工具推送和测试扩展平台，逐条校验聊天框内容；对各界面截图；可选连接真实 B站直播间并与桥接同时连接；最后自动退出。结果写入 `versions/<版本>/run-test/autotest-result.txt`，截图在同目录 `screenshots/`。
- GitHub Actions（`.github/workflows/build.yml`）在推送 `main` 和 PR 时构建并测试全部版本。

**依赖**：Fabric Loom 1.10.5、Fabric Loader 0.16.14；1.20.1 使用 Yarn 1.20.1+build.10、Fabric API 0.92.5、Mod Menu 7.2.2（仅编译期）；1.21.1 使用 Yarn 1.21.1+build.3、Fabric API 0.116.18、Mod Menu 11.0.3（仅编译期）。Brotli decoder 0.1.2、ZXing core 3.5.3、Protobuf Java 3.25.8 打包进 jar；Gson、JNA 由游戏提供；WebSocket 使用 JDK 自带 API；JUnit 5 仅用于测试。

**代码结构**

```text
src/main/java/dev/jinkra/danmaku/
  JinkraClient.java          入口；平台注册、消息路由、队列、礼物合并、聊天框输出
  MessageParser.java         B站消息解析、消息行与样式数据
  BridgeParser.java          本地桥接 JSON 解析（BarrageGrab / 通用格式）
  GiftAggregator.java        礼物连击合并与去重
  GiftDiagnostics.java       事件诊断（不记录消息内容）
  ModConfig.java             配置读写与旧版迁移
  ConfigScreen.java          主设置界面
  StyleScreen.java           消息与文字样式
  LoginScreen.java           B站扫码登录
  ModMenuIntegration.java    Mod Menu 入口
  platform/
    LivePlatform.java        直播平台扩展接口
    LiveConnection.java      平台连接接口
    SafePlatform.java        扩展平台容错包装
    BilibiliPlatform.java    B站平台
    BridgePlatform.java      本地桥接平台
  net/
    BilibiliConnection.java  B站官方 API、认证、心跳、重连
    BilibiliAccount.java     扫码登录与登录状态
    CredentialStore.java     记住登录（Windows DPAPI）
    BridgeConnection.java    本地桥接 WebSocket 客户端（只读、自动重试）
    PacketCodec.java         B站数据包与 zlib/Brotli 解压
    GiftV2Decoder.java       礼物 Protobuf 解码
    InteractV2Decoder.java   进场/关注/分享 Protobuf 解码
    WbiSigner.java           WBI 签名
src/test/                    单元测试
src/testmod/                 游戏内自动化测试模组（仅开发）
versions/<版本>/             各 Minecraft 版本子项目
tools/LiveProbe.java         手动网络诊断工具
```

## 隐私、安全与已知限制

- **只显示在本地**：所有消息通过 `ChatHud.addMessage` 加到自己的聊天框，不会向 Minecraft 服务器发送聊天，其他玩家看不到。
- **网络访问**：B站连接只访问 B站官方 HTTPS / WSS 服务，只发送认证和心跳，从不发送弹幕。本地桥接只连接你填写的地址（默认本机），只接收不发送。
- **凭据**：B站登录凭据默认只在内存中；开启“记住登录”后才会用 DPAPI 加密保存到本地。诊断日志不记录消息内容和凭据（Minecraft 自身可能把已显示的聊天写进游戏日志）。
- **格式安全**：所有来源的文字都会清理控制字符和 `§` 格式码，防止伪造聊天格式；数据大小和解压量有上限。
- **已知限制**：
  - 匿名连接时 B站可能隐藏昵称、限流或拒绝连接；扫码登录也不保证能拿到所有事件。
  - 匿名时不同用户打码后的名字可能相同（如都是 `张**`），在合并窗口内送同一种礼物会被合并成一条。
  - 抖音依赖第三方抓取工具，工具失效时需要更新该工具；“记住登录”仅支持 Windows。
  - 新版或冷门事件格式可能尚未覆盖，未识别的事件会被安全忽略。

## 许可证与第三方声明

- B站协议实现参考 [xfgryujk/blivedm](https://github.com/xfgryujk/blivedm)，其 MIT 声明保留在 [BLIVEDM-LICENSE.txt](BLIVEDM-LICENSE.txt)。
- 打包进 jar 的依赖：Brotli decoder（MIT）、ZXing core（Apache-2.0）、Protobuf Java（BSD-3-Clause）；清单随 jar 附在 `META-INF/jinkra-danmaku-THIRD-PARTY.txt`。
- 本项目自有代码**尚未指定开源许可证**；第三方许可证仅覆盖各自对应的部分。
