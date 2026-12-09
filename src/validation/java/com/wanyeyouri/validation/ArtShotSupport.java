package com.wanyeyouri.validation;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 实机美术验收的共享脚手架：世界自举、命令、截图、断言、结果 JSON。
 *
 * <p>判定契约（与 Arsenal_Graft 的无头验收一致，方便同一套流程复用）：
 * {@code run/validation/<场景>.json} 必须 {@code status=PASS} 且 {@code completion=true}，
 * 且每条 {@code checks[].passed=true}。空断言不算通过。</p>
 */
public final class ArtShotSupport {
    public static final Logger LOG = LoggerFactory.getLogger("wanYeArtShot");
    private static final Map<String, List<Map<String, Object>>> CHECKS = new LinkedHashMap<>();
    private static final AtomicInteger PENDING_SHOTS = new AtomicInteger();
    private static final List<String> SHOT_NAMES = new ArrayList<>();

    private ArtShotSupport() {
    }

    public static void check(String scenario, String name, boolean passed, String detail) {
        CHECKS.computeIfAbsent(scenario, ignored -> new ArrayList<>())
                .add(Map.of("name", name, "passed", passed, "detail", detail));
        LOG.info("[{}] {} {}: {}", scenario, passed ? "PASS" : "FAIL", name, detail);
    }

    public static void fail(Minecraft mc, String scenario, String reason) {
        LOG.error("[{}] FAILED: {}", scenario, reason);
        check(scenario, "failure", false, reason);
        writeResult(mc, scenario, false, reason);
    }

    public static void complete(Minecraft mc, String scenario, String scope) {
        writeResult(mc, scenario, true, scope);
    }

    /** 截图写入 {@code <gameDir>/screenshots/<name>.png}，先清旧文件防假通过，再登记异步写入。 */
    public static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        try {
            Files.deleteIfExists(mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png"));
        } catch (IOException ignored) {
        }
        PENDING_SHOTS.incrementAndGet();
        SHOT_NAMES.add(name);
        Screenshot.grab(mc.gameDirectory, name + ".png", target, msg -> {
            LOG.info("[shot] {}", msg.getString());
            PENDING_SHOTS.decrementAndGet();
        });
    }

    public static int pendingShots() {
        return PENDING_SHOTS.get();
    }

    public static List<String> shotNames() {
        return SHOT_NAMES;
    }

    /** 客户端命令（走连接，等价于玩家在聊天栏输入）。 */
    public static void command(Minecraft mc, String command) {
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    /** 服务端命令（权限 4，不依赖存档开作弊）。 */
    public static void serverCommand(Minecraft mc, String command) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
        }
    }

    /** 自建验收存档（创造/和平/开命令），固定种子保证可复现。 */
    public static void createFreshWorld(Minecraft mc, String worldName, long seed) {
        LevelSettings settings = new LevelSettings(
                worldName, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(
                worldName, settings, new WorldOptions(seed, false, false),
                WorldPresets::createNormalWorldDimensions, new TitleScreen());
    }

    /** 按掉挡在进世界前面的确认框（实验性设置/备份提醒）。 */
    public static boolean confirmProceedButton(Minecraft mc) {
        if (mc.screen == null) {
            return false;
        }
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof Button button && isProceed(button)) {
                button.onPress();
                return true;
            }
        }
        return false;
    }

    private static boolean isProceed(Button button) {
        String label = button.getMessage().getString();
        return label.equals(CommonComponents.GUI_PROCEED.getString())
                || label.equals(CommonComponents.GUI_CONTINUE.getString())
                || label.equals(CommonComponents.GUI_YES.getString())
                || label.equals(Component.translatable("selectWorld.backupJoinSkipButton").getString());
    }

    private static synchronized void writeResult(Minecraft mc, String scenario, boolean completed, String scope) {
        List<Map<String, Object>> checks = CHECKS.getOrDefault(scenario, List.of());
        boolean passed = completed && !checks.isEmpty()
                && checks.stream().allMatch(c -> Boolean.TRUE.equals(c.get("passed")));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scenario", scenario);
        result.put("status", passed ? "PASS" : "FAIL");
        result.put("completion", completed);
        result.put("scope", scope);
        result.put("checks", checks);
        result.put("screenshots", SHOT_NAMES);
        result.put("timestamp", java.time.Instant.now().toString());
        try {
            Path dir = mc.gameDirectory.toPath().resolve("validation");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(scenario + ".json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("无法写入实机验收结果", e);
        }
        LOG.info("[{}] RESULT={} completion={} checks={} shots={}", scenario,
                passed ? "PASS" : "FAIL", completed, checks.size(), SHOT_NAMES.size());
    }
}
