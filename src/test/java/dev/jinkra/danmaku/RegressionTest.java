package dev.jinkra.danmaku;

import com.google.gson.JsonParser;
import dev.jinkra.danmaku.net.BilibiliAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** 审计中发现问题的回归测试。 */
class RegressionTest {
    @TempDir Path dir;

    @Test void explicitWhiteAndBlackColorsSurviveSaveAndLoad() throws Exception {
        Path path = dir.resolve("config.json");
        ModConfig config = ModConfig.load(path);
        config.styles[0].bodyColor = 0xFFFFFF;
        config.styles[1].bodyColor = 0x000000;
        config.usernameColor = 0x000000;
        config.save(path);
        ModConfig loaded = ModConfig.load(path);
        assertEquals(0xFFFFFF, loaded.styles[0].bodyColor);
        assertEquals(0x000000, loaded.styles[1].bodyColor);
        assertEquals(0x000000, loaded.usernameColor);
    }

    @Test void legacyConfigStillMigratesMissingBodyColor() throws Exception {
        Path path = dir.resolve("legacy.json");
        Files.writeString(path, "{\"roomId\":\"6\",\"styles\":[{\"enabled\":true,\"color\":16777215},{\"enabled\":true,\"color\":5635925},"
            + "{\"enabled\":true,\"color\":16755200},{\"enabled\":true,\"color\":11141120},{\"enabled\":true,\"color\":11141290},{\"enabled\":true,\"color\":16746496}]}");
        ModConfig loaded = ModConfig.load(path);
        assertEquals(0xE0E0E0, loaded.styles[0].bodyColor);
        assertEquals(0x55FF55, loaded.styles[1].color);
    }

    @Test void missingStyleFieldsKeepCategoriesEnabled() throws Exception {
        Path path = dir.resolve("partial.json");
        Files.writeString(path, "{\"configVersion\":2,\"styles\":[{\"color\":1},{\"color\":2},{\"color\":3},{\"color\":4},{\"color\":5},{\"color\":6}]}");
        ModConfig loaded = ModConfig.load(path);
        for (int i = 0; i < 6; i++) assertTrue(loaded.styles[i].enabled, "文件中已有的分类缺少 enabled 字段时应保持开启");
        assertEquals(0xE0E0E0, loaded.styles[2].bodyColor);
    }

    @Test void explicitAllOffConfigIsNotRewritten() {
        ModConfig config = new com.google.gson.Gson().fromJson(
            "{\"configVersion\":2,\"roomId\":\"\",\"filterDanmaku\":false,\"giftMessages\":false,\"autoReconnect\":false,\"superChatNotice\":false}", ModConfig.class);
        config.normalize();
        assertFalse(config.giftMessages);
    }

    @Test void saveLeavesNoTemporaryFile() throws Exception {
        Path path = dir.resolve("sub").resolve("config.json");
        new ModConfig().save(path);
        assertTrue(Files.exists(path));
        try (var files = Files.list(path.getParent())) { assertEquals(1, files.count()); }
    }

    @Test void stylePreviewSampleHasSeparateTitleNameAndBody() {
        for (int category = 0; category < MessageParser.CATEGORY_COUNT; category++) {
            MessageParser.Line line = MessageParser.sample(category);
            assertEquals(category, line.category());
            assertFalse(line.title().isEmpty());
            assertFalse(line.name().isEmpty());
            assertEquals(line.title() + line.medal() + line.name() + line.body(), line.text());
        }
    }

    @Test void superChatPartsMatchFullText() {
        for (String cmd : new String[]{"SUPER_CHAT_MESSAGE", "SUPER_CHAT_FUTURE_ALIAS"}) {
            var lines = MessageParser.parse(JsonParser.parseString("{\"cmd\":\"" + cmd + "\",\"data\":{\"price\":30,\"message\":\"支持\",\"user_info\":{\"uname\":\"小明\"}}}").getAsJsonObject(), 0, false, true);
            MessageParser.Line line = lines.get(0);
            assertEquals("【SuperChat ¥30】小明：支持", line.text());
            assertEquals(line.title() + line.name() + line.body(), line.text());
        }
    }

    @Test void nonStringCommandDoesNotThrow() {
        assertEquals("", MessageParser.command(JsonParser.parseString("{\"cmd\":{\"x\":1}}").getAsJsonObject()));
        assertEquals("DANMU_MSG", MessageParser.command(JsonParser.parseString("{\"cmd\":\"DANMU_MSG:4:0\"}").getAsJsonObject()));
        assertTrue(MessageParser.parse(JsonParser.parseString("{\"cmd\":[1]}").getAsJsonObject(), 0, false, true).isEmpty());
    }

    @Test void cleanRemovesEveryFormattingCodeAndKeepsSurrogatesIntact() {
        assertEquals("ab", MessageParser.clean("a§\nb"));
        assertFalse(MessageParser.clean("结尾§").contains("§"));
        String cut = MessageParser.clean("a".repeat(999) + "😀");
        assertFalse(Character.isHighSurrogate(cut.charAt(cut.length() - 1)));
    }

    @Test void cancellingQrLoginRestoresAccountState() {
        try (BilibiliAccount account = new BilibiliAccount()) {
            assertFalse(account.loggedIn());
            account.start();
            account.cancel();
            assertEquals("未登录", account.state());
            assertEquals("", account.qrUrl());
        }
    }
}
