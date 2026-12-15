package dev.jinkra.danmaku.test;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

final class Worlds {
    private Worlds() {}
    static void create(MinecraftClient client, String name) {
        LevelInfo info = new LevelInfo(name, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), DataConfiguration.SAFE_MODE);
        client.createIntegratedServerLoader().createAndStart(name, info, new GeneratorOptions(20261215L, false, false), WorldPresets::createDemoOptions, new net.minecraft.client.gui.screen.TitleScreen());
    }
}
