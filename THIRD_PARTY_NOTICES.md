# 第三方来源

`SEND_GIFT_V2` 字段编号参考 xfgryujk/blivedm PR #86 的 `SendGiftBroadcast`、`SendGiftV2GiftItem`（MIT）：https://github.com/xfgryujk/blivedm/pull/86 。Java 解码器仅读取发送者名称、礼物列表名称和数量，使用 `com.google.protobuf:protobuf-java:3.25.8`（BSD-3-Clause，嵌套打包）。

WBI 签名算法及协议交互参考 xfgryujk/blivedm 的 `blivedm/clients/web.py`（dev 分支）。本项目将签名逻辑改写为 Java，保留其 MIT 许可证于 `BLIVEDM-LICENSE.txt`。

- 源码：https://github.com/xfgryujk/blivedm
- 补充协议交叉核对：https://github.com/xfgryujk/blivechat （未复制其代码）
- 同类 Fabric 项目调研：https://github.com/Mouse0w0/mouse-danmu （未复制其代码或引入依赖）
- Brotli Java decoder：`org.brotli:dec:0.1.2`，MIT，作为嵌套依赖打包。
- ZXing core：`com.google.zxing:core:3.5.3`，Apache-2.0，嵌套打包，仅本地生成二维码。
- 二维码登录协议核对：`BACNext/bilibili-API-collect-backup/docs/login/login_action/QR.md`（仅参考协议字段，未复制代码）。
- Fabric API、Fabric Loader、Minecraft/Yarn 按各自许可证提供；本项目不分发 Minecraft 游戏文件。

运行时只连接B站官方 HTTPS / WSS 服务，不依赖上述 GitHub 项目提供的服务。
