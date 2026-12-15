package dev.jinkra.danmaku.test;

import dev.jinkra.danmaku.MessageParser;
import dev.jinkra.danmaku.platform.LiveConnection;
import dev.jinkra.danmaku.platform.LivePlatform;
import java.util.List;

/** 通过 jinkra_danmaku:platform entrypoint 注册的测试平台，验证扩展接口与容错。 */
public final class TestPlatforms {
    private TestPlatforms() {}

    /** 正常的扩展平台：连接后立即推送一组消息（含非法行，应被丢弃）。 */
    public static class Good implements LivePlatform {
        @Override public String id() { return "autotest"; }
        @Override public String name() { return "扩展测试平台"; }
        @Override public String tag() { return "扩展"; }
        @Override public String targetLabel() { return "测试频道名"; }
        @Override public String defaultTarget() { return "频道A"; }
        @Override public String validate(String target) { return target.isBlank() ? "频道名不能为空" : null; }
        @Override public LiveConnection create(Host host) {
            return new LiveConnection() {
                private volatile String status = "断开";
                @Override public void connect(String target) {
                    status = "已连接";
                    MessageParser.Line valid = MessageParser.Line.of(MessageParser.DANMAKU, "【弹幕】", new MessageParser.Medal("扩展团", 4, 0x33AA33), "扩展用户", "：来自" + target + "的消息", null);
                    MessageParser.Line badCategory = new MessageParser.Line("越界分类", 0xFFFFFF, 99);
                    MessageParser.Line badFormat = new MessageParser.Line("§c带格式码", 0xFFFFFF);
                    MessageParser.Line gift = MessageParser.giftLine("扩展土豪", "火箭", 2);
                    MessageParser.Line giftEvent = new MessageParser.Line(gift.text(), gift.color(), gift.category(), gift.title(), gift.medal(), gift.medalColor(), gift.name(), gift.body(),
                        new MessageParser.Gift("扩展土豪", "火箭", 2, false, "ext"));
                    host.deliver(Good.this, null, List.of(valid, badCategory, badFormat, giftEvent, giftEvent));
                    host.deliver(Good.this, "§e自定义标签很长很长很长", List.of(MessageParser.Line.of(MessageParser.FOLLOW, "【关注】", null, "改标签用户", " 关注了主播", null)));
                    host.deliver(Good.this, null, null);
                }
                @Override public void disconnect() { status = "断开"; }
                @Override public String status() { return status; }
                @Override public String diagnostics() { return null; } // 返回 null 也不应崩溃
                @Override public void close() { status = "断开"; }
            };
        }
    }
    /** 标识不合法：应被忽略。 */
    public static final class BadId extends Good { @Override public String id() { return "Bad ID"; } }
    /** 与内置平台重复：应被忽略。 */
    public static final class Duplicate extends Good { @Override public String id() { return "bilibili"; } }
    /** 名称为 null：应被忽略。 */
    public static final class NullName extends Good { @Override public String id() { return "nullname"; } @Override public String name() { return null; } }
    /** 构造即抛异常：应被跳过，不影响其他平台。 */
    public static final class Throwing extends Good { public Throwing() { throw new IllegalStateException("测试：构造失败"); } }
    /** create 抛异常：平台不出现在列表中。 */
    public static final class BrokenCreate extends Good {
        @Override public String id() { return "brokencreate"; }
        @Override public LiveConnection create(Host host) { throw new IllegalStateException("测试：创建连接失败"); }
    }
}
