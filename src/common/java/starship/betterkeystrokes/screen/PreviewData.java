package starship.betterkeystrokes.screen;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.compat.InputCompat;
import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.input.StrokeRecorder;
import starship.betterkeystrokes.model.EnvEvent;
import starship.betterkeystrokes.model.Group;
import starship.betterkeystrokes.model.Row;
import starship.betterkeystrokes.model.Stroke;

import java.util.ArrayList;
import java.util.List;

/**
 * The sequences shown in the settings screen: the recent input, or a made-up sample while nothing
 * has been recorded. Either way the strokes are laid out again every frame with the current
 * settings and the recorder's own rules, so the preview follows every switch at once: key groups
 * and Hit (filtered out), new row after, keys per line and sequences on screen. Display-only
 * settings (timing, tick brackets, highlights, scale, alignment, background...) are applied when
 * the HUD draws it.
 */
public final class PreviewData {
    private PreviewData() {
    }

    public static List<Row> rows(List<Row> recorded) {
        List<Stroke> strokes = new ArrayList<>();
        if (recorded.isEmpty()) {
            sample(strokes);
        } else {
            for (Row row : recorded) {
                for (Group group : row.groups) {
                    strokes.addAll(group.strokes);
                }
            }
        }
        return layout(strokes, BKConfig.get());
    }

    /** New rows and groups exactly as the recorder would build them (strokes are not modified). */
    private static List<Row> layout(List<Stroke> strokes, BKConfig cfg) {
        List<Row> rows = new ArrayList<>();
        Row row = null;
        for (Stroke s : strokes) {
            if (!StrokeRecorder.isShown(s)) {
                continue;
            }
            if (StrokeRecorder.startsNewRow(row, s, cfg)) {
                row = new Row();
                rows.add(row);
            }
            if (row.groups.isEmpty() || row.lastGroup().tick != s.tick) {
                row.groups.add(new Group(s.tick));
            }
            row.lastGroup().strokes.add(s);
            row.lastNanos = Math.max(row.lastNanos, s.lastNanos);
        }
        return rows.subList(Math.max(0, rows.size() - cfg.maxRows), rows.size()); // the newest ones
    }

    /**
     * Oldest first, one sequence per key group, so every switch visibly changes something; the
     * newest (the only one shown with the default single sequence) is the README's example.
     */
    private static void sample(List<Stroke> out) {
        long t = System.nanoTime() - 2_500_000_000L;
        long tick = 0;
        // other: player list
        out.add(key(InputConstants.KEY_TAB, t, tick));
        // hotbar + wheel (function): pick a slot, scroll on
        out.add(key(InputConstants.KEY_1, t += ms(400), tick += 8));
        Stroke wheel = Stroke.scroll(-1, t += ms(60), ++tick);
        wheel.count = 2;
        wheel.lastNanos = t + ms(40);
        out.add(wheel);
        // movement: strafing
        out.add(key(InputConstants.KEY_A, t += ms(400), tick += 8));
        out.add(key(InputConstants.KEY_D, t += ms(61), ++tick));
        out.add(key(InputConstants.KEY_A, t += ms(55), ++tick));
        // sprint-jump-crit, then hit back: [Ctrl W] + Space + Mouse1 + Hit, W still held
        out.add(key(InputConstants.KEY_LCONTROL, t += ms(400), tick += 8));
        Stroke w = key(InputConstants.KEY_W, t + ms(4), tick);
        w.releaseNanos = -1;
        out.add(w);
        out.add(key(InputConstants.KEY_SPACE, t += ms(49), ++tick));
        out.add(mouse(InputConstants.MOUSE_BUTTON_LEFT, t += ms(51), ++tick));
        out.add(Stroke.env(EnvEvent.HIT, "mob_attack", t + ms(49), ++tick));
    }

    private static long ms(long ms) {
        return ms * 1_000_000L;
    }

    private static Stroke key(int code, long nanos, long tick) {
        Stroke s = Stroke.key(InputCompat.keyboard(code), nanos, tick);
        s.releaseNanos = nanos + ms(60);
        return s;
    }

    private static Stroke mouse(int button, long nanos, long tick) {
        Stroke s = Stroke.key(InputConstants.Type.MOUSE.getOrCreate(button), nanos, tick);
        s.releaseNanos = nanos + ms(60);
        return s;
    }
}
