package dev.jinkra.danmaku.platform;

/** 某个平台的一条连接。实现须线程安全；connect 可在游戏线程调用，不得阻塞。 */
public interface LiveConnection extends AutoCloseable {
    void connect(String target);
    void disconnect();
    String status();
    String diagnostics();
    default boolean connected() { return status().equals("已连接"); }
    @Override void close();
}
