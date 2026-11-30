package starship.betterkeystrokes.render;

import starship.betterkeystrokes.compat.Compat;
import starship.betterkeystrokes.compat.Gfx;
import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.input.StrokeRecorder;
import starship.betterkeystrokes.model.Group;
import starship.betterkeystrokes.model.Row;
import starship.betterkeystrokes.model.Stroke;
import starship.betterkeystrokes.screen.BKConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the stroke sequence as one line of plain text per row (see {@link StrokeText}):
 * <pre>  [Mouse1 + (12ms) W] + (43ms) Space</pre>
 * Each row is one sequence (a burst of input). A finished sequence fades out as a whole while
 * drifting away from the anchor; the remaining rows glide into place. While the history key is
 * held nothing fades and the rows pile up away from the anchor.
 */
public final class KeystrokeHud {
    // Geometry in unscaled GUI pixels.
    /** One line of text (9px) plus padding. */
    static final int ROW_H = 11;
    static final int ROW_PITCH = ROW_H + 1;
    static final int PAD_X = 3;
    static final int TEXT_Y = 2;

    static final long FADE_OUT_NANOS = 700_000_000L;
    static final long FADE_IN_NANOS = 150_000_000L;
    /** How far a fading row drifts away from the anchor. */
    static final float DRIFT = 5f;

    private static final int KEY_COLOR = 0xFFFFFF;
    /** Keys that are still held down. */
    private static final int HELD_COLOR = 0xFFFF55;
    /** Keys the player picked to highlight, released / still held. */
    public static final int HIGHLIGHT_COLOR = 0x55FFFF;
    private static final int HIGHLIGHT_HELD_COLOR = 0x55FF55;
    private static final int ENV_COLOR = 0xFF7070;
    /** "+", timing, brackets. */
    private static final int SEP_COLOR = 0xA0A0A0;
    private static final String ELLIPSIS = "...";

    private static long lastFrameNanos;

    /** Screen-space rectangle of the drawn overlay. */
    public record Bounds(int x0, int y0, int x1, int y1) {
        public boolean contains(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }

        public boolean isEmpty() {
            return x1 <= x0 || y1 <= y0;
        }
    }

    private KeystrokeHud() {
    }

    /** Hook from the HUD mixin: draws on top of the vanilla HUD. */
    public static void renderInGame(Gfx graphics) {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = Compat.screen(mc);
        if (screen instanceof BKConfigScreen || (screen != null && StrokeRecorder.isRecordedScreen(screen))) {
            return; // the config screen draws a draggable copy; inventories draw it on top of themselves
        }
        renderLive(graphics);
    }

    /** Hook from the screen mixin: inventories, where clicks are recorded, get the overlay on top. */
    public static void renderOverScreen(Screen screen, Gfx graphics) {
        if (StrokeRecorder.isRecordedScreen(screen)) {
            renderLive(graphics);
        }
    }

    private static void renderLive(Gfx graphics) {
        Minecraft mc = Minecraft.getInstance();
        BKConfig cfg = BKConfig.get();
        if (!cfg.enabled || mc.player == null || (cfg.hideWithF1 && Compat.isHudHidden(mc))) {
            return;
        }
        List<Row> rows = StrokeRecorder.rows();
        if (!rows.isEmpty()) {
            graphics.nextStratum(); // above chat and everything else drawn so far
            render(graphics, rows, System.nanoTime(), false);
        }
    }

    /**
     * Draws rows (oldest first) at the configured anchor.
     *
     * @param preview static drawing for the config screen: no fading, no animation
     */
    public static Bounds render(Gfx graphics, List<Row> rows, long now, boolean preview) {
        BKConfig cfg = BKConfig.get();
        Font font = Minecraft.getInstance().font;
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        float scale = cfg.scale;
        float anchorX = cfg.posX * screenW;
        float anchorY = cfg.posY * screenH;
        float dt = preview || lastFrameNanos == 0 ? 0f : Math.min(0.1f, (now - lastFrameNanos) / 1e9f);
        if (!preview) {
            lastFrameNanos = now;
        }

        // room between the anchor and the screen edge(s), in unscaled pixels
        float room = switch (cfg.align) {
            case LEFT -> screenW - anchorX;
            case RIGHT -> anchorX;
            case CENTER -> 2 * Math.min(anchorX, screenW - anchorX);
        };
        int maxWidth = Math.max(40, (int) (room / scale) - 2);

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        graphics.pose().pushMatrix();
        graphics.pose().translate(anchorX, anchorY);
        graphics.pose().scale(scale, scale);
        int slot = 0;
        for (int i = rows.size() - 1; i >= 0; i--, slot++) { // newest first
            Row row = rows.get(i);
            if (row.groups.isEmpty()) {
                continue;
            }
            float fade = preview ? 1f : fadeOut(row, now, cfg);
            float alpha = preview ? 1f : fade * fadeIn(row, now);
            if (alpha <= 0.02f) {
                continue;
            }
            // glide towards this row's slot (rows move up / down as new sequences start)
            float target = slot * ROW_PITCH;
            if (preview || Float.isNaN(row.slide)) {
                row.slide = preview ? target : target - ROW_PITCH * 0.5f;
            }
            row.slide += (target - row.slide) * (1f - (float) Math.exp(-dt * 14f));
            float offset = row.slide + (1f - fade) * DRIFT; // fading rows drift away from the anchor

            int y = Math.round(cfg.newestAtBottom ? -offset - ROW_H : offset);
            float screenY = anchorY + y * scale;
            if (screenY + ROW_H * scale < 0 || screenY > screenH) {
                break; // a long history runs off the screen; older rows are further out still
            }
            Line line = layout(row, font, cfg.showTiming, cfg.showTickBrackets, maxWidth);
            int x = switch (cfg.align) {
                case LEFT -> 0;
                case CENTER -> -line.width / 2;
                case RIGHT -> -line.width;
            };
            draw(graphics, font, line, x, y, alpha, cfg.backgroundAlpha);
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x + line.width);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y + ROW_H);
        }
        graphics.pose().popMatrix();
        if (minX == Integer.MAX_VALUE) {
            return new Bounds(0, 0, 0, 0);
        }
        return new Bounds((int) Math.floor(anchorX + minX * scale), (int) Math.floor(anchorY + minY * scale),
                (int) Math.ceil(anchorX + maxX * scale), (int) Math.ceil(anchorY + maxY * scale));
    }

    /** 1 while the sequence is active, then eases to 0 once it has been idle for the fade delay. */
    private static float fadeOut(Row row, long now, BKConfig cfg) {
        if (StrokeRecorder.isHistoryHeld()) {
            return 1f; // history key held: everything stays
        }
        float expire = 1f;
        if (row.expireNanos > 0) {
            expire = 1f - smoothstep((float) (now - row.expireNanos) / StrokeRecorder.EXPIRE_NANOS);
        }
        if (rowHasHeldKey(row, now)) {
            return expire;
        }
        long idle = now - StrokeRecorder.idleSince(row) - cfg.fadeAfterMs * 1_000_000L;
        float idleFade = idle <= 0 ? 1f : 1f - smoothstep((float) idle / FADE_OUT_NANOS);
        return Math.min(expire, idleFade);
    }

    private static float fadeIn(Row row, long now) {
        return smoothstep((float) (now - row.groups.getFirst().first().nanos) / FADE_IN_NANOS);
    }

    static float smoothstep(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    private static boolean rowHasHeldKey(Row row, long now) {
        for (Group group : row.groups) {
            for (Stroke s : group.strokes) {
                if (s.isHeld() && now - s.nanos < StrokeRecorder.MAX_HOLD_NANOS) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------- layout

    /** The pieces of one row and its width including padding. */
    private record Line(List<StrokeText.Piece> pieces, int width) {
    }

    /** Lays a row out; when it is wider than the room available the oldest groups are cut off ("..."). */
    private static Line layout(Row row, Font font, boolean timing, boolean brackets, int maxWidth) {
        int n = row.groups.size();
        List<List<StrokeText.Piece>> bodies = new ArrayList<>(n);
        List<List<StrokeText.Piece>> connectors = new ArrayList<>(n); // connectors.get(k) joins group k-1 and k
        int[] bodyWidths = new int[n];
        int[] connectorWidths = new int[n];
        for (int k = 0; k < n; k++) {
            Group group = row.groups.get(k);
            List<StrokeText.Piece> connector = k == 0 ? List.of()
                    : StrokeText.connector(row.groups.get(k - 1).last().gapTo(group.first()), timing);
            List<StrokeText.Piece> body = StrokeText.group(group, timing, brackets);
            connectors.add(connector);
            bodies.add(body);
            connectorWidths[k] = width(font, connector);
            bodyWidths[k] = width(font, body);
        }
        int start = 0;
        int width;
        while (true) {
            // a cut-off row starts with "..." and the connector from the hidden group
            width = 2 * PAD_X + (start > 0 ? font.width(ELLIPSIS) + connectorWidths[start] : 0);
            for (int k = start; k < n; k++) {
                width += bodyWidths[k] + (k > start ? connectorWidths[k] : 0);
            }
            if (width <= maxWidth || start == n - 1) {
                break;
            }
            start++;
        }
        List<StrokeText.Piece> pieces = new ArrayList<>();
        if (start > 0) {
            pieces.add(new StrokeText.Piece(ELLIPSIS, StrokeText.Tone.SEP));
            pieces.addAll(connectors.get(start));
        }
        for (int k = start; k < n; k++) {
            if (k > start) {
                pieces.addAll(connectors.get(k));
            }
            pieces.addAll(bodies.get(k));
        }
        return new Line(pieces, width);
    }

    private static int width(Font font, List<StrokeText.Piece> pieces) {
        int w = 0;
        for (StrokeText.Piece p : pieces) {
            w += p.hasIcon() ? font.width(Glyphs.icon(p.icon())) : font.width(p.text());
        }
        return w;
    }

    // ------------------------------------------------------------------------------- drawing

    private static void draw(Gfx g, Font font, Line line, int x, int y, float a, int backgroundAlpha) {
        int bgAlpha = Math.round(backgroundAlpha * a);
        if (bgAlpha > 0) {
            g.fill(x, y, x + line.width(), y + ROW_H, bgAlpha << 24);
        }
        int cx = x + PAD_X;
        for (StrokeText.Piece p : line.pieces()) {
            int rgb = switch (p.tone()) {
                case KEY -> KEY_COLOR;
                case HELD -> HELD_COLOR;
                case HIGHLIGHT -> HIGHLIGHT_COLOR;
                case HIGHLIGHT_HELD -> HIGHLIGHT_HELD_COLOR;
                case ENV -> ENV_COLOR;
                case SEP -> SEP_COLOR;
            };
            if (p.hasIcon()) {
                g.text(font, Glyphs.icon(p.icon()), cx, y + TEXT_Y, argb(rgb, a), true);
                cx += font.width(Glyphs.icon(p.icon()));
            } else {
                g.text(font, p.text(), cx, y + TEXT_Y, argb(rgb, a), true);
                cx += font.width(p.text());
            }
        }
    }

    static int argb(int rgb, float alpha) {
        int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
