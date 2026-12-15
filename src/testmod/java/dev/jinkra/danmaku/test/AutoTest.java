package dev.jinkra.danmaku.test;

import com.google.gson.*;
import com.google.protobuf.CodedOutputStream;
import dev.jinkra.danmaku.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * 开发环境自动化测试：进入世界、注入模拟直播事件（与网络事件同一入口）、校验聊天框内容、截图，
 * 可选连接真实直播间（-Djinkra.test.room=房间号），最后退出游戏。结果写入 run-test/autotest-result.txt。
 */
public final class AutoTest implements ClientModInitializer {
    private final List<String> report = new ArrayList<>();
    private final List<Step> steps = new ArrayList<>();
    private int index, wait = 100, failures;
    private boolean retry;
    private FakeBridge bridge, lateBridge;
    private int deadPort, waited;
    private record Step(String name, int waitAfter, java.util.function.Consumer<MinecraftClient> action) {}
    private void step(String name, int waitAfter, java.util.function.Consumer<MinecraftClient> action) { steps.add(new Step(name, waitAfter, action)); }

    @Override public void onInitializeClient() {
        String room = System.getProperty("jinkra.test.room", "").trim();
        String version = MinecraftClient.getInstance().getGameVersion();
        report.add("Minecraft " + version + " " + new Date());
        step("等待标题界面", 0, c -> { if (!(c.currentScreen instanceof TitleScreen)) retry = true; });
        step("Mod Menu 模组列表", 30, c -> c.setScreen(new com.terraformersmc.modmenu.gui.ModsScreen(c.currentScreen)));
        step("截图", 1, c -> shot(c, "01_modmenu_list"));
        step("从 Mod Menu 打开配置", 30, c -> c.setScreen(com.terraformersmc.modmenu.ModMenu.getConfigScreen("jinkra_danmaku", new TitleScreen())));
        step("截图", 1, c -> { shot(c, "02_config_from_modmenu_title"); check("Mod Menu 返回本模组配置界面", c.currentScreen instanceof ConfigScreen); });
        step("创建测试世界", 0, c -> { c.setScreen(null); Worlds.create(c, "jinkra-autotest-" + System.currentTimeMillis()); });
        step("等待进入世界", 120, c -> { if (c.world == null || c.player == null || c.currentScreen != null) retry = true; });
        step("注入模拟事件", 90, c -> { prepare(); c.inGameHud.getChatHud().clear(false); injectSynthetic(); });
        step("打开聊天框", 15, c -> c.setScreen(new ChatScreen("")));
        step("截图并校验", 1, c -> { shot(c, "03_chat_simulated"); verifyChat(c); });
        step("配置界面", 15, c -> c.setScreen(new ConfigScreen(null, mod())));
        step("截图", 1, c -> shot(c, "04_config"));
        step("样式界面", 15, c -> c.setScreen(new StyleScreen(c.currentScreen, mod())));
        step("截图", 1, c -> shot(c, "05_style"));
        step("扫码登录界面", 60, c -> c.setScreen(new LoginScreen(null, mod())));
        step("截图", 1, c -> { shot(c, "06_login"); check("扫码登录取得二维码", !mod().account.qrUrl().isEmpty()); });
        step("小窗口布局 (GUI 426x240)", 15, c -> { c.setScreen(null); setScale(c, 3); c.setScreen(new ConfigScreen(null, mod())); });
        step("截图", 1, c -> shot(c, "07_config_small"));
        step("小窗口样式", 15, c -> c.setScreen(new StyleScreen(null, mod())));
        step("截图", 1, c -> shot(c, "08_style_small"));
        step("恢复缩放", 10, c -> { c.setScreen(null); setScale(c, 2); });
        // ---------- 抖音本地桥接：模拟 BarrageGrab 推送 ----------
        step("启动模拟抓取工具并连接桥接", 40, c -> {
            try { bridge = new FakeBridge(0); } catch (Exception e) { throw new IllegalStateException(e); }
            c.inGameHud.getChatHud().clear(false);
            mod().connect("bridge", "ws://127.0.0.1:" + bridge.port());
        });
        step("等待桥接连接", 0, c -> { if (bridge.clients() == 0 || !mod().connection("bridge").connected()) retry = true; });
        step("推送抖音消息", 90, c -> pushDouyin());
        step("打开聊天框", 15, c -> c.setScreen(new ChatScreen("")));
        step("截图并校验", 1, c -> { shot(c, "09_chat_douyin_bridge"); verifyBridge(c); });
        step("配置界面（桥接平台）", 15, c -> { mod().config.selectedPlatform = "bridge"; c.setScreen(new ConfigScreen(null, mod())); });
        step("截图", 1, c -> { shot(c, "10_config_bridge"); mod().config.selectedPlatform = "bilibili"; });
        if (!room.isEmpty()) {
            step("同时连接真实B站直播间", 600, c -> { c.setScreen(null); c.inGameHud.getChatHud().clear(false); mod().connect(room); });
            step("抖音同时推送", 20, c -> bridge.send(grab(3, "抖音观众", 0, "", "{\"Content\":\"B站和抖音一起看！\"}")));
            step("打开聊天框", 15, c -> c.setScreen(new ChatScreen("")));
            step("截图", 1, c -> {
                shot(c, "11_chat_multi_platform");
                check("真实直播间已连接（" + mod().connection.status() + "，" + mod().connection.diagnostics() + "）", mod().connection.status().equals("已连接"));
                List<String> lines = chat(c);
                check("真实直播间有消息显示到聊天框", lines.size() > 3);
                check("多平台同时连接时显示来源标识", String.join("\n", lines).contains("[B站]【") && String.join("\n", lines).contains("[抖音]【弹幕】抖音观众：B站和抖音一起看！"));
            });
        }
        // ---------- 扩展平台（其他模组通过 entrypoint 注册） ----------
        step("扩展平台注册与容错", 1, c -> {
            List<String> ids = mod().platforms().stream().map(p -> p.id()).toList();
            report.add("已注册平台：" + ids);
            check("扩展平台加载，异常/非法/重复的注册被忽略", ids.equals(List.of("bilibili", "bridge", "autotest")));
        });
        step("配置界面按钮切换平台", 10, c -> {
            mod().config.selectedPlatform = "bilibili";
            ConfigScreen screen = new ConfigScreen(null, mod());
            c.setScreen(screen);
            press(c, 0); press(c, 0);
            check("平台按钮循环切换到扩展平台", mod().config.selectedPlatform.equals("autotest"));
        });
        step("截图", 1, c -> shot(c, "12_config_extension"));
        step("连接扩展平台", 80, c -> { c.setScreen(null); c.inGameHud.getChatHud().clear(false); mod().connect("autotest", "频道A"); });
        step("打开聊天框", 15, c -> c.setScreen(new ChatScreen("")));
        step("截图并校验", 1, c -> {
            shot(c, "13_chat_extension");
            List<String> lines = chat(c);
            String all = String.join("\n", lines);
            report.add("扩展平台聊天框内容（" + lines.size() + " 行，新→旧）：");
            lines.forEach(line -> report.add("  | " + line));
            check("扩展平台消息带来源与勋章", all.contains("[扩展]【弹幕】[扩展团|4] 扩展用户：来自频道A的消息"));
            check("扩展平台礼物按增量合并为 x4", count(lines, "扩展土豪 赠送 火箭 x4个！") == 1);
            check("扩展平台自定义标识被清理并截断", all.contains("[自定义标签很长很]【关注】改标签用户 关注了主播"));
            check("越界分类与格式码行被丢弃", !all.contains("越界分类") && !all.contains("带格式码"));
            check("扩展连接返回 null 诊断不崩溃", mod().connection("autotest").diagnostics().isEmpty());
        });
        // ---------- 桥接自动重试 ----------
        step("桥接目标未启动时进入等待", 30, c -> {
            c.setScreen(null); mod().disconnect();
            mod().config.autoReconnect = true;
            try (java.net.ServerSocket probe = new java.net.ServerSocket(0)) { deadPort = probe.getLocalPort(); } catch (Exception e) { throw new IllegalStateException(e); }
            mod().connect("bridge", "ws://127.0.0.1:" + deadPort);
        });
        step("启动迟到的抓取工具", 0, c -> {
            check("目标未启动时状态为等待重试（" + mod().connection("bridge").status() + "）", mod().connection("bridge").status().startsWith("等待桥接"));
            try { lateBridge = new FakeBridge(deadPort); } catch (Exception e) { throw new IllegalStateException(e); }
            waited = 0;
        });
        step("等待自动连上", 0, c -> { if (!mod().connection("bridge").connected() && ++waited < 300) retry = true; });
        step("校验自动重连", 1, c -> {
            check("抓取工具晚启动后自动连上（约 " + waited * 5 / 20 + " 秒）", mod().connection("bridge").connected() && lateBridge.clients() > 0);
            lateBridge.send("{\"platform\":\"douyin\",\"type\":\"danmaku\",\"user\":\"重连后\",\"content\":\"消息正常\"}");
        });
        step("关闭抓取工具后的状态", 40, c -> lateBridge.close());
        step("校验断线重试", 1, c -> check("抓取工具关闭后转为等待重试（" + mod().connection("bridge").status() + "）", mod().connection("bridge").status().startsWith("等待桥接")));
        step("关闭自动重连时不重试", 40, c -> {
            mod().disconnect(); mod().config.autoReconnect = false;
            mod().connect("bridge", "ws://127.0.0.1:" + deadPort);
        });
        step("校验", 1, c -> {
            check("关闭自动重连时连接失败即断开（" + mod().connection("bridge").status() + "）", mod().connection("bridge").status().startsWith("断开："));
            mod().config.autoReconnect = true;
        });
        step("非法地址被拒绝", 1, c -> {
            mod().connect("bridge", "http://127.0.0.1:1");
            check("非法桥接地址不发起连接", mod().connection("bridge").status().startsWith("断开"));
        });
        step("断开全部", 20, c -> { c.setScreen(null); mod().disconnect(); mod().config.selectedPlatform = "bilibili"; mod().save(); });
        step("桥接断开后状态", 1, c -> {
            check("断开后桥接状态为断开", mod().connection("bridge").status().equals("断开"));
            bridge.close();
        });
        step("写出结果并退出", 0, c -> { finish(); c.scheduleStop(); });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (index >= steps.size()) return;
            if (wait-- > 0) return;
            Step step = steps.get(index);
            retry = false;
            try {
                step.action.accept(client);
                if (retry) { wait = 5; return; } // 条件未满足，稍后重试本步骤
                index++; wait = step.waitAfter;
            } catch (Throwable t) {
                failures++; report.add("ERROR " + step.name + "：" + t);
                index = steps.size() - 1; wait = 0;
            }
        });
    }

    private JinkraClient mod() { return JinkraClient.instance(); }
    private void prepare() {
        ModConfig config = mod().config;
        for (ModConfig.MessageStyle style : config.styles) style.enabled = true; // 截图展示全部分类
        config.giftMergeSeconds = 3; config.showMedal = true; config.filterDanmaku = false; config.giftMessages = true;
        mod().save();
    }
    private void setScale(MinecraftClient c, int scale) { c.options.getGuiScale().setValue(scale); c.onResolutionChanged(); }

    // ---------- 模拟事件 ----------
    private void injectSynthetic() {
        JinkraClient m = mod();
        m.accept(danmaku(1001, "路过的观众", 0, "主播晚上好！今天玩什么？", new Object[]{21, "粉丝团", "主播", 6067450}, false), 42);
        m.accept(danmaku(2002, "房管小助手", 1, "欢迎大家，文明发言哦", null, false), 42);
        m.accept(danmaku(42, "主播本人", 0, "今天一起来生存！", null, false), 42);
        m.accept(danmaku(1003, "表情包达人", 0, "打call", new Object[]{8, "小鹿", "主播", 1725515}, true), 42);
        m.accept(danmaku(0, "张**", 0, "匿名下名字会被打码", null, false), 42);
        m.accept(json("{\"cmd\":\"SUPER_CHAT_MESSAGE\",\"data\":{\"price\":30,\"message\":\"主播加油！\",\"user_info\":{\"uname\":\"SC用户\"}}}"), 42);
        // 连击：同一份礼物 5 次点击（V2）+ 旧版事件重复下发同样 5 次 → 合并去重后应显示 x5
        for (int i = 0; i < 5; i++) {
            m.accept(giftV2("连击用户", "小花花", 1), 42);
            m.accept(json("{\"cmd\":\"SEND_GIFT\",\"data\":{\"uname\":\"连击用户\",\"giftName\":\"小花花\",\"num\":1}}"), 42);
        }
        m.accept(giftV2("土豪", "小电视飞船", 1), 42);
        m.accept(json("{\"cmd\":\"GUARD_BUY\",\"data\":{\"username\":\"舰长大佬\",\"guard_level\":3}}"), 42);
        m.accept(interact("新来的观众", 1, "粉丝团", 5), 42);
        m.accept(interact("关注者", 2, "", 0), 42);
        m.accept(interact("分享者", 3, "", 0), 42);
        m.accept(json("{\"cmd\":\"LIKE_INFO_V3_CLICK\",\"data\":{\"uname\":\"点赞的人\",\"like_text\":\"为主播点赞了\"}}"), 42);
        m.accept(json("{\"cmd\":\"LIVE\",\"roomid\":1}"), 42);
        m.accept(json("{\"cmd\":\"LIVE\",\"roomid\":1}"), 42); // 重复开播事件应只显示一次
    }
    private void verifyChat(MinecraftClient c) {
        List<String> lines = chat(c);
        String all = String.join("\n", lines);
        report.add("聊天框内容（" + lines.size() + " 行，新→旧）：");
        lines.forEach(line -> report.add("  | " + line));
        check("普通弹幕带粉丝勋章", all.contains("【弹幕】[粉丝团|21] 路过的观众：主播晚上好！今天玩什么？"));
        check("房管身份", all.contains("【房管】房管小助手：欢迎大家，文明发言哦"));
        check("主播身份", all.contains("【主播】主播本人：今天一起来生存！"));
        check("表情包弹幕标注", all.contains("表情包达人：[表情]打call"));
        check("SuperChat", all.contains("【SuperChat ¥30】SC用户：主播加油！"));
        check("礼物连击合并+跨事件去重为 x5（且只有一条）", count(lines, "连击用户 赠送 小花花 x5个！") == 1 && !all.contains("小花花 x1") && !all.contains("小花花 x10"));
        check("普通礼物", all.contains("【礼物】土豪 赠送 小电视飞船 x1个！"));
        check("大航海", all.contains("【大航海】舰长大佬 开通舰长！"));
        check("进场（V2 protobuf）带勋章", all.contains("【进场】[粉丝团|5] 新来的观众 进入直播间"));
        check("关注", all.contains("【关注】关注者 关注了主播"));
        check("分享", all.contains("【分享】分享者 分享了直播间"));
        check("点赞", all.contains("【点赞】点赞的人 为主播点赞了"));
        check("开播提示去重（只一条）", count(lines, "直播间开播了！") == 1);
        check("匿名打码提示", all.contains("匿名连接时B站会隐藏部分用户名"));
    }
    /** 按 BarrageGrab 的推送格式构造一条消息。extra 为追加到 Data 中的 JSON 字段（不含花括号以外内容）。 */
    private static String grab(int type, String nick, int clubLevel, String clubName, String extraData) {
        JsonObject user = new JsonObject();
        user.addProperty("Id", 1234567); user.addProperty("NickName", nick); user.addProperty("Level", 10);
        JsonObject club = new JsonObject(); club.addProperty("ClubName", clubName); club.addProperty("Level", clubLevel);
        user.add("FansClub", club);
        JsonObject data = JsonParser.parseString(extraData).getAsJsonObject();
        data.addProperty("MsgId", 7000000000000000000L + type); data.add("User", user); data.addProperty("RoomId", 7300000000000000000L);
        JsonObject root = new JsonObject(); root.addProperty("Type", type); root.add("Data", data);
        return root.toString();
    }
    private void pushDouyin() {
        bridge.send(grab(1, "抖音新观众", 3, "小熊团", "{\"Content\":\"抖音新观众 来了\",\"MemberCount\":1234}"));
        bridge.send(grab(2, "抖音粉丝", 0, "", "{\"Content\":\"抖音粉丝 关注了主播\"}"));
        bridge.send(grab(3, "抖音观众", 12, "小熊团", "{\"Content\":\"主播好！从抖音来的\"}"));
        bridge.send(grab(3, "§c伪造颜色", 0, "", "{\"Content\":\"§a不应变色\"}"));
        bridge.send(grab(4, "点赞狂魔", 0, "", "{\"Content\":\"为主播点赞了\",\"Count\":15,\"Total\":418060}"));
        // 抖音连击：同一连击多次推送，RepeatCount 为累计值 → 合并后应显示 x5（而不是 1+2+3+4+5=15）
        for (int i = 1; i <= 5; i++)
            bridge.send(grab(5, "抖音大佬", 0, "", "{\"GiftId\":463,\"GiftName\":\"小心心\",\"GiftCount\":1,\"RepeatCount\":" + i + ",\"DiamondCount\":1}"));
        bridge.send(grab(5, "抖音土豪", 0, "", "{\"GiftId\":1,\"GiftName\":\"嘉年华\",\"GiftCount\":1,\"RepeatCount\":0,\"DiamondCount\":30000}"));
        bridge.send(grab(6, "抖音分享者", 0, "", "{\"Content\":\"分享了直播间\"}"));
        bridge.send(grab(7, "", 0, "", "{\"OnlineUserCount\":100}")); // 统计类：应忽略
        bridge.send("不是JSON的数据"); // 异常数据：应忽略且不影响后续
        // Data 被再次编码为字符串的变体
        JsonObject wrapped = new JsonObject(); wrapped.addProperty("Type", 3);
        wrapped.addProperty("Data", JsonParser.parseString(grab(3, "字符串Data", 0, "", "{\"Content\":\"兼容嵌套字符串\"}")).getAsJsonObject().get("Data").toString());
        bridge.send(wrapped.toString());
        // 通用格式（其他抓取工具/快手等）
        bridge.send("{\"platform\":\"kuaishou\",\"type\":\"danmaku\",\"user\":\"快手用户\",\"content\":\"通用格式也能接\"}");
        bridge.send(grab(8, "", 0, "", "{\"Content\":\"直播已结束\"}"));
    }
    private void verifyBridge(MinecraftClient c) {
        List<String> lines = chat(c);
        String all = String.join("\n", lines);
        report.add("桥接聊天框内容（" + lines.size() + " 行，新→旧）：");
        lines.forEach(line -> report.add("  | " + line));
        check("桥接已连接（" + mod().connection("bridge").status() + "，" + mod().connection("bridge").diagnostics() + "）", mod().connection("bridge").connected());
        check("抖音弹幕带粉丝团勋章", all.contains("[抖音]【弹幕】[小熊团|12] 抖音观众：主播好！从抖音来的"));
        check("抖音进场", all.contains("[抖音]【进场】[小熊团|3] 抖音新观众 进入直播间"));
        check("抖音关注", all.contains("[抖音]【关注】抖音粉丝 关注了主播"));
        check("抖音点赞数", all.contains("[抖音]【点赞】点赞狂魔 为主播点赞了 x15"));
        check("抖音连击按累计值合并为 x5（只一条）", count(lines, "抖音大佬 赠送 小心心 x5个！") == 1 && !all.contains("小心心 x15"));
        check("抖音普通礼物", all.contains("[抖音]【礼物】抖音土豪 赠送 嘉年华 x1个！"));
        check("抖音分享", all.contains("[抖音]【分享】抖音分享者 分享了直播间"));
        check("下播提示", all.contains("[抖音]【直播】直播已结束"));
        check("过滤 § 格式码", all.contains("伪造颜色：不应变色") && !all.contains("§"));
        check("Data 为字符串的变体", all.contains("字符串Data：兼容嵌套字符串"));
        check("通用格式按平台加标识", all.contains("[快手]【弹幕】快手用户：通用格式也能接"));
        check("统计类与异常数据被忽略", !all.contains("OnlineUserCount") && !all.contains("不是JSON"));
    }
    /** 按下当前界面第 index 个按钮。 */
    private static void press(MinecraftClient c, int index) {
        List<net.minecraft.client.gui.widget.ButtonWidget> buttons = c.currentScreen.children().stream()
            .filter(e -> e instanceof net.minecraft.client.gui.widget.ButtonWidget).map(e -> (net.minecraft.client.gui.widget.ButtonWidget) e).toList();
        buttons.get(index).onPress();
    }
    private static int count(List<String> lines, String text) { int n = 0; for (String l : lines) if (l.contains(text)) n++; return n; }
    @SuppressWarnings("unchecked")
    private static List<String> chat(MinecraftClient c) {
        try {
            ChatHud hud = c.inGameHud.getChatHud();
            Field field = ChatHud.class.getDeclaredField("messages");
            field.setAccessible(true);
            List<Object> messages = (List<Object>) field.get(hud);
            List<String> result = new ArrayList<>();
            for (Object line : messages) result.add(((net.minecraft.text.Text) line.getClass().getMethod("content").invoke(line)).getString());
            return result;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("读取聊天框失败", e); }
    }

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }
    private static JsonObject danmaku(long uid, String name, int admin, String text, Object[] medal, boolean sticker) {
        JsonArray meta = new JsonArray();
        for (int i = 0; i < 13; i++) meta.add(0);
        meta.set(12, new JsonPrimitive(sticker ? 1 : 0));
        if (sticker) { JsonObject emoticon = new JsonObject(); emoticon.addProperty("emoticon_unique", "test"); meta.add(emoticon); } else meta.add("{}");
        JsonArray user = new JsonArray(); user.add(uid); user.add(name); user.add(admin);
        JsonArray medalArray = new JsonArray();
        if (medal != null) { medalArray.add((Integer) medal[0]); medalArray.add((String) medal[1]); medalArray.add((String) medal[2]); medalArray.add(1); medalArray.add((Integer) medal[3]); }
        JsonArray info = new JsonArray(); info.add(meta); info.add(text); info.add(user); info.add(medalArray);
        JsonObject root = new JsonObject(); root.addProperty("cmd", "DANMU_MSG"); root.add("info", info);
        return root;
    }
    private static JsonObject giftV2(String user, String gift, long count) {
        try {
            ByteArrayOutputStream item = new ByteArrayOutputStream(); CodedOutputStream io = CodedOutputStream.newInstance(item);
            io.writeInt64(1, 1); io.writeString(2, gift); io.writeInt64(3, count); io.flush();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); CodedOutputStream out = CodedOutputStream.newInstance(bytes);
            out.writeString(2, user); out.writeByteArray(10, item.toByteArray()); out.flush();
            return pb("SEND_GIFT_V2", bytes.toByteArray());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static JsonObject interact(String user, int type, String medal, int level) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); CodedOutputStream out = CodedOutputStream.newInstance(bytes);
            out.writeString(2, user); out.writeInt32(5, type);
            if (!medal.isEmpty()) {
                ByteArrayOutputStream m = new ByteArrayOutputStream(); CodedOutputStream mo = CodedOutputStream.newInstance(m);
                mo.writeInt64(1, 42); mo.writeInt32(2, level); mo.writeString(3, medal); mo.writeInt32(4, 0x5C7CFA); mo.flush();
                out.writeByteArray(9, m.toByteArray());
            }
            out.flush();
            return pb("INTERACT_WORD_V2", bytes.toByteArray());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static JsonObject pb(String cmd, byte[] bytes) {
        JsonObject data = new JsonObject(); data.addProperty("pb", Base64.getEncoder().encodeToString(bytes));
        JsonObject root = new JsonObject(); root.addProperty("cmd", cmd); root.add("data", data); return root;
    }

    // ---------- 结果 ----------
    private void check(String name, boolean ok) { if (!ok) failures++; report.add((ok ? "PASS " : "FAIL ") + name); }
    private void shot(MinecraftClient c, String name) {
        ScreenshotRecorder.saveScreenshot(c.runDirectory, name + ".png", c.getFramebuffer(), message -> { });
        report.add("截图 " + name + ".png");
    }
    private void finish() {
        report.add(failures == 0 ? "RESULT PASS" : "RESULT FAIL (" + failures + ")");
        try { Files.writeString(MinecraftClient.getInstance().runDirectory.toPath().resolve("autotest-result.txt"), String.join("\n", report) + "\n", StandardCharsets.UTF_8); }
        catch (Exception e) { JinkraClient.LOG.error("写出测试结果失败", e); }
    }
}
