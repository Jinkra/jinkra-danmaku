package dev.jinkra.danmaku;

import dev.jinkra.danmaku.platform.BridgePlatform;
import dev.jinkra.danmaku.platform.LiveConnection;
import dev.jinkra.danmaku.platform.LivePlatform;
import dev.jinkra.danmaku.platform.SafePlatform;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class BridgeTest {
    private static ModConfig allEnabled() {
        ModConfig config = new ModConfig();
        for (ModConfig.MessageStyle style : config.styles) style.enabled = true;
        return config;
    }
    private static List<MessageParser.Line> parse(String json) { return BridgeParser.parse(json, allEnabled()).lines(); }

    @Test void barrageGrabChatWithFansClub() {
        BridgeParser.Result result = BridgeParser.parse("{\"Type\":3,\"Data\":{\"MsgId\":1,\"User\":{\"NickName\":\"小明\",\"FansClub\":{\"ClubName\":\"熊团\",\"Level\":7}},\"Content\":\"你好\",\"RoomId\":1}}", allEnabled());
        assertEquals("抖音", result.tag());
        MessageParser.Line line = result.lines().get(0);
        assertEquals(MessageParser.DANMAKU, line.category());
        assertEquals("【弹幕】[熊团|7] 小明：你好", line.text());
        assertEquals("[抖音]【弹幕】[熊团|7] 小明：你好", line.withTag(result.tag()).text());
    }
    @Test void barrageGrabTypes() {
        assertEquals("【进场】小明 进入直播间", parse("{\"Type\":1,\"Data\":{\"User\":{\"NickName\":\"小明\"},\"Content\":\"小明 来了\"}}").get(0).text());
        assertEquals("【关注】小明 关注了主播", parse("{\"Type\":2,\"Data\":{\"User\":{\"NickName\":\"小明\"}}}").get(0).text());
        assertEquals("【点赞】小明 为主播点赞了 x5", parse("{\"Type\":4,\"Data\":{\"User\":{\"NickName\":\"小明\"},\"Count\":5,\"Total\":100}}").get(0).text());
        assertEquals("【分享】小明 分享了直播间", parse("{\"Type\":6,\"Data\":{\"User\":{\"NickName\":\"小明\"}}}").get(0).text());
        assertEquals("【直播】直播已结束", parse("{\"Type\":8,\"Data\":{\"User\":null,\"Content\":\"直播已结束\"}}").get(0).text());
        assertTrue(parse("{\"Type\":7,\"Data\":{\"OnlineUserCount\":5}}").isEmpty());
        assertTrue(parse("{\"Type\":10,\"Data\":{}}").isEmpty());
    }
    @Test void barrageGrabGiftComboIsCumulative() {
        MessageParser.Gift combo = parse("{\"Type\":5,\"Data\":{\"User\":{\"NickName\":\"大佬\"},\"GiftName\":\"小心心\",\"GiftCount\":2,\"RepeatCount\":3}}").get(0).gift();
        assertEquals(6, combo.count());
        assertTrue(combo.total());
        MessageParser.Gift single = parse("{\"Type\":5,\"Data\":{\"User\":{\"NickName\":\"大佬\"},\"GiftName\":\"嘉年华\",\"GiftCount\":1,\"RepeatCount\":0}}").get(0).gift();
        assertEquals(1, single.count());
        assertFalse(single.total());
        // 连击多次推送累计值 → 聚合后取最大值
        GiftAggregator aggregator = new GiftAggregator(16);
        for (int i = 1; i <= 5; i++)
            aggregator.offer(parse("{\"Type\":5,\"Data\":{\"User\":{\"NickName\":\"大佬\"},\"GiftName\":\"小心心\",\"GiftCount\":1,\"RepeatCount\":" + i + "}}").get(0).gift(), 0);
        assertEquals("【礼物】大佬 赠送 小心心 x5个！", aggregator.drainAll().get(0).text());
    }
    @Test void caseInsensitiveAndStringData() {
        assertEquals("【弹幕】小明：你好", parse("{\"type\":3,\"data\":{\"user\":{\"nickname\":\"小明\"},\"content\":\"你好\"}}").get(0).text());
        assertEquals("【弹幕】小明：你好", parse("{\"Type\":3,\"Data\":\"{\\\"User\\\":{\\\"NickName\\\":\\\"小明\\\"},\\\"Content\\\":\\\"你好\\\"}\"}").get(0).text());
    }
    @Test void genericFormat() {
        BridgeParser.Result result = BridgeParser.parse("{\"platform\":\"kuaishou\",\"type\":\"gift\",\"user\":\"老铁\",\"gift\":\"棒棒糖\",\"count\":3}", allEnabled());
        assertEquals("快手", result.tag());
        assertEquals("【礼物】老铁 赠送 棒棒糖 x3个！", result.lines().get(0).text());
        assertFalse(result.lines().get(0).gift().total());
        assertEquals("【弹幕】[团|2] A：hi", parse("{\"platform\":\"douyin\",\"type\":\"danmaku\",\"user\":\"A\",\"content\":\"hi\",\"medal\":{\"name\":\"团\",\"level\":2}}").get(0).text());
        assertEquals("自定义", BridgeParser.parse("{\"platform\":\"自定义\",\"type\":\"enter\",\"user\":\"A\"}", allEnabled()).tag());
        assertTrue(parse("{\"platform\":\"douyin\",\"type\":\"unknown\",\"user\":\"A\"}").isEmpty());
    }
    @Test void sanitizesAndRejectsGarbage() {
        assertEquals("【弹幕】红字：绿字", parse("{\"Type\":3,\"Data\":{\"User\":{\"NickName\":\"§c红字\"},\"Content\":\"§a绿字\"}}").get(0).text());
        String longName = "名".repeat(100);
        assertEquals(32, parse("{\"Type\":2,\"Data\":{\"User\":{\"NickName\":\"" + longName + "\"}}}").get(0).name().length());
        for (String garbage : new String[] {"", "不是JSON", "[]", "123", "{\"Type\":3}", "{\"Type\":3,\"Data\":{\"Content\":\"无用户\"}}", "{\"Type\":\"x\",\"Data\":{}}"})
            assertTrue(parse(garbage).isEmpty(), garbage);
    }
    @Test void respectsConfigFilters() {
        ModConfig config = allEnabled();
        config.filterDanmaku = true;
        assertTrue(BridgeParser.parse("{\"Type\":3,\"Data\":{\"User\":{\"NickName\":\"A\"},\"Content\":\"x\"}}", config).lines().isEmpty());
        config.giftMessages = false;
        assertTrue(BridgeParser.parse("{\"Type\":5,\"Data\":{\"User\":{\"NickName\":\"A\"},\"GiftName\":\"g\"}}", config).lines().isEmpty());
        config.styles[MessageParser.ENTER].enabled = false;
        assertTrue(BridgeParser.parse("{\"Type\":1,\"Data\":{\"User\":{\"NickName\":\"A\"}}}", config).lines().isEmpty());
    }
    @Test void bridgeAddressValidation() {
        BridgePlatform platform = new BridgePlatform();
        assertNull(platform.validate("ws://127.0.0.1:8888"));
        assertNull(platform.validate("wss://example.com/ws"));
        assertNotNull(platform.validate("http://127.0.0.1:8888"));
        assertNotNull(platform.validate("127.0.0.1:8888"));
        assertNotNull(platform.validate("ws://user:pass@127.0.0.1:8888"));
        assertNotNull(platform.validate("ws:// bad"));
    }
    @Test void configTargetsPerPlatform() {
        ModConfig config = new ModConfig();
        config.setTarget("bilibili", "123");
        config.setTarget("bridge", "ws://127.0.0.1:9000");
        assertEquals("123", config.roomId);
        assertEquals("ws://127.0.0.1:9000", config.target("bridge", "ws://127.0.0.1:8888"));
        assertEquals("ws://127.0.0.1:8888", config.target("other", "ws://127.0.0.1:8888"));
        config.targets = null; config.selectedPlatform = null;
        config.normalize();
        assertEquals("bilibili", config.selectedPlatform);
        assertNotNull(config.targets);
    }
    @Test void tagOnNoticeLines() {
        MessageParser.Line notice = new MessageParser.Line("已连接", 0x55FF55);
        assertEquals("[抖音]已连接", notice.withTag("抖音").text());
        assertEquals("[抖音]已连接", notice.withTag("抖音").body());
        assertSame(notice, notice.withTag(""));
    }
    @Test void genericMedalColorNotClamped() {
        assertEquals(0xFFFFFF, parse("{\"type\":\"danmaku\",\"user\":\"A\",\"content\":\"x\",\"medal\":{\"name\":\"团\",\"level\":2,\"color\":16777215}}").get(0).medalColor());
        assertEquals(0x12ABEF, parse("{\"type\":\"danmaku\",\"user\":\"A\",\"content\":\"x\",\"medal\":{\"name\":\"团\",\"level\":2,\"color\":\"#12abef\"}}").get(0).medalColor());
        assertEquals(0xFE2C55, parse("{\"type\":\"danmaku\",\"user\":\"A\",\"content\":\"x\",\"medal\":{\"name\":\"团\",\"level\":2,\"color\":\"坏\"}}").get(0).medalColor());
    }
    private static class Stub implements LivePlatform {
        String id = "stub", name = "桩", tag = "桩";
        @Override public String id() { return id; }
        @Override public String name() { return name; }
        @Override public String tag() { return tag; }
        @Override public String targetLabel() { return null; }
        @Override public String defaultTarget() { return null; }
        @Override public String validate(String target) { throw new IllegalStateException(); }
        @Override public LiveConnection create(Host host) {
            return new LiveConnection() {
                @Override public void connect(String target) { throw new IllegalStateException(); }
                @Override public void disconnect() { }
                @Override public String status() { return null; }
                @Override public String diagnostics() { throw new IllegalStateException(); }
                @Override public void close() { }
            };
        }
    }
    @Test void safePlatformIsolatesBrokenExtensions() {
        Stub stub = new Stub();
        SafePlatform safe = SafePlatform.wrap(stub);
        assertNotNull(safe);
        assertEquals("连接目标", safe.targetLabel());
        assertEquals("", safe.defaultTarget());
        assertNotNull(safe.validate("x"));
        LiveConnection connection = safe.create(null);
        assertDoesNotThrow(() -> connection.connect("x"));
        assertEquals("断开", connection.status());
        assertEquals("", connection.diagnostics());
        assertFalse(connection.connected());
        Stub badId = new Stub(); badId.id = "Bad ID"; assertNull(SafePlatform.wrap(badId));
        Stub noName = new Stub(); noName.name = null; assertNull(SafePlatform.wrap(noName));
        Stub blankTag = new Stub(); blankTag.tag = "§c"; assertNull(SafePlatform.wrap(blankTag));
        Stub longName = new Stub(); longName.tag = "§a很长很长很长很长的标签"; assertEquals("很长很长很长很长", SafePlatform.wrap(longName).tag());
    }
    @Test void lineValidation() {
        assertTrue(MessageParser.isValid(MessageParser.sample(MessageParser.GIFT)));
        assertTrue(MessageParser.isValid(new MessageParser.Line("提示", 0xFFFFFF)));
        assertFalse(MessageParser.isValid(null));
        assertFalse(MessageParser.isValid(new MessageParser.Line("越界", 0xFFFFFF, MessageParser.CATEGORY_COUNT)));
        assertFalse(MessageParser.isValid(new MessageParser.Line("越界", 0xFFFFFF, -2)));
        assertFalse(MessageParser.isValid(new MessageParser.Line("§c格式码", 0xFFFFFF)));
        assertFalse(MessageParser.isValid(new MessageParser.Line(null, 0, -1, "", "", 0, "", "", null)));
        assertFalse(MessageParser.isValid(new MessageParser.Line("x", 0, MessageParser.GIFT, "", "", 0, "", "x", new MessageParser.Gift(null, "g", 1, false, "s"))));
    }
}
