package starship.betterkeystrokes.render;

import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.model.Group;
import starship.betterkeystrokes.model.Row;
import starship.betterkeystrokes.model.Stroke;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Plain text form of a sequence, e.g. {@code [Mouse1 + (12ms) W] + (43ms) Space}:
 * strokes of the same tick are wrapped in brackets, neighbours are joined by "+" and the time
 * between them. The HUD draws these pieces (mouse buttons and the wheel as a mouse icon); the self
 * test reports their text.
 */
public final class StrokeText {
    /** What a piece of text is, so the HUD can colour it. */
    public enum Tone { KEY, HELD, HIGHLIGHT, HIGHLIGHT_HELD, ENV, SEP }

    /** Plain text name of the mouse icon; KeyLabels names buttons "Mouse1".."Mouse8". */
    private static final String MOUSE = "Mouse";

    /**
     * A piece of text. Mouse buttons and the wheel carry an {@code icon} from the pixel icon font
     * (one character wide instead of "Mouse1"); {@code text} is then only used for plain text.
     */
    public record Piece(String text, Tone tone, char icon) {
        public Piece(String text, Tone tone) {
            this(text, tone, Glyphs.NONE);
        }

        public boolean hasIcon() {
            return icon != Glyphs.NONE;
        }
    }

    private StrokeText() {
    }

    /** The whole row as one string, timing included. */
    public static String plain(Row row) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < row.groups.size(); k++) {
            if (k > 0) {
                append(sb, connector(row.groups.get(k - 1).last().gapTo(row.groups.get(k).first()), true));
            }
            append(sb, group(row.groups.get(k), true, true));
        }
        return sb.toString();
    }

    private static void append(StringBuilder sb, List<Piece> pieces) {
        for (Piece p : pieces) {
            sb.append(p.text());
        }
    }

    /** One same-tick group; with {@code brackets}, more than one stroke is wrapped in [ ]. */
    public static List<Piece> group(Group group, boolean timing, boolean brackets) {
        List<Piece> pieces = new ArrayList<>();
        boolean bracket = brackets && group.strokes.size() > 1;
        if (bracket) {
            pieces.add(new Piece("[", Tone.SEP));
        }
        for (int i = 0; i < group.strokes.size(); i++) {
            Stroke s = group.strokes.get(i);
            if (i > 0) {
                pieces.addAll(connector(group.strokes.get(i - 1).gapTo(s), timing));
            }
            pieces.addAll(strokePieces(s));
        }
        if (bracket) {
            pieces.add(new Piece("]", Tone.SEP));
        }
        return pieces;
    }

    /** " + (43ms) " between two strokes, or " + " when timing is off. */
    public static List<Piece> connector(long gapNanos, boolean timing) {
        return List.of(new Piece(timing ? " + (" + formatGap(gapNanos) + ") " : " + ", Tone.SEP));
    }

    /**
     * Mouse buttons are a letter-sized solid mouse icon plus the button number ("🖱5"); the wheel is
     * the same mouse plus an up / down arrow icon ("🖱↑ x3"). All of it is drawn in the key colour.
     */
    private static List<Piece> strokePieces(Stroke s) {
        if (s.kind == Stroke.Kind.MOUSE) {
            String number = label(s).substring(MOUSE.length()); // "Mouse5" -> "5"
            return List.of(new Piece(MOUSE, tone(s), Glyphs.MOUSE_SOLID), new Piece(number, tone(s)));
        }
        if (s.kind == Stroke.Kind.SCROLL) {
            boolean up = s.scrollDirection > 0;
            List<Piece> wheel = new ArrayList<>(List.of(new Piece("Wheel", tone(s), Glyphs.MOUSE_SOLID),
                    new Piece(up ? "Up" : "Down", tone(s), up ? Glyphs.ARROW_UP : Glyphs.ARROW_DOWN)));
            if (s.count > 1) {
                wheel.add(new Piece(" x" + s.count, tone(s)));
            }
            return wheel;
        }
        return List.of(new Piece(label(s), tone(s)));
    }

    private static Tone tone(Stroke s) {
        if (s.kind == Stroke.Kind.ENV) {
            return Tone.ENV;
        }
        boolean highlighted = s.key != null && BKConfig.get().isHighlighted(s.key);
        if (highlighted) {
            return s.isHeld() ? Tone.HIGHLIGHT_HELD : Tone.HIGHLIGHT;
        }
        return s.isHeld() ? Tone.HELD : Tone.KEY;
    }

    /** "W", "Space", "Mouse1", "WheelDown x3", "Hit x2". */
    public static String label(Stroke s) {
        String name = switch (s.kind) {
            case KEY, MOUSE -> KeyLabels.of(s.key).text();
            case SCROLL -> s.scrollDirection > 0 ? "WheelUp" : "WheelDown";
            case ENV -> EnvStyles.envText(s.env).getString();
        };
        boolean counted = s.kind == Stroke.Kind.SCROLL || s.kind == Stroke.Kind.ENV;
        return counted && s.count > 1 ? name + " x" + s.count : name;
    }

    static String formatGap(long nanos) {
        long ms = Math.max(0, nanos / 1_000_000L);
        if (ms < 1000) {
            return ms + "ms";
        }
        if (ms < 10_000) {
            return String.format(Locale.ROOT, "%.1fs", ms / 1000.0);
        }
        return (ms / 1000) + "s";
    }
}
