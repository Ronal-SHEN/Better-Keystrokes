package starship.betterkeystrokes.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.BetterKeystrokes;
import starship.betterkeystrokes.model.EnvEvent;
import starship.betterkeystrokes.model.KeyGroup;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * User settings, stored as JSON in {@code config/betterkeystrokes.json}.
 * Field names are the JSON keys, so renaming one resets that setting for existing users.
 */
public final class BKConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path file;
    private static BKConfig instance = new BKConfig();

    public enum Align { LEFT, CENTER, RIGHT }

    public boolean enabled = true;

    /**
     * Anchor of the overlay as a fraction of the scaled screen size. The default is the bottom
     * right corner just above the health bar height, away from the chat box (bottom left).
     */
    public float posX = 0.985f;
    public float posY = 0.80f;
    public Align align = Align.RIGHT;
    /** true: newest row is drawn at the bottom and older rows move up. */
    public boolean newestAtBottom = true;
    public float scale = 1.0f;

    public boolean showTiming = true;
    /** Wrap strokes of the same client tick in [ ]. Client-side only: unrelated to server ticks. */
    public boolean showTickBrackets = true;
    /**
     * Keys and mouse buttons by group (see KeyGroups: sorted by the player's bindings in Controls);
     * the mouse wheel belongs to the function group.
     */
    public boolean showMovementKeys = true;
    public boolean showHotbarKeys = true;
    public boolean showFunctionKeys = true;
    public boolean showOtherKeys = true;
    /** Environment event: getting hit by a mob / player (on by default). */
    public boolean showHit = true;
    /** Record input while an inventory-like screen (no text field focused) is open. */
    public boolean recordInContainerScreens = true;
    public boolean hideWithF1 = true;
    /**
     * While this key is held, sequences never fade out and pile up as a history, so players can look
     * back at what they did; the key itself is not recorded. Set in our settings screen (not in
     * Controls), stored as a key name such as {@code key.keyboard.left.alt}. Unbound by default.
     */
    public String historyKey = InputConstants.UNKNOWN.getName();
    /**
     * Highlighted keys / mouse buttons, as key names ({@code key.keyboard.w}, {@code key.mouse.left}).
     * They are drawn in the (fixed) highlight colours instead of white / yellow, see KeystrokeHud.
     */
    public List<String> highlightKeys = new ArrayList<>();

    /** A pause longer than this ends the sequence; the next input starts a new row. */
    public int newRowAfterMs = 100;
    /** A sequence stays fully visible this long after its last input, then fades out as a whole. */
    public int fadeAfterMs = 2000;
    /** How many sequences are on screen at once; when a new one starts, the oldest fades out. */
    public int maxRows = 1;
    /** A sequence is at most this many strokes (or same-tick groups) long, then a new row starts. */
    public int maxGroupsPerRow = 6;
    /** Opacity (0-255) of the key cap backgrounds. */
    public int backgroundAlpha = 170;

    /** The history key, or {@link InputConstants#UNKNOWN} when unbound or unreadable. */
    public InputConstants.Key getHistoryKey() {
        return parseKey(historyKey);
    }

    public boolean isHighlighted(InputConstants.Key key) {
        for (String name : highlightKeys) {
            if (key.equals(parseKey(name))) {
                return true;
            }
        }
        return false;
    }

    public static InputConstants.Key parseKey(@Nullable String name) {
        try {
            return name == null ? InputConstants.UNKNOWN : InputConstants.getKey(name);
        } catch (RuntimeException e) {
            return InputConstants.UNKNOWN;
        }
    }

    public boolean isShown(KeyGroup group) {
        return switch (group) {
            case MOVEMENT -> showMovementKeys;
            case HOTBAR -> showHotbarKeys;
            case FUNCTION -> showFunctionKeys;
            case OTHER -> showOtherKeys;
        };
    }

    public boolean isShown(EnvEvent event) {
        return switch (event) {
            case HIT -> showHit;
        };
    }

    public static BKConfig get() {
        return instance;
    }

    public static void load(Path path) {
        file = path;
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                BKConfig loaded = GSON.fromJson(reader, BKConfig.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (IOException | JsonParseException e) {
                BetterKeystrokes.LOGGER.warn("Could not read {}, using defaults", path, e);
            }
        }
        instance.sanitize();
        save();
    }

    public static void save() {
        if (file == null) {
            return;
        }
        instance.sanitize();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException e) {
            BetterKeystrokes.LOGGER.warn("Could not write {}", file, e);
        }
    }

    public static void reset() {
        instance = new BKConfig();
        save();
    }

    private void sanitize() {
        if (align == null) align = Align.RIGHT;
        if (historyKey == null) historyKey = InputConstants.UNKNOWN.getName();
        historyKey = getHistoryKey().getName();
        if (highlightKeys == null) highlightKeys = new ArrayList<>();
        highlightKeys.replaceAll(name -> parseKey(name).getName());
        highlightKeys.removeIf(name -> name.equals(InputConstants.UNKNOWN.getName()));
        posX = clamp(posX, 0f, 1f);
        posY = clamp(posY, 0f, 1f);
        scale = clamp(scale, 0.5f, 3f);
        newRowAfterMs = (int) clamp(newRowAfterMs, 50, 2_000);
        fadeAfterMs = (int) clamp(fadeAfterMs, 500, 60_000);
        maxGroupsPerRow = (int) clamp(maxGroupsPerRow, 2, 16);
        maxRows = (int) clamp(maxRows, 1, 30);
        backgroundAlpha = (int) clamp(backgroundAlpha, 0, 255);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
