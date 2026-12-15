package dev.jinkra.danmaku.platform;

import dev.jinkra.danmaku.MessageParser;
import dev.jinkra.danmaku.ModConfig;
import java.util.List;

/**
 * 一个直播平台（或弹幕来源）。内置 B站 与本地桥接（抖音等）；其他模组可通过 fabric.mod.json 的
 * {@code "jinkra_danmaku:platform"} 入口注册自己的实现。
 */
public interface LivePlatform {
    /** 唯一标识，用于配置保存，如 "bilibili"。 */
    String id();
    /** 界面显示名，如 "B站"。 */
    String name();
    /** 同时连接多个平台时加在消息前的标识，如 "B站"、"抖音"。 */
    String tag();
    /** 目标输入框说明，如 "B站直播间房间号"。 */
    String targetLabel();
    String defaultTarget();
    /** 校验目标；合法返回 null，否则返回给用户看的错误说明。 */
    String validate(String target);
    LiveConnection create(Host host);

    /** 平台回调宿主：把解析好的消息交给弹幕姬统一过滤、合并和显示。可在任意线程调用。 */
    interface Host {
        /** 交付消息；tag 为空时使用平台默认标识。 */
        void deliver(LivePlatform platform, String tag, List<MessageParser.Line> lines);
        void notice(String text, int color);
        ModConfig config();
    }
}
