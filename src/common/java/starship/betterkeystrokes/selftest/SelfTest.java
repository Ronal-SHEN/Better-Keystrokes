package starship.betterkeystrokes.selftest;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.BetterKeystrokes;
import starship.betterkeystrokes.compat.Compat;
import starship.betterkeystrokes.compat.InputCompat;
import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.input.KeyGroups;
import starship.betterkeystrokes.input.StrokeRecorder;
import starship.betterkeystrokes.mixin.KeyboardHandlerInvoker;
import starship.betterkeystrokes.mixin.MouseHandlerInvoker;
import starship.betterkeystrokes.model.EnvEvent;
import starship.betterkeystrokes.model.Group;
import starship.betterkeystrokes.model.KeyGroup;
import starship.betterkeystrokes.model.Row;
import starship.betterkeystrokes.model.Stroke;
import starship.betterkeystrokes.render.Glyphs;
import starship.betterkeystrokes.render.StrokeText;
import starship.betterkeystrokes.screen.BKConfigScreen;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.locale.Language;
import net.minecraft.client.gui.components.CycleButton;
import starship.betterkeystrokes.screen.PreviewData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * End-to-end test, enabled with {@code -Dbetterkeystrokes.selftest=true} (Gradle task {@code runE2e}).
 * <p>
 * It creates a flat survival world, feeds key and mouse events through the game's own
 * {@code KeyboardHandler} / {@code MouseHandler} callbacks (so vanilla reacts to them too: the
 * player really walks, jumps and attacks), makes the server hurt / knock back / burn / heal / kill
 * the player, drags the overlay in the settings screen, takes screenshots and writes
 * {@code bk-e2e/report.txt} with a PASS / FAIL line per check, then quits the game.
 */
public final class SelfTest {
    private static final String WORLD = "bk-e2e";
    private static Scenario scenario;

    private SelfTest() {
    }

    /**
     * {@code -Dbetterkeystrokes.selftest=true}: scripted input through the game's input handlers.
     * {@code -Dbetterkeystrokes.selftest=os}: waits for real OS input from {@code tools/os_input.swift}.
     */
    public static void initIfEnabled() {
        String mode = System.getProperty("betterkeystrokes.selftest", "");
        if (mode.equals("true") || mode.equals("os")) {
            BetterKeystrokes.LOGGER.info("[BK-E2E] self test enabled, mode {}", mode);
            scenario = new Scenario(mode.equals("os"));
            StrokeRecorder.addListener(scenario.recorded::add);
        }
    }

    public static void tick(Minecraft mc) {
        if (scenario != null) {
            scenario.tick(mc);
        }
    }

    private static final class Scenario {
        private record Step(String name, Predicate<Minecraft> ready, int timeoutTicks, Consumer<Minecraft> action, int waitAfter) {
        }

        final List<Stroke> recorded = new ArrayList<>();
        private int groupStart;
        private final List<Step> steps = new ArrayList<>();
        private final List<String> report = new ArrayList<>();
        private int index;
        private int wait;
        private int waited;
        private int failures;
        private Path outDir;
        private float posBeforeDragX;
        private String historyViaButton = "";
        private final List<Integer> previewWidths = new ArrayList<>();
        private List<Row> savedRows = List.of();
        private float posBeforeDragY;
        private long fadeStart;
        /** Keys of the long run: harmless in survival (no screen opens). */
        private static final int[] RUN_KEYS = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C,
                InputConstants.KEY_V, InputConstants.KEY_B, InputConstants.KEY_N, InputConstants.KEY_M, InputConstants.KEY_J};
        private long hitsBefore;
        private float healthBefore;
        private int strokesBeforeChat;
        private boolean defaultsOk;
        private String defaultsDetail = "";
        /** Set by a step to continue with verify / finish / quit. */
        private boolean skipToEnd;

        private final boolean osInput;

        Scenario(boolean osInput) {
            this.osInput = osInput;
            if (osInput) {
                buildOsInput();
            } else {
                build();
            }
        }

        // ------------------------------------------------------------------ script

        /** World creation and settings shared by both modes. */
        private void buildWorld() {
            waitFor("game loaded", mc -> !Compat.hasOverlay(mc) && Compat.screen(mc) != null, 2400);
            then("create world", mc -> {
                mc.options.tutorialStep = TutorialSteps.NONE; // no tutorial toasts over the screenshots
                deleteRecursively(mc.gameDirectory.toPath().resolve("bk-e2e"));
                createWorld(mc);
            }, 0);
            waitFor("in world", mc -> mc.player != null && mc.level != null && Compat.screen(mc) == null, 2400);
            then("setup", mc -> {
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = TutorialSteps.NONE;
                BKConfig.reset();
                BKConfig cfg = BKConfig.get();
                defaultsDetail = String.format("hit=%s rows=%d newRow=%dms perLine=%d fade=%dms historyKey=%s configKey=%s",
                        cfg.showHit, cfg.maxRows, cfg.newRowAfterMs, cfg.maxGroupsPerRow, cfg.fadeAfterMs,
                        cfg.historyKey, BetterKeystrokes.OPEN_CONFIG.getDefaultKey().getName());
                defaultsOk = cfg.showHit && cfg.maxRows == 1
                        && cfg.getHistoryKey().equals(InputConstants.UNKNOWN)
                        && BetterKeystrokes.OPEN_CONFIG.getDefaultKey().equals(InputConstants.UNKNOWN)
                        && cfg.newRowAfterMs <= 150 && cfg.maxGroupsPerRow <= 6 && cfg.fadeAfterMs <= 2500;
                // screenshot friendly: all sequences stay visible, left side, more rows
                cfg.posX = 0.02f;
                cfg.posY = 0.80f;
                cfg.align = BKConfig.Align.LEFT;
                cfg.fadeAfterMs = 60_000;
                // the hotkeys are unbound by default; bind them as a player would (settings screen / Controls)
                bindHistoryKey();
                BetterKeystrokes.OPEN_CONFIG.setKey(InputCompat.keyboard(InputConstants.KEY_K));
                KeyMapping.resetMapping();
                server(mc, "time set noon");
                server(mc, "weather clear");
                server(mc, "gamemode survival @a");
                server(mc, "execute as @p at @s run tp @s ~ ~ ~ 0 25");
                server(mc, "execute as @p at @s run summon minecraft:husk ^-2 ^ ^4 {NoAI:1b,PersistenceRequired:1b,Silent:1b}");
                server(mc, "execute as @p at @s run summon minecraft:husk ^2 ^ ^4 {NoAI:1b,PersistenceRequired:1b,Silent:1b}");
            }, 60);
            then("clear", mc -> {
                StrokeRecorder.clear();
                recorded.clear();
                verifyTextFormat();
            }, 2);
        }

        private void build() {
            buildWorld();

            // Sequences: bursts of input one tick (50ms) apart; pauses of 8 ticks end them.
            // 1) sprint-jump-crit: [Ctrl W] + Space + LMB, W stays held (drawn highlighted)
            then("combo 1: Ctrl+W", mc -> {
                key(mc, InputConstants.KEY_LCONTROL, InputConstants.PRESS);
                key(mc, InputConstants.KEY_W, InputConstants.PRESS);
            }, 1);
            then("combo 1: Space", mc -> key(mc, InputConstants.KEY_SPACE, InputConstants.PRESS), 1);
            then("combo 1: LMB", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
                key(mc, InputConstants.KEY_LCONTROL, InputConstants.RELEASE);
                key(mc, InputConstants.KEY_SPACE, InputConstants.RELEASE);
            }, 1);
            then("combo 1: release LMB", mc -> mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE), 8);
            // 2) strafing: A + D + A
            then("combo 2: A", mc -> key(mc, InputConstants.KEY_A, InputConstants.PRESS), 1);
            then("combo 2: D", mc -> {
                key(mc, InputConstants.KEY_A, InputConstants.RELEASE);
                key(mc, InputConstants.KEY_D, InputConstants.PRESS);
            }, 1);
            then("combo 2: A again", mc -> {
                key(mc, InputConstants.KEY_D, InputConstants.RELEASE);
                key(mc, InputConstants.KEY_A, InputConstants.PRESS);
            }, 1);
            then("combo 2: release", mc -> key(mc, InputConstants.KEY_A, InputConstants.RELEASE), 8);
            // 3) RMB + 2 + wheel down x3 + wheel up
            then("combo 3: RMB", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE);
            }, 1);
            then("combo 3: 2", mc -> {
                key(mc, InputConstants.KEY_2, InputConstants.PRESS);
                key(mc, InputConstants.KEY_2, InputConstants.RELEASE);
            }, 1);
            then("combo 3: wheel down x3", mc -> {
                scroll(mc, -1);
                scroll(mc, -1);
                scroll(mc, -1);
            }, 1);
            then("combo 3: wheel up", mc -> scroll(mc, 1), 8);
            // 4) a mob hit: one Hit
            then("hit by husk", mc -> server(mc,
                    "damage @p 2 minecraft:mob_attack by @e[type=minecraft:husk,limit=1,sort=nearest]"), 8);
            // 5) side buttons
            then("combo 5: mouse 4", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_4, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_4, InputConstants.RELEASE);
            }, 1);
            then("combo 5: mouse 5", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_5, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_5, InputConstants.RELEASE);
            }, 8);
            // 6) eight keys in a row: a sequence never grows past one line (6 by default)
            for (int k : RUN_KEYS) {
                then("run: key " + k, mc -> {
                    key(mc, k, InputConstants.PRESS);
                    key(mc, k, InputConstants.RELEASE);
                }, 1);
            }
            then("settle", mc -> { }, 6);
            then("verify sequences", mc -> verifySequences(), 1);

            // a new sequence starts: the previous one (M + J) fades out while Q fades in
            then("transition: Q", mc -> {
                key(mc, InputConstants.KEY_Q, InputConstants.PRESS);
                key(mc, InputConstants.KEY_Q, InputConstants.RELEASE);
            }, 4);
            then("screenshot transition", mc -> screenshot(mc, "00-new-sequence-old-fading"), 20);

            // showcase for the screenshots: [Ctrl W] + Space + LMB + wheel x2 + RMB + mouse 5, W held
            then("showcase: Ctrl+W", mc -> {
                key(mc, InputConstants.KEY_LCONTROL, InputConstants.PRESS);
                key(mc, InputConstants.KEY_W, InputConstants.PRESS);
                key(mc, InputConstants.KEY_LCONTROL, InputConstants.RELEASE);
            }, 1);
            then("showcase: Space", mc -> {
                key(mc, InputConstants.KEY_SPACE, InputConstants.PRESS);
                key(mc, InputConstants.KEY_SPACE, InputConstants.RELEASE);
            }, 1);
            then("showcase: LMB", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
            }, 1);
            then("showcase: wheel x2", mc -> {
                scroll(mc, -1);
                scroll(mc, -1);
            }, 1);
            then("showcase: RMB", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE);
            }, 1);
            then("showcase: mouse 5", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_5, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_5, InputConstants.RELEASE);
            }, 3);
            then("check only one sequence plus a fading one", mc -> {
                List<Row> rows = StrokeRecorder.rows();
                check("at most the current sequence and one fading sequence", rows.size() <= 2
                        && (rows.size() < 2 || rows.getFirst().expireNanos > 0), rows.size() + " rows");
            }, 15);
            then("screenshot keys", mc -> screenshot(mc, "01-keys"), 4);
            then("release W", mc -> key(mc, InputConstants.KEY_W, InputConstants.RELEASE), 10);

            // dying is never shown
            then("kill", mc -> server(mc, "kill @p"), 25);
            then("screenshot death screen", mc -> screenshot(mc, "05-death-screen"), 4);
            then("respawn", mc -> {
                if (mc.player != null) {
                    mc.player.respawn();
                }
                Compat.setScreen(mc, null);
            }, 40);

            // chat typing must not be recorded, opening chat is
            then("press T", mc -> {
                key(mc, InputConstants.KEY_T, InputConstants.PRESS);
                key(mc, InputConstants.KEY_T, InputConstants.RELEASE);
            }, 5);
            then("type in chat", mc -> {
                strokesBeforeChat = recorded.size();
                check("chat screen opened by T", Compat.screen(mc) instanceof ChatScreen, String.valueOf(Compat.screen(mc)));
                for (int k : new int[]{InputConstants.KEY_H, InputConstants.KEY_I, InputConstants.KEY_SPACE}) {
                    key(mc, k, InputConstants.PRESS);
                    key(mc, k, InputConstants.RELEASE);
                }
            }, 3);
            then("close chat", mc -> {
                check("typing in chat is not recorded", recorded.size() == strokesBeforeChat,
                        (recorded.size() - strokesBeforeChat) + " strokes recorded while typing");
                Compat.setScreen(mc, null);
            }, 5);
            // inventory: E opens it, clicks inside are recorded (container screen), E closes
            then("press E", mc -> {
                key(mc, InputConstants.KEY_E, InputConstants.PRESS);
                key(mc, InputConstants.KEY_E, InputConstants.RELEASE);
            }, 5);
            then("click in inventory", mc -> {
                check("inventory opened by E", Compat.screen(mc) instanceof InventoryScreen, String.valueOf(Compat.screen(mc)));
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
            }, 4);
            then("screenshot inventory", mc -> screenshot(mc, "07-inventory"), 4);
            then("close inventory", mc -> {
                key(mc, InputConstants.KEY_E, InputConstants.PRESS);
                key(mc, InputConstants.KEY_E, InputConstants.RELEASE);
            }, 10);

            // settings screen: open with K, drag the preview, close
            then("press K", mc -> {
                key(mc, InputConstants.KEY_K, InputConstants.PRESS);
                key(mc, InputConstants.KEY_K, InputConstants.RELEASE);
            }, 10);
            then("screenshot config", mc -> {
                check("K opens the settings screen", Compat.screen(mc) instanceof BKConfigScreen, String.valueOf(Compat.screen(mc)));
                screenshot(mc, "08-config-screen");
            }, 4);
            then("drag the preview", mc -> {
                if (!(Compat.screen(mc) instanceof BKConfigScreen screen)) {
                    check("settings screen open for dragging", false, String.valueOf(Compat.screen(mc)));
                    return;
                }
                posBeforeDragX = BKConfig.get().posX;
                posBeforeDragY = BKConfig.get().posY;
                var b = screen.previewBounds();
                double x = (b.x0() + b.x1()) / 2.0, y = (b.y0() + b.y1()) / 2.0;
                MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                screen.mouseClicked(new MouseButtonEvent(x, y, left), false);
                screen.mouseDragged(new MouseButtonEvent(x + 60, y + 50, left), 60, 50);
                screen.mouseReleased(new MouseButtonEvent(x + 60, y + 50, left));
            }, 3);
            then("screenshot dragged", mc -> {
                BKConfig cfg = BKConfig.get();
                check("dragging the preview in the settings screen moves the overlay",
                        cfg.posX > posBeforeDragX && cfg.posY > posBeforeDragY,
                        String.format("(%.3f, %.3f) -> (%.3f, %.3f)", posBeforeDragX, posBeforeDragY, cfg.posX, cfg.posY));
                screenshot(mc, "09-config-dragged");
            }, 4);

            // ---- settings screen controls
            then("settings: on / off colours, key category", mc -> {
                BKConfigScreen screen = (BKConfigScreen) Compat.screen(mc);
                String colours = toggleColours(screen);
                check("toggle values coloured (ON green / OFF red), labels uncoloured",
                        colours.contains("ON=green") && !colours.contains("label=green") && !colours.contains("label=red"), colours);
                boolean registered;
                try {
                    var f = KeyMapping.Category.class.getDeclaredField("SORT_ORDER");
                    f.setAccessible(true);
                    registered = ((List<?>) f.get(null)).contains(BetterKeystrokes.CATEGORY);
                } catch (ReflectiveOperationException e) {
                    registered = false;
                }
                List<String> ours = Stream.of(mc.options.keyMappings).map(KeyMapping::getName)
                        .filter(n -> n.startsWith("key.betterkeystrokes")).toList();
                check("open-settings key in its own registered category, unbound by default; no history key in Controls",
                        registered && BetterKeystrokes.OPEN_CONFIG.getCategory().equals(BetterKeystrokes.CATEGORY)
                                && !BetterKeystrokes.CATEGORY.equals(KeyMapping.Category.MISC)
                                && BetterKeystrokes.OPEN_CONFIG.getDefaultKey().equals(InputConstants.UNKNOWN)
                                && ours.equals(List.of("key.betterkeystrokes.config"))
                                && Language.getInstance().has("key.category.betterkeystrokes.main"),
                        "registered=" + registered + " mappings=" + ours);
                List<String> missing = Stream.of("config.tick_brackets.tooltip", "config.keys_movement.tooltip",
                                "config.keys_hotbar.tooltip", "config.keys_function.tooltip", "config.keys_other.tooltip",
                                "config.history_key.tooltip", "config.highlight_keys", "config.highlight_keys.tooltip",
                                "config.highlight_keys.count", "config.highlight_keys.list", "config.highlight_keys.add",
                                "config.highlight_keys.none", "config.highlight_add.tooltip", "config.highlight_remove.tooltip")
                        .map(k -> "betterkeystrokes." + k).filter(k -> !Language.getInstance().has(k)).toList();
                check("new settings have their texts", missing.isEmpty(), missing.toString());
            }, 1);
            then("settings: bind history key to H", mc -> {
                clickButton(Compat.screen(mc), "betterkeystrokes.config.history_key");
                key(mc, InputConstants.KEY_H, InputConstants.PRESS);
                key(mc, InputConstants.KEY_H, InputConstants.RELEASE);
            }, 2);
            then("settings: bind history key back to Left Alt", mc -> {
                historyViaButton = BKConfig.get().historyKey;
                clickButton(Compat.screen(mc), "betterkeystrokes.config.history_key");
                key(mc, InputConstants.KEY_LALT, InputConstants.PRESS);
                key(mc, InputConstants.KEY_LALT, InputConstants.RELEASE);
            }, 2);
            then("settings: highlight + W", mc -> {
                check("history key button binds the pressed key (H, then Left Alt)",
                        historyViaButton.equals(InputCompat.keyboard(InputConstants.KEY_H).getName())
                                && BKConfig.get().getHistoryKey().equals(InputCompat.keyboard(InputConstants.KEY_LALT))
                                && Compat.screen(mc) instanceof BKConfigScreen,
                        historyViaButton + " -> " + BKConfig.get().historyKey);
                BKConfig.get().highlightKeys.clear();
                clickLiteral(Compat.screen(mc), "+");
                key(mc, InputConstants.KEY_W, InputConstants.PRESS);
                key(mc, InputConstants.KEY_W, InputConstants.RELEASE);
            }, 2);
            then("settings: highlight + right click", mc -> {
                clickLiteral(Compat.screen(mc), "+");
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE);
            }, 2);
            then("settings: highlight + W again, + Esc", mc -> {
                clickLiteral(Compat.screen(mc), "+");
                key(mc, InputConstants.KEY_W, InputConstants.PRESS); // already there: not added twice
                key(mc, InputConstants.KEY_W, InputConstants.RELEASE);
                clickLiteral(Compat.screen(mc), "+");
                key(mc, InputConstants.KEY_ESCAPE, InputConstants.PRESS); // cancels, screen stays open
                key(mc, InputConstants.KEY_ESCAPE, InputConstants.RELEASE);
            }, 2);
            then("settings: screenshot highlights", mc -> {
                List<String> keys = BKConfig.get().highlightKeys;
                check("+ adds one key at a time (W, right mouse), no duplicates, Esc cancels",
                        keys.equals(List.of(InputCompat.keyboard(InputConstants.KEY_W).getName(),
                                InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_RIGHT).getName()))
                                && Compat.screen(mc) instanceof BKConfigScreen,
                        keys + " " + Compat.screen(mc));
                String label = buttonText(Compat.screen(mc), "betterkeystrokes.config.highlight_keys");
                check("highlight button shows the count, not the keys", label.contains("2") && !label.contains("W"), label);
                screenshot(mc, "09b-config-highlights");
            }, 4);
            then("settings: highlight -", mc -> clickLiteral(Compat.screen(mc), "-"), 2);
            then("settings: highlight - again, and on empty", mc -> {
                List<String> keys = BKConfig.get().highlightKeys;
                check("- removes the last key added", keys.equals(List.of(InputCompat.keyboard(InputConstants.KEY_W).getName())),
                        keys.toString());
                clickLiteral(Compat.screen(mc), "-");
                clickLiteral(Compat.screen(mc), "-"); // greyed out: nothing happens
            }, 2);
            then("settings: preview follows display settings", mc -> {
                check("- empties the list, - on an empty list does nothing", BKConfig.get().highlightKeys.isEmpty(),
                        BKConfig.get().highlightKeys.toString());
                BKConfig cfg = BKConfig.get();
                // the sample sequence ([Ctrl W] + Space + Mouse1 + Hit) has timings and a bracket
                savedRows = StrokeRecorder.rows();
                StrokeRecorder.clear();
                previewWidths.clear();
            }, 2);
            then("settings: timing off", mc -> {
                BKConfig cfg = BKConfig.get();
                previewWidths.add(((BKConfigScreen) Compat.screen(mc)).previewBounds().x1()
                        - ((BKConfigScreen) Compat.screen(mc)).previewBounds().x0());
                cfg.showTiming = false;
            }, 2);
            then("settings: tick brackets off", mc -> {
                BKConfigScreen screen = (BKConfigScreen) Compat.screen(mc);
                previewWidths.add(screen.previewBounds().x1() - screen.previewBounds().x0());
                BKConfig.get().showTickBrackets = false;
            }, 2);
            then("settings: check preview widths", mc -> {
                BKConfigScreen screen = (BKConfigScreen) Compat.screen(mc);
                previewWidths.add(screen.previewBounds().x1() - screen.previewBounds().x0());
                check("preview narrows at once when timing, then tick brackets are switched off",
                        previewWidths.get(1) < previewWidths.get(0) && previewWidths.get(2) < previewWidths.get(1),
                        previewWidths.toString());
                screenshot(mc, "09c-config-no-timing-no-brackets");
                BKConfig.get().showTiming = true;
                BKConfig.get().showTickBrackets = true;
                StrokeRecorder.restore(savedRows);
            }, 2);
            then("settings: preview follows recording settings", mc -> {
                BKConfig cfg = BKConfig.get();
                int rows = cfg.maxRows, perLine = cfg.maxGroupsPerRow, newRow = cfg.newRowAfterMs;
                cfg.maxRows = 10;
                cfg.maxGroupsPerRow = 6;
                cfg.newRowAfterMs = 100;
                String all = previewShape();
                cfg.maxRows = 1;
                String one = previewShape();
                cfg.maxRows = 10;
                cfg.showMovementKeys = false;
                String noMovement = previewShape();
                cfg.showMovementKeys = true;
                cfg.showHit = false;
                String noHit = previewShape();
                cfg.showHit = true;
                cfg.maxGroupsPerRow = 2;
                String twoPerLine = previewShape();
                cfg.maxGroupsPerRow = 16;
                cfg.newRowAfterMs = 1000;
                String merged = previewShape();
                cfg.maxRows = rows;
                cfg.maxGroupsPerRow = perLine;
                cfg.newRowAfterMs = newRow;
                String detail = String.join(" | ", all, one, noMovement, noHit, twoPerLine, merged);
                check("sample preview: 4 sequences, one per key group (newest = [Ctrl W] + Space + Mouse1 + Hit)",
                        all.equals("1,2,3,4"), detail);
                check("preview: sequences on screen limits it to the newest", one.equals("4"), detail);
                check("preview: movement keys off drops A D A and Ctrl W Space", noMovement.equals("1,2,2"), detail);
                check("preview: Hit off drops the Hit", noHit.equals("1,2,3,3"), detail);
                check("preview: 2 keys per line splits the newest sequence", twoPerLine.equals("1,2,2,1,2,2"), detail);
                check("preview: a long new-row pause merges everything into one line", merged.equals("10"), detail);
            }, 1);
            then("close config", mc -> Compat.setScreen(mc, null), 5);
            then("right aligned, newest on top, scale 1", mc -> {
                BKConfig cfg = BKConfig.get();
                cfg.align = BKConfig.Align.RIGHT;
                cfg.posX = 0.98f;
                cfg.posY = 0.06f;
                cfg.newestAtBottom = false;
                cfg.scale = 1f;
            }, 4);
            then("screenshot layout", mc -> screenshot(mc, "10-right-aligned-scale1"), 10);
            then("verify", mc -> verify(), 0);

            // damage, pushes and heals without an attacker (falling, burning, a wind charge at the
            // feet, instant health) must not show up
            then("optional: fall damage", mc -> {
                hitsBefore = recorded.stream().filter(st -> st.env == EnvEvent.HIT).count();
                server(mc, "damage @p 3 minecraft:fall");
            }, 10);
            then("optional: set on fire", mc -> server(mc, "execute at @p run setblock ~ ~ ~ minecraft:fire"), 45);
            then("optional: extinguish", mc -> {
                server(mc, "execute at @p run fill ~-1 ~ ~-1 ~1 ~1 ~1 minecraft:air replace minecraft:fire");
                server(mc, "effect give @p minecraft:fire_resistance 30 0 true");
                server(mc, "execute at @p run setblock ~ ~ ~ minecraft:water"); // puts the burning player out
            }, 10);
            then("optional: remove water", mc -> server(mc, "execute at @p run fill ~-1 ~ ~-1 ~1 ~1 ~1 minecraft:air replace minecraft:water"), 15);
            then("optional: heal", mc -> server(mc, "effect give @p minecraft:instant_health 1 0 true"), 10);
            then("optional: wind charge", mc -> server(mc,
                    "execute at @p run summon minecraft:wind_charge ~0.6 ~0.2 ~ {Motion:[0.0,-1.0,0.0]}"), 20);
            then("optional: check", mc -> {
                List<Stroke> hits = recorded.stream().filter(s -> s.env == EnvEvent.HIT).toList();
                check("falling, burning and a wind charge push are not a Hit (no attacker)",
                        hits.size() == hitsBefore, hits.stream().map(s -> s.detail).toList().toString());
                report.add("");
                report.add("Optional event sequences:");
                for (Row row : StrokeRecorder.rows()) {
                    report.add("  " + textRow(row));
                }
            }, 2);
            // a mob's combo: two attacks 0.6s apart are one Hit x2
            then("combo hit 1", mc -> {
                hitsBefore = recorded.stream().filter(st -> st.env == EnvEvent.HIT).count();
                server(mc, "damage @p 1 minecraft:mob_attack by @e[type=minecraft:husk,limit=1,sort=nearest]");
            }, 12);
            then("combo hit 2", mc -> server(mc,
                    "damage @p 1 minecraft:mob_attack by @e[type=minecraft:husk,limit=1,sort=nearest]"), 8);
            then("combo hit: check", mc -> {
                List<Stroke> hits = recorded.stream().filter(s -> s.env == EnvEvent.HIT).skip(hitsBefore).toList();
                check("two mob attacks in a row are one Hit x2", hits.size() == 1 && hits.getFirst().count == 2,
                        hits.stream().map(s -> s.detail + " x" + s.count).toList().toString());
                check("no two Hits without input or a pause between them", hitsAreChained(), "");
            }, 2);

            // key groups follow the bindings in Controls, and each group can be hidden
            then("key groups: classify", mc -> {
                Options o = mc.options;
                String defaults = String.format("W=%s 1=%s F=%s F5=%s E=%s Q=%s K=%s",
                        group(o, InputConstants.KEY_W), group(o, InputConstants.KEY_1), group(o, InputConstants.KEY_F),
                        group(o, InputConstants.KEY_F5), group(o, InputConstants.KEY_E), group(o, InputConstants.KEY_Q),
                        group(o, InputConstants.KEY_K));
                check("default bindings: W movement, 1 / F hotbar, F5 / E / Q function, K other",
                        defaults.equals("W=MOVEMENT 1=HOTBAR F=HOTBAR F5=FUNCTION E=FUNCTION Q=FUNCTION K=OTHER"), defaults);
                String mice = String.format("LMB=%s RMB=%s MMB=%s M4=%s",
                        mouseGroup(o, InputConstants.MOUSE_BUTTON_LEFT), mouseGroup(o, InputConstants.MOUSE_BUTTON_RIGHT),
                        mouseGroup(o, InputConstants.MOUSE_BUTTON_MIDDLE), mouseGroup(o, InputConstants.MOUSE_BUTTON_4));
                check("default bindings: left / right click function, middle / side buttons other",
                        mice.equals("LMB=FUNCTION RMB=FUNCTION MMB=OTHER M4=OTHER"), mice);
                o.keyJump.setKey(InputCompat.keyboard(InputConstants.KEY_J));
                KeyMapping.resetMapping();
                String rebound = String.format("J=%s Space=%s", group(o, InputConstants.KEY_J), group(o, InputConstants.KEY_SPACE));
                check("groups follow rebinding: jump on J -> J movement, Space other",
                        rebound.equals("J=MOVEMENT Space=OTHER"), rebound);
                o.keyJump.setKey(o.keyJump.getDefaultKey());
                KeyMapping.resetMapping();
            }, 1);
            then("key groups: hide movement, press W + 2", mc -> {
                BKConfig.get().showMovementKeys = false;
                groupStart = recorded.size();
                key(mc, InputConstants.KEY_W, InputConstants.PRESS);
                key(mc, InputConstants.KEY_2, InputConstants.PRESS);
            }, 1);
            then("key groups: check", mc -> {
                key(mc, InputConstants.KEY_W, InputConstants.RELEASE);
                key(mc, InputConstants.KEY_2, InputConstants.RELEASE);
                List<Stroke> since = recorded.subList(groupStart, recorded.size());
                check("movement group off: W not recorded, 2 (hotbar) still recorded",
                        since.stream().noneMatch(s -> isKey(s, InputConstants.KEY_W))
                                && since.stream().anyMatch(s -> isKey(s, InputConstants.KEY_2)),
                        since.stream().map(Scenario::describe).toList().toString());
                BKConfig.get().showMovementKeys = true;
            }, 5);
            then("key groups: hide function, click + scroll + 2", mc -> {
                BKConfig.get().showFunctionKeys = false;
                groupStart = recorded.size();
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
                scroll(mc, -1);
                key(mc, InputConstants.KEY_2, InputConstants.PRESS);
            }, 1);
            then("key groups: check function", mc -> {
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
                key(mc, InputConstants.KEY_2, InputConstants.RELEASE);
                List<Stroke> since = recorded.subList(groupStart, recorded.size());
                check("function group off: left click and wheel not recorded, 2 (hotbar) still recorded",
                        since.stream().noneMatch(s -> s.kind == Stroke.Kind.SCROLL || s.kind == Stroke.Kind.MOUSE)
                                && since.stream().anyMatch(s -> isKey(s, InputConstants.KEY_2)),
                        since.stream().map(Scenario::describe).toList().toString());
                BKConfig.get().showFunctionKeys = true;
            }, 5);

            // highlighted keys get the highlight tones (released / held), other keys the normal ones
            then("highlight: W", mc -> {
                BKConfig cfg = BKConfig.get();
                cfg.highlightKeys.add(InputCompat.keyboard(InputConstants.KEY_W).getName());
                Group g = new Group(0);
                Stroke w = Stroke.key(InputCompat.keyboard(InputConstants.KEY_W), 0, 0); // still held
                Stroke a = Stroke.key(InputCompat.keyboard(InputConstants.KEY_A), 0, 0);
                g.strokes.add(w);
                g.strokes.add(a);
                String held = tones(StrokeText.group(g, false, false));
                w.releaseNanos = 1;
                a.releaseNanos = 1;
                String released = tones(StrokeText.group(g, false, false));
                check("held: W highlight-held, A held; released: W highlight, A key",
                        held.equals("W=HIGHLIGHT_HELD A=HELD") && released.equals("W=HIGHLIGHT A=KEY"),
                        held + " / " + released);
                cfg.highlightKeys.clear();
            }, 1);

            // factory defaults: a short sequence, then the whole sequence fades out after fadeAfterMs
            then("defaults: W", mc -> {
                BKConfig.reset();
                bindHistoryKey(); // the history steps below still need it
                StrokeRecorder.clear();
                key(mc, InputConstants.KEY_W, InputConstants.PRESS);
            }, 1);
            then("defaults: Space+LMB", mc -> {
                key(mc, InputConstants.KEY_SPACE, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
            }, 1);
            then("defaults: RMB", mc -> {
                List<Row> rows = StrokeRecorder.rows();
                String text = rows.isEmpty() ? "" : textRow(rows.getLast());
                check("live Space + LMB of one tick shown as [Space + (..) Mouse1]",
                        text.matches(".*\\[Space \\+ \\(\\d+ms\\) Mouse1\\]$"), text);
                key(mc, InputConstants.KEY_SPACE, InputConstants.RELEASE);
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
                key(mc, InputConstants.KEY_W, InputConstants.RELEASE);
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE);
            }, 8);
            // several same-tick groups in one sequence each get their own brackets
            then("two brackets: W+A", mc -> {
                key(mc, InputConstants.KEY_W, InputConstants.PRESS);
                key(mc, InputConstants.KEY_A, InputConstants.PRESS);
            }, 1);
            then("two brackets: Space+LMB", mc -> {
                key(mc, InputConstants.KEY_SPACE, InputConstants.PRESS);
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
            }, 1);
            then("two brackets: check", mc -> {
                List<Row> rows = StrokeRecorder.rows();
                String text = rows.isEmpty() ? "" : textRow(rows.getLast());
                check("two same-tick groups in one sequence: [W + A] + [Space + Mouse1]",
                        text.matches("\\[W \\+ \\(\\d+ms\\) A\\] \\+ \\(\\d+ms\\) \\[Space \\+ \\(\\d+ms\\) Mouse1\\]"), text);
                for (int k : new int[]{InputConstants.KEY_W, InputConstants.KEY_A, InputConstants.KEY_SPACE}) {
                    key(mc, k, InputConstants.RELEASE);
                }
                mouse(mc, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
            }, 8);
            then("defaults: hit", mc -> {
                hitsBefore = recorded.stream().filter(st -> st.env == EnvEvent.HIT).count();
                healthBefore = mc.player.getHealth();
                server(mc, "damage @p 1 minecraft:mob_attack by @e[type=minecraft:husk,limit=1,sort=nearest]");
            }, 8);
            then("defaults: D", mc -> {
                long hits = recorded.stream().filter(st -> st.env == EnvEvent.HIT).count() - hitsBefore;
                check("hit recorded with default settings", hits == 1,
                        hits + " hits, health " + healthBefore + " -> " + mc.player.getHealth());
                key(mc, InputConstants.KEY_D, InputConstants.PRESS);
                key(mc, InputConstants.KEY_D, InputConstants.RELEASE);
                fadeStart = System.nanoTime();
            }, 4);
            then("screenshot defaults", mc -> screenshot(mc, "11-defaults-active"), 43);
            then("screenshot defaults fading", mc -> {
                screenshot(mc, "12-defaults-fading");
                report.add("fading screenshot taken " + (System.nanoTime() - fadeStart) / 1_000_000L + "ms after the last input");
            }, 20);
            then("check faded", mc -> check("idle sequence faded out and was removed", StrokeRecorder.rows().isEmpty(),
                    StrokeRecorder.rows().size() + " rows left after " + (System.nanoTime() - fadeStart) / 1_000_000L + "ms: "
                            + StrokeRecorder.rows().stream().map(Scenario::textRow).toList()), 0);

            // history key held: sequences pile up and never fade; released: they fade out together
            then("history: hold", mc -> key(mc, historyKey(), InputConstants.PRESS), 1);
            for (int k : new int[]{InputConstants.KEY_W, InputConstants.KEY_A, InputConstants.KEY_D}) {
                then("history: key " + k, mc -> {
                    key(mc, k, InputConstants.PRESS);
                    key(mc, k, InputConstants.RELEASE);
                }, 8);
            }
            then("history: wait past the fade delay", mc -> { }, 52);
            then("history: check held", mc -> {
                List<Row> rows = StrokeRecorder.rows();
                check("history key held: every sequence kept, none fading (3 rows after 3s)",
                        rows.size() == 3 && rows.stream().allMatch(r -> r.expireNanos == 0),
                        rows.stream().map(Scenario::textRow).toList().toString());
                check("the history key itself is not recorded", find(s -> isKey(s, historyKey())) == null, "");
                screenshot(mc, "13-history-held");
            }, 2);
            then("history: release", mc -> key(mc, historyKey(), InputConstants.RELEASE), 20);
            then("history: kept for the fade delay after release", mc -> check(
                    "history stays for the fade delay after releasing the key", StrokeRecorder.rows().size() == 3,
                    StrokeRecorder.rows().size() + " rows 1s after release"), 60);
            then("history: faded after release", mc -> check("history fades out after releasing the key",
                    StrokeRecorder.rows().isEmpty(), StrokeRecorder.rows().size() + " rows 4s after release: "
                            + StrokeRecorder.rows().stream().map(Scenario::debugRow).toList()), 0);
            // "Sequences on screen" = 3: four sequences leave three on screen, the oldest fading out
            then("rows: 3 on screen", mc -> {
                BKConfig.get().maxRows = 3;
                StrokeRecorder.clear();
            }, 1);
            for (int k : new int[]{InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_B, InputConstants.KEY_N}) {
                then("rows: key " + k, mc -> {
                    key(mc, k, InputConstants.PRESS);
                    key(mc, k, InputConstants.RELEASE);
                }, 8);
            }
            then("rows: check", mc -> {
                List<Row> rows = StrokeRecorder.rows();
                long shown = rows.stream().filter(r -> r.expireNanos == 0).count();
                check("3 sequences on screen, the oldest of 4 fading out", shown == 3 && rows.size() == 4
                        && rows.getFirst().expireNanos > 0, rows.stream().map(Scenario::debugRow).toList().toString());
                screenshot(mc, "14-three-sequences");
                BKConfig.get().maxRows = 1;
            }, 2);
            then("finish", this::finish, 40);
            then("quit", Minecraft::stop, 1000);
        }

        /** Real keyboard / mouse events posted by tools/os_input.swift. */
        private void buildOsInput() {
            buildWorld();
            then("layout", mc -> {
                BKConfig cfg = BKConfig.get();
                cfg.scale = 1f;
                cfg.posX = 0.03f;
                cfg.posY = 0.45f;
            }, 2);
            then("signal ready", mc -> {
                try {
                    Files.writeString(outDir(mc).resolve("os-ready"), String.valueOf(ProcessHandle.current().pid()));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }, 0);
            waitFor("window focused by the driver", mc -> outDir != null
                    && (Files.exists(outDir.resolve("os-start")) || Files.exists(outDir.resolve("os-abort"))), 20 * 120);
            then("forget the focus click", mc -> {
                StrokeRecorder.clear();
                recorded.clear();
                Path abort = outDir.resolve("os-abort");
                if (Files.exists(abort)) {
                    String reason;
                    try {
                        reason = Files.readString(abort).trim();
                    } catch (IOException e) {
                        reason = e.toString();
                    }
                    check("OS input driver ran", false, reason);
                    skipToEnd = true;
                }
            }, 0);
            waitFor("OS input done", mc -> Files.exists(outDir.resolve("os-done")), 20 * 60);
            then("settle", mc -> { }, 10);
            then("screenshot keys", mc -> screenshot(mc, "os-01-keys"), 3);
            then("verify", mc -> verifyOsInput(), 0);
            then("finish", this::finish, 40);
            then("quit", Minecraft::stop, 1000);
        }

        private int indexOf(String name) {
            for (int i = 0; i < steps.size(); i++) {
                if (steps.get(i).name().equals(name)) {
                    return i;
                }
            }
            return steps.size() - 1;
        }

        private void then(String name, Consumer<Minecraft> action, int waitAfter) {
            steps.add(new Step(name, mc -> true, 0, action, waitAfter));
        }

        private void waitFor(String name, Predicate<Minecraft> ready, int timeoutTicks) {
            steps.add(new Step(name, ready, timeoutTicks, mc -> { }, 0));
        }

        void tick(Minecraft mc) {
            if (wait > 0) {
                wait--;
                return;
            }
            while (index < steps.size()) {
                Step step = steps.get(index);
                if (!step.ready().test(mc)) {
                    if (++waited > step.timeoutTicks()) {
                        check("step '" + step.name() + "' timed out", false, "after " + waited + " ticks");
                        index = indexOf("verify");
                        waited = 0;
                    }
                    return;
                }
                waited = 0;
                BetterKeystrokes.LOGGER.info("[BK-E2E] step: {}", step.name());
                try {
                    step.action().accept(mc);
                } catch (RuntimeException e) {
                    BetterKeystrokes.LOGGER.error("[BK-E2E] step '{}' threw", step.name(), e);
                    check("step '" + step.name() + "' ran", false, e.toString());
                }
                index = skipToEnd ? Math.max(index + 1, indexOf("verify")) : index + 1;
                skipToEnd = false;
                if (step.waitAfter() > 0) {
                    wait = step.waitAfter() - 1; // the next step runs exactly waitAfter ticks later
                    return;
                }
            }
        }

        // ------------------------------------------------------------------ verification

        /** Row structure of the scripted combos; runs before later rows push them out. */
        private void verifySequences() {
            check("defaults: hit on, one sequence on screen, hotkeys unbound", defaultsOk, defaultsDetail);
            Stroke ctrl = findKey(InputConstants.KEY_LCONTROL);
            Stroke w = findKey(InputConstants.KEY_W);
            Stroke space = findKey(InputConstants.KEY_SPACE);
            Stroke lmb = findMouse(InputConstants.MOUSE_BUTTON_LEFT);
            check("combo 1 recorded: Ctrl, W, Space, LMB", ctrl != null && w != null && space != null && lmb != null,
                    describe(ctrl) + " / " + describe(w) + " / " + describe(space) + " / " + describe(lmb));
            check("Ctrl and W share a tick (bracket group)", ctrl != null && w != null && ctrl.tick == w.tick,
                    ctrl == null || w == null ? "missing" : ctrl.tick + " vs " + w.tick);
            check("combo 1 is one sequence (one row)", ctrl != null && lmb != null && ctrl.rowId == lmb.rowId, "");
            Stroke a = findKey(InputConstants.KEY_A);
            check("a pause starts a new sequence (combo 2 in its own row)", a != null && ctrl != null && a.rowId != ctrl.rowId, "");
            Stroke down = find(s -> s.kind == Stroke.Kind.SCROLL && s.scrollDirection < 0);
            Stroke up = find(s -> s.kind == Stroke.Kind.SCROLL && s.scrollDirection > 0);
            check("3 wheel clicks down merged into x3", down != null && down.count == 3,
                    down == null ? "missing" : "count " + down.count);
            check("wheel up recorded separately", up != null, describe(up));
            List<Long> runRows = new ArrayList<>();
            for (int k : RUN_KEYS) {
                Stroke s = find(st -> st.key != null && st.key.getType() != InputConstants.Type.MOUSE && st.key.getValue() == k);
                runRows.add(s == null ? -1L : s.rowId);
            }
            long firstRow = runRows.stream().filter(r -> r.equals(runRows.getFirst())).count();
            check("8 quick keys split into one-line sequences (6 + 2)", firstRow == 6 && !runRows.contains(-1L)
                    && runRows.getLast() == runRows.getFirst() + 1, "sequences " + runRows);
            check("no sequence longer than one line", StrokeRecorder.rows().stream()
                    .allMatch(r -> r.groups.size() <= BKConfig.get().maxGroupsPerRow), "");
            report.add("");
            report.add("Sequences after the combos:");
            for (Row row : StrokeRecorder.rows()) {
                report.add("  " + textRow(row));
            }
        }

        private void verify() {
            Stroke hit = find(s -> s.env == EnvEvent.HIT && "mob_attack".equals(s.detail));
            check("mob hit recorded as one Hit", hit != null && hit.count == 1, describe(hit));
            check("mouse 4 and 5 recorded", find(s -> s.key != null && s.key.getType() == InputConstants.Type.MOUSE
                    && s.key.getValue() == InputConstants.MOUSE_BUTTON_4) != null
                    && find(s -> s.key != null && s.key.getType() == InputConstants.Type.MOUSE
                    && s.key.getValue() == InputConstants.MOUSE_BUTTON_5) != null, "");
            check("strokes are grouped exactly by tick", groupsMatchTicks(), "");
            check("only Hit is ever recorded as an event", recorded.stream()
                    .allMatch(s -> s.env == null || s.env == EnvEvent.HIT), "");
            check("T (opens chat) recorded", findKey(InputConstants.KEY_T) != null, "");
            long eCount = recorded.stream().filter(s -> isKey(s, InputConstants.KEY_E)).count();
            check("E recorded when opening and closing the inventory", eCount == 2, eCount + " times");

            report.add("");
            report.add("Recorded sequences:");
            for (Row row : StrokeRecorder.rows()) {
                report.add("  " + textRow(row));
            }
        }

        /** Consecutive HIT strokes (other environment events in between are ignored) are >1.5s apart. */
        private boolean hitsAreChained() {
            Stroke previousHit = null;
            for (Stroke s : recorded) {
                if (s.kind != Stroke.Kind.ENV) {
                    previousHit = null;
                } else if (s.env == EnvEvent.HIT) {
                    if (previousHit != null && s.nanos - previousHit.lastNanos <= 1_500_000_000L) {
                        return false;
                    }
                    previousHit = s;
                }
            }
            return true;
        }


        private void verifyOsInput() {
            List<Stroke> keys = recorded.stream().filter(st -> st.kind != Stroke.Kind.ENV).toList();
            report.add("OS input strokes: " + keys.size());
            Stroke w = findKey(InputConstants.KEY_W);
            check("real W press recorded as key.forward", w != null, describe(w));
            check("W hold time ~300ms measured from the release", w != null && w.releaseNanos > 0
                            && (w.releaseNanos - w.nanos) / 1_000_000L > 200 && (w.releaseNanos - w.nanos) / 1_000_000L < 500,
                    w == null || w.releaseNanos < 0 ? "no release" : ((w.releaseNanos - w.nanos) / 1_000_000L) + "ms");
            Stroke space = findKey(InputConstants.KEY_SPACE);
            check("real Space recorded as key.jump", space != null, describe(space));
            Stroke a = findKey(InputConstants.KEY_A);
            Stroke d = findKey(InputConstants.KEY_D);
            check("real A and D recorded", a != null && d != null, describe(a) + " / " + describe(d));
            check("A and D pressed together share a tick", a != null && d != null && a.tick == d.tick,
                    a == null || d == null ? "missing" : a.tick + " vs " + d.tick);
            Stroke scroll = find(st -> st.kind == Stroke.Kind.SCROLL);
            check("real wheel up x2 merged", scroll != null && scroll.scrollDirection > 0 && scroll.count == 2,
                    scroll == null ? "missing" : "dir " + scroll.scrollDirection + " count " + scroll.count);
            check("real 1 recorded", findKey(InputConstants.KEY_1) != null, "");
            check("real left click recorded", findMouse(InputConstants.MOUSE_BUTTON_LEFT) != null, "");
            check("order W < Space < A/D < wheel", w != null && space != null && a != null && scroll != null
                    && w.nanos < space.nanos && space.nanos < a.nanos && a.nanos < scroll.nanos, "");
            check("strokes are grouped exactly by tick", groupsMatchTicks(), "");
            report.add("");
            report.add("Recorded sequence:");
            for (Row row : StrokeRecorder.rows()) {
                report.add("  " + textRow(row));
            }
        }

        /** Every group holds strokes of one tick, and neighbouring groups have different ticks. */
        private static boolean groupsMatchTicks() {
            for (Row row : StrokeRecorder.rows()) {
                for (int i = 0; i < row.groups.size(); i++) {
                    Group g = row.groups.get(i);
                    if (g.strokes.stream().anyMatch(st -> st.tick != g.tick)) {
                        return false;
                    }
                    if (i > 0 && row.groups.get(i - 1).tick == g.tick) {
                        return false;
                    }
                }
            }
            return true;
        }

        private static boolean isKey(Stroke s, int code) {
            return s.kind == Stroke.Kind.KEY && s.key.getValue() == code;
        }

        private Stroke findKey(int code) {
            return find(s -> isKey(s, code));
        }

        private Stroke findMouse(int button) {
            return find(s -> s.kind == Stroke.Kind.MOUSE && s.key.getValue() == button);
        }

        private Stroke find(Predicate<Stroke> p) {
            return recorded.stream().filter(p).findFirst().orElse(null);
        }

        private static String describe(Stroke s) {
            if (s == null) {
                return "missing";
            }
            return s.kind + " " + (s.key != null ? s.key.getName() : s.env != null ? s.env + "/" + s.detail : "scroll")
                    + " tick=" + s.tick;
        }

        /** Exactly the text the overlay shows, e.g. "[Mouse1 + (12ms) W] + (43ms) Space". */
        static String textRow(Row row) {
            return StrokeText.plain(row);
        }

        /** The text format on a fixed sequence: LMB and W in one tick 12ms apart, Space 43ms later. */
        private void verifyTextFormat() {
            long t = 1_000_000_000L;
            Row row = new Row();
            Group first = new Group(0);
            first.strokes.add(released(Stroke.key(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT), t, 0)));
            first.strokes.add(released(Stroke.key(InputCompat.keyboard(InputConstants.KEY_W), t + 12_000_000L, 0)));
            Group second = new Group(1);
            second.strokes.add(released(Stroke.key(InputCompat.keyboard(InputConstants.KEY_SPACE), t + 55_000_000L, 1)));
            row.groups.add(first);
            row.groups.add(second);
            String text = StrokeText.plain(row);
            check("text format: same tick in [ ], gaps in ( )", "[Mouse1 + (12ms) W] + (43ms) Space".equals(text), text);
            Stroke wheel = Stroke.scroll(-1, t, 0);
            wheel.count = 3;
            Stroke hit = Stroke.env(EnvEvent.HIT, "mob_attack", t, 0);
            hit.count = 2;
            StringBuilder labels = new StringBuilder(StrokeText.label(wheel) + " / " + StrokeText.label(hit));
            for (int button : new int[]{InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT,
                    InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.MOUSE_BUTTON_4, InputConstants.MOUSE_BUTTON_5}) {
                labels.append(" / ").append(StrokeText.label(released(Stroke.key(InputConstants.Type.MOUSE.getOrCreate(button), t, 0))));
            }
            List<StrokeText.Piece> lmb = StrokeText.group(first, true, true);
            Stroke wheelStroke = Stroke.scroll(1, t, 0);
            Group wheelGroup = new Group(0);
            wheelGroup.strokes.add(wheelStroke);
            List<StrokeText.Piece> wheelPieces = StrokeText.group(wheelGroup, true, true);
            check("mouse button drawn as solid mouse icon + number, wheel as mouse + arrow",
                    lmb.get(1).icon() == Glyphs.MOUSE_SOLID && "1".equals(lmb.get(2).text()) && !lmb.get(2).hasIcon()
                            && wheelPieces.get(0).icon() == Glyphs.MOUSE_SOLID && wheelPieces.get(1).icon() == Glyphs.ARROW_UP,
                    lmb.subList(1, 3) + " / " + wheelPieces);
            check("text labels: wheel, repeated hit, mouse buttons",
                    "WheelDown x3 / Hit x2 / Mouse1 / Mouse2 / Mouse3 / Mouse4 / Mouse5".equals(labels.toString()), labels.toString());
        }

        /** Row text plus the state that keeps a row alive, for failure details. */
        private static String debugRow(Row row) {
            long now = System.nanoTime();
            return textRow(row) + " {idle " + (now - StrokeRecorder.idleSince(row)) / 1_000_000L + "ms, expire "
                    + (row.expireNanos == 0 ? "-" : (now - row.expireNanos) / 1_000_000L + "ms") + ", held "
                    + row.groups.stream().flatMap(g -> g.strokes.stream()).filter(Stroke::isHeld)
                    .map(Scenario::describe).toList() + "}";
        }

        /** Key code the history key is bound to (Left Alt unless rebound). */
        private static int historyKey() {
            return BKConfig.get().getHistoryKey().getValue();
        }

        private static KeyGroup group(Options options, int code) {
            return KeyGroups.of(InputCompat.keyboard(code), options);
        }

        /** "W=HIGHLIGHT A=KEY": the tone of each key label (connectors and brackets left out). */
        private static String tones(List<StrokeText.Piece> pieces) {
            return String.join(" ", pieces.stream().filter(p -> p.tone() != StrokeText.Tone.SEP)
                    .map(p -> p.text() + "=" + p.tone()).toList());
        }

        private static KeyGroup mouseGroup(Options options, int button) {
            return KeyGroups.of(InputConstants.Type.MOUSE.getOrCreate(button), options);
        }

        private static void bindHistoryKey() {
            BKConfig.get().historyKey = InputCompat.keyboard(InputConstants.KEY_LALT).getName();
        }

        private static Stroke released(Stroke s) {
            s.releaseNanos = s.nanos + 1;
            return s;
        }

        private void check(String name, boolean ok, String detail) {
            if (!ok) {
                failures++;
            }
            String line = (ok ? "PASS  " : "FAIL  ") + name + (detail == null || detail.isEmpty() ? "" : "  [" + detail + "]");
            report.add(line);
            BetterKeystrokes.LOGGER.info("[BK-E2E] {}", line);
        }

        private void finish(Minecraft mc) {
            List<String> out = new ArrayList<>();
            out.add("Better Keystrokes end-to-end test" + (osInput ? " (real OS input)" : ""));
            out.add("Minecraft " + net.minecraft.SharedConstants.getCurrentVersion().name());
            out.add(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + " failed)");
            out.add("");
            out.addAll(report);
            try {
                Files.write(outDir(mc).resolve(osInput ? "report-os.txt" : "report.txt"), out, StandardCharsets.UTF_8);
            } catch (IOException e) {
                BetterKeystrokes.LOGGER.error("[BK-E2E] could not write report", e);
            }
            BetterKeystrokes.LOGGER.info("[BK-E2E] {}", out.get(2));
        }

        // ------------------------------------------------------------------ helpers

        private void createWorld(Minecraft mc) {
            Path dir = mc.getLevelSource().getLevelPath(WORLD);
            deleteRecursively(dir);
            LevelSettings settings = Compat.newWorldSettings(WORLD, GameType.SURVIVAL, Difficulty.NORMAL);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20261013L, false, false),
                    registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(),
                    Compat.screen(mc));
        }

        private static void server(Minecraft mc, String command) {
            IntegratedServer server = mc.getSingleplayerServer();
            if (server == null) {
                throw new IllegalStateException("no integrated server");
            }
            server.execute(() -> server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput(), command));
        }

        /** Clicks a button of the screen through the normal mouse handling. */
        private static void clickButton(Screen screen, String translationKey) {
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget w && w.visible
                        && w.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(translationKey)) {
                    MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                    double x = w.getX() + w.getWidth() / 2.0, y = w.getY() + w.getHeight() / 2.0;
                    screen.mouseClicked(new MouseButtonEvent(x, y, left), false);
                    screen.mouseReleased(new MouseButtonEvent(x, y, left));
                    return;
                }
            }
            throw new IllegalStateException("no button " + translationKey);
        }

        /** Clicks the visible button whose whole text is {@code text} ("+", "-"). */
        private static void clickLiteral(Screen screen, String text) {
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget w && w.visible && w.getMessage().getString().equals(text)) {
                    MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                    double x = w.getX() + w.getWidth() / 2.0, y = w.getY() + w.getHeight() / 2.0;
                    screen.mouseClicked(new MouseButtonEvent(x, y, left), false);
                    screen.mouseReleased(new MouseButtonEvent(x, y, left));
                    return;
                }
            }
            throw new IllegalStateException("no button " + text);
        }

        private static String buttonText(Screen screen, String translationKey) {
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget w
                        && w.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(translationKey)) {
                    return w.getMessage().getString();
                }
            }
            return "<no button " + translationKey + ">";
        }

        /** "label=- ON=green ..." for the on / off switches: which text parts are coloured how. */
        private static String toggleColours(Screen screen) {
            StringBuilder sb = new StringBuilder();
            for (var child : screen.children()) {
                if (child instanceof CycleButton<?> b && b.getValue() instanceof Boolean on) {
                    String value = (on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF).getString();
                    b.getMessage().visit((style, text) -> {
                        String colour = style.getColor() == null ? "-" : style.getColor().serialize();
                        sb.append(text.strip().equals(value) ? (on ? "ON" : "OFF") : "label").append('=').append(colour).append(' ');
                        return java.util.Optional.empty();
                    }, Style.EMPTY);
                }
            }
            return sb.toString();
        }

        /** Groups per row of the settings preview built from the sample, e.g. "1,2,3,4". */
        private static String previewShape() {
            return String.join(",", PreviewData.rows(List.of()).stream().map(r -> String.valueOf(r.groups.size())).toList());
        }

        private static void key(Minecraft mc, int key, int action) {
            ((KeyboardHandlerInvoker) mc.keyboardHandler).bk$keyPress(mc.getWindow().handle(), action, new KeyEvent(key, 0, 0));
        }

        private static void mouse(Minecraft mc, int button, int action) {
            ((MouseHandlerInvoker) mc.mouseHandler).bk$onButton(mc.getWindow().handle(), new MouseButtonInfo(button, 0), action);
        }

        private static void scroll(Minecraft mc, double dy) {
            ((MouseHandlerInvoker) mc.mouseHandler).bk$onScroll(mc.getWindow().handle(), 0, dy);
        }

        private Path outDir(Minecraft mc) throws IOException {
            if (outDir == null) {
                outDir = mc.gameDirectory.toPath().resolve("bk-e2e");
                Files.createDirectories(outDir);
            }
            return outDir;
        }

        private void screenshot(Minecraft mc, String name) {
            try {
                Path file = outDir(mc).resolve(name + ".png");
                Screenshot.takeScreenshot(Compat.mainRenderTarget(mc), image -> {
                    try (image) {
                        image.writeToFile(file);
                        BetterKeystrokes.LOGGER.info("[BK-E2E] screenshot {}", file);
                    } catch (IOException e) {
                        BetterKeystrokes.LOGGER.error("[BK-E2E] could not save {}", file, e);
                    }
                });
            } catch (IOException e) {
                BetterKeystrokes.LOGGER.error("[BK-E2E] screenshot failed", e);
            }
        }

        private static void deleteRecursively(Path dir) {
            if (!Files.exists(dir)) {
                return;
            }
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (IOException e) {
                BetterKeystrokes.LOGGER.warn("[BK-E2E] could not delete {}", dir, e);
            }
        }
    }
}
