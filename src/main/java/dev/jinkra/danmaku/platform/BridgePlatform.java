package dev.jinkra.danmaku.platform;

import dev.jinkra.danmaku.net.BridgeConnection;
import java.net.URI;

/**
 * 本地桥接：连接本机（或局域网）弹幕抓取工具提供的 WebSocket JSON 推送。
 * 兼容 BarrageGrab 格式（抖音），也接受本模组定义的通用格式（见 BridgeParser）。
 * 模组本身不处理任何平台签名，签名/抓包由用户自行运行的工具负责。
 */
public final class BridgePlatform implements LivePlatform {
    public static final String ID = "bridge";
    @Override public String id() { return ID; }
    @Override public String name() { return "本地桥接（抖音等）"; }
    @Override public String tag() { return "抖音"; }
    @Override public String targetLabel() { return "桥接地址（抓取工具的 WebSocket）"; }
    @Override public String defaultTarget() { return "ws://127.0.0.1:8888"; }
    @Override public String validate(String target) {
        try {
            URI uri = URI.create(target.trim());
            if (!"ws".equals(uri.getScheme()) && !"wss".equals(uri.getScheme())) return "地址需以 ws:// 或 wss:// 开头";
            if (uri.getHost() == null || uri.getHost().isBlank()) return "地址缺少主机名，例如 ws://127.0.0.1:8888";
            if (uri.getUserInfo() != null) return "地址不能包含用户名或密码";
            return null;
        } catch (IllegalArgumentException e) { return "地址格式无效，例如 ws://127.0.0.1:8888"; }
    }
    @Override public LiveConnection create(Host host) { return new BridgeConnection(this, host); }
}
