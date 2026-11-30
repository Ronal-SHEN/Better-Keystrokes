package starship.betterkeystrokes.input;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.compat.Compat;
import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.model.EnvEvent;
import starship.betterkeystrokes.model.KeyGroup;
import starship.betterkeystrokes.model.Group;
import starship.betterkeystrokes.model.Row;
import starship.betterkeystrokes.model.Stroke;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Collects strokes into rows of same-tick groups. Everything here runs on the client thread:
 * GLFW/SDL input callbacks, packet handlers (after they were re-scheduled) and client ticks.
 */
public final class StrokeRecorder {
    /** Consecutive wheel clicks in the same direction closer than this are merged into "x N". */
    private static final long SCROLL_MERGE_NANOS = 250_000_000L;
    /** Hits closer than this (a mob's combo) are shown as one Hit with a count. */
    private static final long HIT_CHAIN_NANOS = 1_500_000_000L;
    /** Holding a key keeps its row on screen, but at most this long. */
    public static final long MAX_HOLD_NANOS = 30_000_000_000L;
    /** Rows are dropped once their fade-out (see KeystrokeHud) has finished. */
    private static final long FADE_NANOS = 800_000_000L;
    /** When a new sequence starts, the previous one fades out this fast. */
    public static final long EXPIRE_NANOS = 500_000_000L;
    /** While the history key is held, at most this many sequences are kept (the oldest go first). */
    private static final int MAX_HISTORY_ROWS = 200;

    private static final Deque<Row> ROWS = new ArrayDeque<>();
    private static final List<Consumer<Stroke>> LISTENERS = new ArrayList<>();
    private static long tick;
    /** The history key is down: nothing fades, every sequence is kept. */
    private static boolean historyHeld;
    /** When the history key was last released; the kept history fades out counting from then. */
    private static long historyReleaseNanos;

    private StrokeRecorder() {
    }

    /** Called at the end of every client tick. */
    public static void onClientTick(Minecraft mc) {
        tick++;
        prune(System.nanoTime());
    }

    // ---------------------------------------------------------------- raw input

    public static void onKey(int action, KeyEvent event) {
        InputConstants.Key key = InputConstants.getKey(event);
        if (isHistoryKey(key)) {
            onHistoryKey(action);
            return;
        }
        if (action == InputConstants.RELEASE) {
            release(key);
            return;
        }
        if (action != InputConstants.PRESS || key.equals(InputConstants.UNKNOWN)) {
            return; // auto repeat
        }
        Stroke stroke = Stroke.key(key, System.nanoTime(), tick);
        if (shouldRecordInput() && isShown(stroke)) {
            add(stroke);
        }
    }

    public static void onMouseButton(int button, int action) {
        InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(button);
        if (isHistoryKey(key)) {
            onHistoryKey(action);
            return;
        }
        if (action == InputConstants.RELEASE) {
            release(key);
            return;
        }
        if (action != InputConstants.PRESS) {
            return;
        }
        Stroke stroke = Stroke.key(key, System.nanoTime(), tick);
        if (shouldRecordInput() && isShown(stroke)) {
            add(stroke);
        }
    }

    public static void onScroll(double dy) {
        int dir = dy > 0 ? 1 : -1;
        long now = System.nanoTime();
        Stroke stroke = Stroke.scroll(dir, now, tick);
        if (dy == 0 || !shouldRecordInput() || !isShown(stroke)) {
            return;
        }
        Row row = ROWS.peekLast();
        if (row != null && !row.groups.isEmpty()) {
            Stroke last = row.lastGroup().last();
            if (last.kind == Stroke.Kind.SCROLL && last.scrollDirection == dir && now - last.lastNanos < SCROLL_MERGE_NANOS) {
                last.count++;
                last.lastNanos = now;
                row.lastNanos = now;
                return;
            }
        }
        add(stroke);
    }

    public static void onEnv(EnvEvent event, @Nullable String detail) {
        BKConfig cfg = BKConfig.get();
        if (!cfg.enabled || !cfg.isShown(event)) { // same rule as isShown(Stroke)
            return;
        }
        long now = System.nanoTime();
        Row row = ROWS.peekLast();
        Stroke last = row == null || row.groups.isEmpty() ? null : row.lastGroup().last();
        if (event == EnvEvent.HIT && last != null && last.env == EnvEvent.HIT && now - last.lastNanos <= HIT_CHAIN_NANOS) {
            last.count++;
            last.lastNanos = now;
            row.lastNanos = now;
            return;
        }
        add(Stroke.env(event, detail, now, tick));
    }

    // ---------------------------------------------------------------- history key

    private static boolean isHistoryKey(InputConstants.Key key) {
        InputConstants.Key history = BKConfig.get().getHistoryKey();
        return !history.equals(InputConstants.UNKNOWN) && key.equals(history);
    }

    private static void onHistoryKey(int action) {
        if (action == InputConstants.PRESS && !historyHeld && shouldRecordInput()) {
            historyHeld = true;
            for (Row row : ROWS) {
                row.expireNanos = 0; // a sequence that was just fading out comes back and is kept too
            }
        } else if (action == InputConstants.RELEASE && historyHeld) {
            historyHeld = false;
            historyReleaseNanos = System.nanoTime();
        }
    }

    public static boolean isHistoryHeld() {
        return historyHeld;
    }

    /** A sequence counts as idle from its last stroke, or from releasing the history key if that came later. */
    public static long idleSince(Row row) {
        return Math.max(row.lastNanos, historyReleaseNanos);
    }

    /** Only record while playing, or in inventory-like screens when no text field has focus. */
    private static boolean shouldRecordInput() {
        Minecraft mc = Minecraft.getInstance();
        if (!BKConfig.get().enabled || mc.player == null) {
            return false;
        }
        Screen screen = Compat.screen(mc);
        return screen == null || isRecordedScreen(screen);
    }

    /** Inventory-like screens are recorded (and drawn over) unless a text field has focus. */
    public static boolean isRecordedScreen(Screen screen) {
        return BKConfig.get().recordInContainerScreens
                && screen instanceof AbstractContainerScreen<?>
                && !(screen.getFocused() instanceof EditBox);
    }

    // ---------------------------------------------------------------- sequence building

    /**
     * Whether the settings let this stroke through: its key group (by the current bindings; the wheel
     * is an action input), or the event switch. The settings preview filters with the same rule.
     */
    public static boolean isShown(Stroke stroke) {
        BKConfig cfg = BKConfig.get();
        return switch (stroke.kind) {
            case KEY, MOUSE -> cfg.isShown(KeyGroups.of(stroke.key, Minecraft.getInstance().options));
            case SCROLL -> cfg.isShown(KeyGroup.FUNCTION);
            case ENV -> cfg.isShown(stroke.env);
        };
    }

    /**
     * Whether {@code stroke} starts a new sequence after {@code row} (null: none yet): after a pause
     * longer than the "new row" setting, or when the row already has the most groups per line. Same
     * tick strokes always join; environment events that keep coming (a mob's hits) stay one sequence.
     * Shared with the settings preview.
     */
    public static boolean startsNewRow(@Nullable Row row, Stroke stroke, BKConfig cfg) {
        if (row == null || row.groups.isEmpty()) {
            return true;
        }
        boolean sameTick = row.lastGroup().tick == stroke.tick;
        long gap = stroke.nanos - row.lastNanos;
        boolean envBurst = stroke.kind == Stroke.Kind.ENV && row.lastGroup().last().kind == Stroke.Kind.ENV
                && gap <= HIT_CHAIN_NANOS;
        boolean pause = gap > cfg.newRowAfterMs * 1_000_000L && !envBurst;
        boolean full = !sameTick && row.groups.size() >= cfg.maxGroupsPerRow;
        return pause || full;
    }

    private static void add(Stroke stroke) {
        BKConfig cfg = BKConfig.get();
        Row row = ROWS.peekLast();
        if (startsNewRow(row, stroke, cfg)) { // a sequence never grows beyond one line
            if (historyHeld) {
                // history: every sequence stays, newer ones pile up next to the older ones
                while (ROWS.size() >= MAX_HISTORY_ROWS) {
                    ROWS.removeFirst();
                }
            } else {
                // at most maxRows sequences on screen: anything already fading goes at once, the oldest
                // ones beyond the limit fade out (history kept by the history key fades out together)
                ROWS.removeIf(r -> r.expireNanos > 0);
                int surplus = ROWS.size() - (cfg.maxRows - 1); // the new row takes one place
                for (Row r : ROWS) {
                    if (surplus-- <= 0) {
                        break;
                    }
                    r.expireNanos = stroke.nanos;
                }
            }
            row = new Row();
            ROWS.addLast(row);
        }
        Group group = row.groups.isEmpty() ? null : row.lastGroup();
        if (group == null || group.tick != stroke.tick) {
            group = new Group(stroke.tick);
            row.groups.add(group);
        }
        group.strokes.add(stroke);
        stroke.rowId = row.id;
        row.lastNanos = stroke.nanos;
        for (Consumer<Stroke> listener : LISTENERS) {
            listener.accept(stroke);
        }
    }

    private static void release(InputConstants.Key key) {
        long now = System.nanoTime();
        for (Row row : ROWS) {
            for (Group group : row.groups) {
                for (Stroke s : group.strokes) {
                    if (s.releaseNanos < 0 && key.equals(s.key)) {
                        s.releaseNanos = now;
                    }
                }
            }
        }
    }

    private static void prune(long now) {
        if (historyHeld) {
            return; // the history is kept (its size is capped when rows are added)
        }
        long keep = BKConfig.get().fadeAfterMs * 1_000_000L + FADE_NANOS;
        ROWS.removeIf(r -> r.expireNanos > 0 && now - r.expireNanos > EXPIRE_NANOS);
        while (!ROWS.isEmpty() && now - idleSince(ROWS.peekFirst()) > keep && !anyHeld(ROWS.peekFirst())) {
            ROWS.removeFirst();
        }
    }

    private static boolean anyHeld(Row row) {
        long now = System.nanoTime();
        for (Group g : row.groups) {
            for (Stroke s : g.strokes) {
                // a release can be missed (e.g. focus loss), so holding is capped
                if (s.isHeld() && now - s.nanos < MAX_HOLD_NANOS) {
                    return true;
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- access

    /** Rows oldest first. The returned list must only be used on the client thread. */
    public static List<Row> rows() {
        return List.copyOf(ROWS);
    }

    public static void clear() {
        ROWS.clear();
    }

    /** Puts rows saved with {@link #rows()} back (the self test borrows an empty screen). */
    public static void restore(List<Row> rows) {
        ROWS.clear();
        ROWS.addAll(rows);
    }

    /** Lets the self test observe every recorded stroke. */
    public static void addListener(Consumer<Stroke> listener) {
        LISTENERS.add(listener);
    }
}
