package dev.jinkra.danmaku;

import com.google.gson.JsonParser;
import dev.jinkra.danmaku.net.PacketCodec;
import dev.jinkra.danmaku.net.WbiSigner;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.DeflaterOutputStream;
import static org.junit.jupiter.api.Assertions.*;

class ProtocolTest {
    private List<MessageParser.Line> parse(String json, boolean filter, boolean gifts) {
        return MessageParser.parse(JsonParser.parseString(json).getAsJsonObject(), 42, filter, gifts);
    }
    @Test void viewerModeratorAnchorAndFilter() {
        String template = "{\"cmd\":\"DANMU_MSG:4:0\",\"info\":[[],\"你好\",[%d,\"观众\",%d]]}";
        var viewer = parse(template.formatted(7, 0), false, true).get(0);
        assertEquals("【弹幕】观众：你好", viewer.text()); assertEquals(MessageParser.WHITE, viewer.color());
        assertEquals("：你好", viewer.body());
        var admin = parse(template.formatted(7, 1), false, true).get(0);
        assertTrue(admin.text().startsWith("【房管】")); assertEquals(MessageParser.GREEN, admin.color());
        var anchor = parse(template.formatted(42, 1), false, true).get(0);
        assertTrue(anchor.text().startsWith("【主播】")); assertEquals(MessageParser.GOLD, anchor.color());
        assertTrue(parse(template.formatted(42, 1), true, true).isEmpty());
    }
    @Test void paidMessagesAndGiftSwitch() {
        var sc = parse("{\"cmd\":\"SUPER_CHAT_MESSAGE\",\"data\":{\"price\":30,\"message\":\"支持\",\"user_info\":{\"uname\":\"小明\"}}}", true, false);
        assertEquals(2, sc.size()); assertEquals("【SuperChat ¥30】小明：支持", sc.get(0).text());
        assertEquals(MessageParser.DARK_RED, sc.get(0).color()); assertEquals("收到SuperChat！", sc.get(1).text());
        String gift = "{\"cmd\":\"SEND_GIFT\",\"data\":{\"uname\":\"小明\",\"giftName\":\"小花花\",\"num\":5}}";
        assertEquals("【礼物】小明 赠送 小花花 x5个！", parse(gift, false, true).get(0).text());
        assertEquals(MessageParser.PURPLE, parse(gift, false, true).get(0).color());
        assertTrue(parse(gift, false, false).isEmpty());
        String combo = "{\"cmd\":\"COMBO_SEND\",\"data\":{\"user_info\":{\"uname\":\"小红\"},\"gift_name\":\"小电视\",\"combo_num\":3}}";
        assertEquals("【礼物】小红 赠送 小电视 x3个！", parse(combo, false, true).get(0).text());
        String suffixed = "{\"cmd\":\"SEND_GIFT:3:0\",\"data\":{\"uname\":\"小绿\",\"giftName\":\"辣条\",\"num\":1}}";
        assertEquals("【礼物】小绿 赠送 辣条 x1个！", parse(suffixed, false, true).get(0).text());
        String unknownGift = "{\"cmd\":\"NEW_GIFT_EVENT\",\"data\":{\"uname\":\"小紫\",\"gift_name\":\"玫瑰\",\"total_num\":2}}";
        assertEquals("【礼物】小紫 赠送 玫瑰 x2个！", parse(unknownGift, false, true).get(0).text());
        assertTrue(parse("{\"cmd\":\"GIFT_STAR_PROCESS\",\"data\":{\"status\":1}}", false, true).isEmpty());
        String nestedTicket = "{\"cmd\":\"SEND_GIFT\",\"data\":{\"data\":{\"uname\":\"小票\",\"gift_name_str\":\"人气票\",\"gift_num\":2}}}";
        assertEquals("【礼物】小票 赠送 人气票 x2个！", parse(nestedTicket, false, true).get(0).text());
        var notice = parse("{\"cmd\":\"NOTICE_MSG\",\"data\":{\"msg_common\":\"小票赠送人气票\"}}", false, true);
        assertEquals("【礼物】小票赠送人气票", notice.get(0).text());
        for (int i = 1; i <= 3; i++) {
            var guard = parse("{\"cmd\":\"GUARD_BUY\",\"data\":{\"username\":\"小明\",\"guard_level\":" + i + "}}", true, false).get(0);
            assertEquals("【大航海】小明 开通" + List.of("总督", "提督", "舰长").get(i - 1) + "！", guard.text());
            assertEquals(MessageParser.ORANGE, guard.color());
        }
        var guardAlias = parse("{\"cmd\":\"USER_TOAST_MSG\",\"data\":{\"uname\":\"小蓝\",\"guardLevel\":2}}", true, false).get(0);
        assertEquals("【大航海】小蓝 开通提督！", guardAlias.text());
        var scAlias = parse("{\"cmd\":\"SUPER_CHAT_MESSAGE_JPN\",\"data\":{\"price\":50,\"message\":\"感谢\",\"user_info\":{\"uname\":\"小白\"}}}", true, false).get(0);
        assertEquals("【SuperChat ¥50】小白：感谢", scAlias.text());
    }
    @Test void stripsChatSpoofingControls() { assertEquals("你好 世界", MessageParser.clean("§4你好\n世界")); }
    @Test void brotliPacket() throws Exception {
        List<String> messages = new ArrayList<>();
        PacketCodec.decode(packet(3, Base64.getDecoder().decode("iwiAAAAAEgAQAAAAAAAFAAAAAHt9Aw==")),
            (op, bytes) -> { assertEquals(5, op); messages.add(new String(bytes, StandardCharsets.UTF_8)); });
        assertEquals(List.of("{}"), messages);
    }
    private byte[] packet(int version, byte[] body) {
        byte[] bytes = PacketCodec.encode(5, body).array(); ByteBuffer.wrap(bytes).putShort(6, (short)version); return bytes;
    }
    @Test void concatenatedAndZlibPackets() throws Exception {
        byte[] one = packet(0, "一".getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream joined = new ByteArrayOutputStream(); joined.write(one); joined.write(one);
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (var zip = new DeflaterOutputStream(compressed)) { zip.write(joined.toByteArray()); }
        List<String> messages = new ArrayList<>();
        PacketCodec.decode(packet(2, compressed.toByteArray()), (op, bytes) -> { assertEquals(5, op); messages.add(new String(bytes, StandardCharsets.UTF_8)); });
        assertEquals(List.of("一", "一"), messages);
    }
    @Test void invalidLengthsAndCompressionBombRejected() throws Exception {
        byte[] malformed = packet(0, new byte[0]); ByteBuffer.wrap(malformed).putInt(0, 15);
        assertThrows(IOException.class, () -> PacketCodec.decode(malformed, (op, bytes) -> fail()));
        assertThrows(IOException.class, () -> PacketCodec.decode(new byte[2], (op, bytes) -> fail()));
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (var zip = new DeflaterOutputStream(compressed)) { zip.write(new byte[PacketCodec.MAX_BYTES + 1]); }
        assertThrows(IOException.class, () -> PacketCodec.decode(packet(2, compressed.toByteArray()), (op, bytes) -> fail()));
    }
    @Test void wbiSignatureStable() {
        assertEquals("id=6&type=0&wts=1700000000&w_rid=ceeecf2633b9736fd3f7b7ea32d20085", WbiSigner.sign(6, 1700000000,
            "https://i.example/7cd084941338484aae1ad9425b84077c.png", "https://i.example/4932caff0ff746eab6f01bf08b70ac45.png"));
    }
    @Test void categorySwitchesRemainIndependent() {
        ModConfig config = new ModConfig();
        var viewer = JsonParser.parseString("{\"cmd\":\"DANMU_MSG\",\"info\":[[],\"你好\",[7,\"观众\",0]]}").getAsJsonObject();
        var admin = JsonParser.parseString("{\"cmd\":\"DANMU_MSG\",\"info\":[[],\"你好\",[7,\"房管\",1]]}").getAsJsonObject();
        config.styles[0].enabled = false;
        assertTrue(MessageParser.parse(viewer, 42, config).isEmpty());
        assertEquals(1, MessageParser.parse(admin, 42, config).get(0).category());
        config.styles[1].enabled = false;
        assertTrue(MessageParser.parse(admin, 42, config).isEmpty());
    }
    @Test void receivesManySuccessiveCompressedMessages() throws Exception {
        List<String> received = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            ByteArrayOutputStream compressed = new ByteArrayOutputStream();
            try (var zip = new DeflaterOutputStream(compressed)) { zip.write(packet(0, ("message-" + i).getBytes(StandardCharsets.UTF_8))); }
            PacketCodec.decode(packet(2, compressed.toByteArray()), (op, bytes) -> received.add(new String(bytes, StandardCharsets.UTF_8)));
        }
        assertEquals(100, received.size()); assertEquals("message-99", received.get(99));
    }
    @Test void configDefaultsAndBounds() {
        ModConfig config = new com.google.gson.Gson().fromJson("{\"roomId\":\"6\",\"giftMessages\":false}", ModConfig.class);
        config.normalize(); assertEquals(MessageParser.CATEGORY_COUNT, config.styles.length); assertFalse(config.giftMessages);
        assertEquals(0x55FF55, config.styles[1].color);
        assertEquals(0xE0E0E0, config.styles[0].bodyColor);
        config.messagesPerTick = 900; config.styles = null; config.normalize();
        assertEquals(30, config.messagesPerTick); assertNotNull(config.styles[2]);
    }
    @Test void acceptsCurrentBilibiliQrHost() {
        assertDoesNotThrow(() -> dev.jinkra.danmaku.net.BilibiliAccount.validateQrUrl("https://account.bilibili.com/h5/account-h5/auth/scan-web?foo=bar"));
        assertDoesNotThrow(() -> dev.jinkra.danmaku.net.BilibiliAccount.validateQrUrl("https://passport.bilibili.com/qrcode"));
        assertThrows(IllegalStateException.class, () -> dev.jinkra.danmaku.net.BilibiliAccount.validateQrUrl("https://example.com/qrcode"));
    }
}
