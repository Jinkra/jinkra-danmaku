package dev.jinkra.danmaku.platform;

import dev.jinkra.danmaku.JinkraClient;
import dev.jinkra.danmaku.net.BilibiliConnection;

/** B站：官方 WebSocket 协议，事件经 {@link JinkraClient#accept} 解析（含诊断、打码提示）。 */
public final class BilibiliPlatform implements LivePlatform {
    public static final String ID = "bilibili";
    private final JinkraClient mod;
    public BilibiliPlatform(JinkraClient mod) { this.mod = mod; }
    @Override public String id() { return ID; }
    @Override public String name() { return "B站"; }
    @Override public String tag() { return "B站"; }
    @Override public String targetLabel() { return "B站直播间房间号"; }
    @Override public String defaultTarget() { return ""; }
    @Override public String validate(String target) { return target.matches("[1-9][0-9]{0,17}") ? null : "请输入有效的正整数房间号"; }
    @Override public LiveConnection create(Host host) {
        BilibiliConnection connection = new BilibiliConnection(mod::accept, host::notice);
        connection.configure(mod.account::credentials, () -> host.config().autoReconnect);
        return connection;
    }
}
