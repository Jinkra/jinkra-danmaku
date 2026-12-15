package dev.jinkra.danmaku;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.protobuf.CodedOutputStream;
import dev.jinkra.danmaku.net.BilibiliAccount;
import dev.jinkra.danmaku.net.CredentialStore;
import dev.jinkra.danmaku.net.InteractV2Decoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** 1.2.0 新功能：礼物合并去重、新事件分类、勋章与表情、配置迁移、登录持久化。 */
class FeatureTest {
    @TempDir Path dir;

    private static MessageParser.Gift gift(String source, long count, boolean total) { return new MessageParser.Gift("小明", "小花花", count, total, source); }

    @Test void comboClicksMergeIntoOneLine() {
        GiftAggregator aggregator = new GiftAggregator(16);
        for (int i = 0; i < 5; i++) aggregator.offer(gift("V2", 1, false), 1000 + i * 500L);
        assertTrue(aggregator.drain(3000, 3000, 15000).isEmpty(), "窗口内不输出");
        List<MessageParser.Line> lines = aggregator.drain(6000, 3000, 15000);
        assertEquals(1, lines.size());
        assertEquals("【礼物】小明 赠送 小花花 x5个！", lines.get(0).text());
        assertEquals(0, aggregator.size());
    }
    @Test void sameGiftFromSeveralEventTypesIsNotDoubleCounted() {
        GiftAggregator aggregator = new GiftAggregator(16);
        for (int i = 0; i < 3; i++) { aggregator.offer(gift("V2", 1, false), i); aggregator.offer(gift("SEND_GIFT", 1, false), i); }
        aggregator.offer(gift("COMBO_SEND", 3, true), 5);
        assertEquals("【礼物】小明 赠送 小花花 x3个！", aggregator.drainAll().get(0).text());
    }
    @Test void longCombosAreFlushedPeriodicallyAndDifferentGiftsStaySeparate() {
        GiftAggregator aggregator = new GiftAggregator(16);
        for (long t = 0; t <= 16000; t += 1000) aggregator.offer(gift("V2", 1, false), t);
        assertEquals(1, aggregator.drain(16000, 3000, 15000).size(), "超过最长等待时间分段输出");
        aggregator.offer(new MessageParser.Gift("小红", "辣条", 2, false, "V2"), 20000);
        aggregator.offer(new MessageParser.Gift("小明", "辣条", 1, false, "V2"), 20000);
        assertEquals(2, aggregator.drainAll().size());
    }
    @Test void aggregatorIsBounded() {
        GiftAggregator aggregator = new GiftAggregator(2);
        aggregator.offer(new MessageParser.Gift("a", "g", 1, false, "V2"), 0);
        aggregator.offer(new MessageParser.Gift("b", "g", 1, false, "V2"), 0);
        List<MessageParser.Line> forced = aggregator.offer(new MessageParser.Gift("c", "g", 1, false, "V2"), 0);
        assertEquals(1, forced.size()); assertEquals("a", forced.get(0).name()); assertEquals(2, aggregator.size());
    }
    @Test void giftLinesCarryMergeInfo() {
        var line = MessageParser.parse(JsonParser.parseString("{\"cmd\":\"COMBO_SEND\",\"data\":{\"uname\":\"小红\",\"gift_name\":\"小电视\",\"combo_num\":3}}").getAsJsonObject(), 0, false, true).get(0);
        assertEquals(new MessageParser.Gift("小红", "小电视", 3, true, "COMBO_SEND"), line.gift());
        var bad = MessageParser.parse(JsonParser.parseString("{\"cmd\":\"SEND_GIFT\",\"data\":{\"uname\":\"小红\",\"giftName\":\"辣条\",\"num\":\"abc\"}}").getAsJsonObject(), 0, false, true).get(0);
        assertEquals(1, bad.gift().count());
    }

    private static String interactPb(String name, int type, String medal) throws Exception {
        var bytes = new ByteArrayOutputStream(); var out = CodedOutputStream.newInstance(bytes);
        out.writeString(2, name); out.writeString(4, "x"); out.writeInt32(5, type); out.writeInt64(6, 12345); out.writeInt64(7, 1797329583);
        if (!medal.isEmpty()) {
            var m = new ByteArrayOutputStream(); var mo = CodedOutputStream.newInstance(m);
            mo.writeInt64(1, 1); mo.writeInt32(2, 25); mo.writeString(3, medal); mo.writeInt32(4, 398668); mo.writeInt32(5, 12632256); mo.flush();
            out.writeByteArray(9, m.toByteArray());
        }
        out.writeFixed64(15, 99); out.flush();
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
    private static JsonObject event(String cmd, String pb) {
        JsonObject data = new JsonObject(); data.addProperty("pb", pb);
        JsonObject root = new JsonObject(); root.addProperty("cmd", cmd); root.add("data", data); return root;
    }
    @Test void interactV2DecodesEnterFollowShare() throws Exception {
        var decoded = InteractV2Decoder.decode(interactPb("张**", 1, "小鹿"));
        assertEquals(new InteractV2Decoder.Interact("张**", 1, "小鹿", 25, 398668), decoded);
        var enter = MessageParser.parse(event("INTERACT_WORD_V2", interactPb("观众", 1, "小鹿")), 0, false, true).get(0);
        assertEquals("【进场】[小鹿|25] 观众 进入直播间", enter.text()); assertEquals(MessageParser.ENTER, enter.category());
        assertEquals("【关注】观众 关注了主播", MessageParser.parse(event("INTERACT_WORD_V2", interactPb("观众", 2, "")), 0, false, true).get(0).text());
        assertEquals("【分享】观众 分享了直播间", MessageParser.parse(event("INTERACT_WORD_V2", interactPb("观众", 3, "")), 0, false, true).get(0).text());
        assertEquals(MessageParser.FOLLOW, MessageParser.parse(event("INTERACT_WORD_V2", interactPb("观众", 5, "")), 0, false, true).get(0).category());
        assertTrue(MessageParser.parse(event("INTERACT_WORD_V2", interactPb("观众", 99, "")), 0, false, true).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> InteractV2Decoder.decode(Base64.getEncoder().encodeToString(new byte[]{18, 50})));
    }
    @Test void legacyInteractWordLikeAndLive() {
        var enter = MessageParser.parse(JsonParser.parseString("{\"cmd\":\"INTERACT_WORD\",\"data\":{\"uname\":\"老观众\",\"msg_type\":1,\"fans_medal\":{\"medal_name\":\"团\",\"medal_level\":3,\"medal_color\":0}}}").getAsJsonObject(), 0, false, true).get(0);
        assertEquals("【进场】[团|3] 老观众 进入直播间", enter.text());
        var like = MessageParser.parse(JsonParser.parseString("{\"cmd\":\"LIKE_INFO_V3_CLICK\",\"data\":{\"uname\":\"小赞\",\"like_text\":\"为主播点赞了\"}}").getAsJsonObject(), 0, false, true).get(0);
        assertEquals("【点赞】小赞 为主播点赞了", like.text()); assertEquals(MessageParser.LIKE, like.category());
        assertEquals("【直播】直播间开播了！", MessageParser.parse(JsonParser.parseString("{\"cmd\":\"LIVE\"}").getAsJsonObject(), 0, false, true).get(0).text());
        assertEquals("【直播】主播已下播", MessageParser.parse(JsonParser.parseString("{\"cmd\":\"PREPARING\"}").getAsJsonObject(), 0, false, true).get(0).text());
    }
    @Test void danmakuMedalAndStickerFromRealShape() {
        // 结构与真实 DANMU_MSG 一致：info[0][12]==1 且 info[0][13] 为对象时是表情包；info[3] 为勋章
        String json = "{\"cmd\":\"DANMU_MSG\",\"info\":[[0,1,25,16777215,1,1,0,\"x\",0,0,0,\"\",1,{\"url\":\"u\"},\"{}\"],\"打call\",[7,\"观众\",0,0,0,10000,1,\"\"],[23,\"小鹿\",\"主播\",6154037,1725515,\"\",0],[1,0,9868950,\"\",0]]}";
        var line = MessageParser.parse(JsonParser.parseString(json).getAsJsonObject(), 42, false, true).get(0);
        assertEquals("[小鹿|23] ", line.medal()); assertEquals(1725515, line.medalColor());
        assertEquals("：[表情]打call", line.body());
        assertEquals("【弹幕】[小鹿|23] 观众：[表情]打call", line.text());
        String plain = "{\"cmd\":\"DANMU_MSG\",\"info\":[[0,1,25,16777215,1,1,0,\"x\",0,0,0,\"\",0,\"{}\",\"{}\"],\"你好\",[7,\"观众\",0],[],[]]}";
        var noMedal = MessageParser.parse(JsonParser.parseString(plain).getAsJsonObject(), 42, false, true).get(0);
        assertEquals("", noMedal.medal()); assertEquals("：你好", noMedal.body());
    }
    @Test void darkMedalColorsAreLightenedButBrightOnesKept() {
        int fixed = MessageParser.readableColor(1725515); // 真实数据中的深青色 #1A544B
        int r = fixed >> 16 & 0xFF, g = fixed >> 8 & 0xFF, b = fixed & 0xFF;
        assertTrue(0.2126 * r + 0.7152 * g + 0.0722 * b >= 110, "加亮后应清晰可读");
        assertTrue(g > r, "保持原色相（绿青色仍以绿为主）");
        assertEquals(0x55FF55, MessageParser.readableColor(0x55FF55));
        assertEquals(0xFFFFFF, MessageParser.readableColor(0xFFFFFF));
        assertTrue(MessageParser.readableColor(0) != 0);
    }
    @Test void newCategoriesRespectSwitchesAndDefaults() {
        ModConfig config = new ModConfig();
        assertEquals(MessageParser.CATEGORY_COUNT, config.styles.length);
        assertFalse(config.styles[MessageParser.ENTER].enabled, "进场默认关闭");
        assertFalse(config.styles[MessageParser.LIKE].enabled, "点赞默认关闭");
        assertTrue(config.styles[MessageParser.FOLLOW].enabled);
        var like = JsonParser.parseString("{\"cmd\":\"LIKE_INFO_V3_CLICK\",\"data\":{\"uname\":\"a\"}}").getAsJsonObject();
        assertTrue(MessageParser.parse(like, 0, config).isEmpty());
        config.styles[MessageParser.LIKE].enabled = true;
        assertEquals(1, MessageParser.parse(like, 0, config).size());
    }
    @Test void sixCategoryConfigIsExtendedKeepingUserSettings() throws Exception {
        Path path = dir.resolve("old.json");
        StringBuilder styles = new StringBuilder();
        for (int i = 0; i < 6; i++) styles.append(i == 0 ? "" : ",").append("{\"enabled\":").append(i != 2).append(",\"color\":").append(i + 1).append(",\"bodyColor\":1193046}");
        Files.writeString(path, "{\"configVersion\":2,\"roomId\":\"6\",\"styles\":[" + styles + "]}");
        ModConfig config = ModConfig.load(path);
        assertEquals(MessageParser.CATEGORY_COUNT, config.styles.length);
        assertFalse(config.styles[2].enabled); assertEquals(1, config.styles[0].color); assertEquals(0x123456, config.styles[5].bodyColor);
        assertEquals(MessageParser.YELLOW, config.styles[MessageParser.LIVE].color);
        assertTrue(config.showMedal); assertEquals(3, config.giftMergeSeconds); assertFalse(config.rememberLogin);
        config.giftMergeSeconds = 99; config.normalize(); assertEquals(10, config.giftMergeSeconds);
    }

    /** 模拟平台加密：异或 + 前缀，验证落盘内容不是明文、可往返、损坏时清除。 */
    private static final class FakeProtector implements CredentialStore.Protector {
        public boolean available() { return true; }
        public byte[] protect(byte[] plain) { byte[] out = new byte[plain.length + 1]; out[0] = 7; for (int i = 0; i < plain.length; i++) out[i + 1] = (byte) (plain[i] ^ 0x5A); return out; }
        public byte[] unprotect(byte[] sealed) { if (sealed.length == 0 || sealed[0] != 7) throw new IllegalStateException(); byte[] out = new byte[sealed.length - 1]; for (int i = 0; i < out.length; i++) out[i] = (byte) (sealed[i + 1] ^ 0x5A); return out; }
    }
    @Test void credentialStoreRoundTripIsEncryptedAndSelfHealing() throws Exception {
        Path path = dir.resolve("login.bin");
        CredentialStore store = new CredentialStore(path, new FakeProtector());
        store.save(new BilibiliAccount.Credentials("SESSDATA=secret; bili_jct=x", 123, "buvid"), "小明");
        assertFalse(new String(Files.readAllBytes(path)).contains("secret"), "不能明文落盘");
        var saved = store.load().orElseThrow();
        assertEquals(123, saved.credentials().uid()); assertEquals("小明", saved.name());
        Files.write(path, new byte[]{1, 2, 3});
        assertTrue(store.load().isEmpty()); assertFalse(Files.exists(path), "损坏文件被删除");
        store.save(new BilibiliAccount.Credentials("SESSDATA=a", 1, ""), "x"); store.delete(); assertFalse(Files.exists(path));
    }
    @Test void credentialStoreDoesNothingWithoutPlatformEncryption() throws Exception {
        Path path = dir.resolve("login.bin");
        CredentialStore store = new CredentialStore(path, CredentialStore.platformDefault());
        if (store.available()) return; // Windows 上由 DPAPI 实测
        store.save(new BilibiliAccount.Credentials("SESSDATA=a", 1, ""), "x");
        assertFalse(Files.exists(path)); assertTrue(store.load().isEmpty());
    }
}
