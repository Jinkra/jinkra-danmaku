# Jinkra弹幕姬

Minecraft **Fabric 1.20.1** 纯客户端 Mod。使用B站原生 WebSocket 协议，将直播间消息显示在原版 ChatHud；无需修改 Minecraft 服务端。

当前版本：**1.1.5**。

## 功能

- 普通弹幕、房管和主播发言、礼物、大航海、SuperChat。
- 支持匿名连接及游戏内二维码登录。登录凭据仅存内存，退出登录或关闭游戏清除。
- 房间号配置、手动连接/断开、最多5次退避重连。
- 消息过滤、礼物提示、分类开关、头衔/用户名/正文颜色和文字样式设置。
- 礼物新版 `SEND_GIFT_V2` 的 Base64 / Protobuf 解码，读取发送者名称和批次中各礼物的名称、数量。
- 事件名、字段结构及解析/入队/显示计数诊断。

## 安装

1. 安装 Minecraft 1.20.1、Fabric Loader 0.16.14 或更高版本，以及对应 1.20.1 的 Fabric API。
2. 将构建产物 `build/libs/jinkra-danmaku-1.1.5.jar` 放入客户端 `mods` 目录，移除旧版本；不要安装 `-sources.jar`。
3. 进入世界按 **J**，输入数字房间号，点击连接。快捷键可在原版按键设置中修改。
4. 如需登录，打开“B站扫码登录”，用B站手机客户端扫码确认，返回后重新连接直播间。

过滤滚动弹幕会隐藏普通弹幕、房管和主播发言，不影响付费事件。礼物输出受“礼物提示”和“礼物”分类开关共同控制。退出世界自动断开。

配置路径：游戏目录下 `config/jinkra-danmaku.json`。启动时不会自动登录或连接。

## 默认颜色

| 类型 | 头衔颜色 | 格式 |
|---|---|---|
| 普通弹幕 | 白色 | 【弹幕】用户名：内容 |
| 房管 | 绿色 | 【房管】用户名：内容 |
| 主播 | 金色 | 【主播】用户名：内容 |
| SuperChat | 整条深红色 | 【SuperChat ¥金额】用户名：内容 |
| 礼物 | 紫色 | 【礼物】用户名 赠送 礼物名 x数量个！ |
| 大航海 | 橙色 | 【大航海】用户名 开通舰长/提督/总督！ |

除 SuperChat 外，用户名默认白色、正文默认浅灰色。主播身份优先于房管身份。SuperChat 额外提示可关闭。

## 开发与构建

使用 **JDK 21** 运行 Gradle 8.14.3；产物编译为 Java 17 字节码，可供 Java 17 游戏客户端使用。

```powershell
.\gradlew.bat build
.\gradlew.bat test
.\gradlew.bat runClient
```

Linux/macOS 使用 `./gradlew`。首次构建需访问 Fabric Maven、Maven Central 和 Mojang 下载服务。Gradle 使用 `file.encoding=COMPAT` 兼容 Windows 中文项目路径；Java 源码编码为 UTF-8。

依赖：Fabric Loom 1.10.5、Yarn 1.20.1+build.10、Fabric Loader 0.16.14、Fabric API 0.92.5+1.20.1 的 base/key-binding/lifecycle 模块；Brotli decoder 0.1.2、ZXing core 3.5.3、Protobuf Java 3.25.8 嵌套打包。Gson 随游戏提供，WebSocket 使用 JDK API，JUnit 5.11.4 仅用于测试。

## 代码结构

```text
src/main/java/dev/jinkra/danmaku/
  JinkraClient.java          客户端入口、消息队列和ChatHud输出
  ConfigScreen.java         房间与连接设置
  LoginScreen.java          本地生成的扫码登录界面
  StyleScreen.java          分类和样式配置
  ModConfig.java            配置读写
  MessageParser.java        消息分类与文本解析
  GiftDiagnostics.java      有界事件诊断
  net/
    BilibiliConnection.java 官方API、认证、心跳、断线重连
    BilibiliAccount.java    官方扫码登录和内存凭据
    PacketCodec.java        包头、批量包、zlib/Brotli解压
    GiftV2Decoder.java      新版礼物Protobuf解码
    WbiSigner.java          WBI签名
src/main/resources/fabric.mod.json
src/test/java/dev/jinkra/danmaku/
tools/LiveProbe.java         手动网络诊断工具
```

所有消息均通过 `client.inGameHud.getChatHud().addMessage(...)` 添加到本地聊天框，不向 Minecraft 服务端发送聊天消息。

## 协议与验证边界

- 运行时只访问B站官方 HTTPS / WSS 服务，不依赖第三方代理或网页爬虫。
- op=7 认证、op=8 认证响应、op=2 每25秒心跳、op=3 心跳响应、op=5 事件。
- 支持 WebSocket 分片、同帧多包和 zlib/Brotli 压缩；限制数据大小与解压量。
- 后台处理网络，游戏线程显示聊天。消息队列512条，每 tick 默认输出10条，可设置1至30条；溢出时报告跳过数量。
- 当前支持标准事件及部分别名/字段兜底，尚未实现跨事件去重。连击汇总、通知和事件别名可能导致重复显示。
- 构建和本地回归测试通过不等于所有直播场景均已实测。1.1.4 针对日志中确认的 `SEND_GIFT_V2` 增加解码，实际直播输出仍需验证。
- 匿名状态可能出现昵称脱敏、UID隐藏、限流或拒绝连接。客户端无法恢复B站未下发的数据；扫码登录也不保证所有事件均可获取。
- 事件诊断不记录消息内容或凭据；Minecraft 自身可能将已经显示的聊天内容写入日志。日志、本地配置和构建缓存不提交到仓库。

## 第三方来源与许可证

协议实现参考 `xfgryujk/blivedm`，保留 MIT 声明于 [BLIVEDM-LICENSE.txt](BLIVEDM-LICENSE.txt)。嵌套打包的依赖：Brotli decoder（MIT）、ZXing core（Apache-2.0）、Protobuf Java（BSD-3-Clause）。项目自有代码尚未指定开源许可证；第三方许可证仅覆盖各自对应部分。
