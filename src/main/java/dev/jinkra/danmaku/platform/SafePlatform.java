package dev.jinkra.danmaku.platform;

import dev.jinkra.danmaku.JinkraClient;
import dev.jinkra.danmaku.MessageParser;

/**
 * 包装其他模组注册的平台：名称等文字在注册时读取并清理，连接方法的异常和空值被隔离，
 * 避免第三方实现的错误导致配置界面或游戏线程崩溃。
 */
public final class SafePlatform implements LivePlatform {
    private final LivePlatform delegate;
    private final String id, name, tag, targetLabel, defaultTarget;

    private SafePlatform(LivePlatform delegate, String id, String name, String tag, String targetLabel, String defaultTarget) {
        this.delegate = delegate; this.id = id; this.name = name; this.tag = tag; this.targetLabel = targetLabel; this.defaultTarget = defaultTarget;
    }
    /** 标识不合法或必要信息缺失时返回 null。 */
    public static SafePlatform wrap(LivePlatform delegate) {
        try {
            String id = delegate.id();
            if (id == null || !id.matches("[a-z0-9_.-]{1,32}")) return null;
            String name = text(delegate.name(), 24), tag = text(delegate.tag(), 8);
            if (name.isBlank() || tag.isBlank()) return null;
            String label = text(delegate.targetLabel(), 40);
            return new SafePlatform(delegate, id, name, tag, label.isBlank() ? "连接目标" : label, text(delegate.defaultTarget(), 256));
        } catch (RuntimeException | LinkageError e) { return null; }
    }
    /** 清理 § 格式码与控制字符并截断。 */
    public static String text(String value, int max) {
        if (value == null) return "";
        String clean = MessageParser.clean(value).trim();
        return clean.length() <= max ? clean : clean.substring(0, Character.isHighSurrogate(clean.charAt(max - 1)) ? max - 1 : max);
    }
    @Override public String id() { return id; }
    @Override public String name() { return name; }
    @Override public String tag() { return tag; }
    @Override public String targetLabel() { return targetLabel; }
    @Override public String defaultTarget() { return defaultTarget; }
    @Override public String validate(String target) {
        try { return delegate.validate(target); }
        catch (RuntimeException | LinkageError e) { JinkraClient.LOG.warn("平台 {} 校验失败", id, e); return "该平台校验出错，请查看日志"; }
    }
    @Override public LiveConnection create(Host host) {
        LiveConnection connection = delegate.create(host);
        if (connection == null) throw new IllegalStateException("平台 " + id + " 未返回连接");
        return new Guarded(id, connection);
    }

    private record Guarded(String id, LiveConnection delegate) implements LiveConnection {
        private <T> T guard(java.util.function.Supplier<T> action, T fallback) {
            try { T value = action.get(); return value == null ? fallback : value; }
            catch (RuntimeException | LinkageError e) { JinkraClient.LOG.warn("平台 {} 出错", id, e); return fallback; }
        }
        @Override public void connect(String target) { guard(() -> { delegate.connect(target); return true; }, false); }
        @Override public void disconnect() { guard(() -> { delegate.disconnect(); return true; }, false); }
        @Override public String status() { return text(guard(delegate::status, "断开"), 80); }
        @Override public String diagnostics() { return text(guard(delegate::diagnostics, ""), 80); }
        @Override public boolean connected() { return guard(delegate::connected, false); }
        @Override public void close() { guard(() -> { delegate.close(); return true; }, false); }
    }
}
