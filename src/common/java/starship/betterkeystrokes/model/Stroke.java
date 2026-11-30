package starship.betterkeystrokes.model;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

/** One entry of the sequence: a key / mouse button press, a scroll, or an environment event. */
public final class Stroke {
    public enum Kind { KEY, MOUSE, SCROLL, ENV }

    public final Kind kind;
    /** Physical key for {@link Kind#KEY} and {@link Kind#MOUSE}. */
    public final InputConstants.@Nullable Key key;
    /** {@link Kind#SCROLL}: +1 wheel up, -1 wheel down. */
    public final int scrollDirection;
    public final @Nullable EnvEvent env;
    /** Extra info, e.g. the damage type of a {@link EnvEvent#HIT}. */
    public @Nullable String detail;
    /** {@link System#nanoTime()} of the press / event. */
    public final long nanos;
    /** Client tick counter when it happened; equal ticks are drawn as one bracketed group. */
    public final long tick;

    /** Merged repeats: wheel clicks in one direction, hits in a row. */
    public int count = 1;
    /** {@link Row#id} of the sequence it was added to. */
    public long rowId = -1;
    /** Last time a merged repeat happened. */
    public long lastNanos;
    /** When the key was released, -1 while it is still held. */
    public long releaseNanos = -1;

    private Stroke(Kind kind, InputConstants.@Nullable Key key, int scrollDirection, @Nullable EnvEvent env,
                   @Nullable String detail, long nanos, long tick) {
        this.kind = kind;
        this.key = key;
        this.scrollDirection = scrollDirection;
        this.env = env;
        this.detail = detail;
        this.nanos = nanos;
        this.lastNanos = nanos;
        this.tick = tick;
    }

    public static Stroke key(InputConstants.Key key, long nanos, long tick) {
        return new Stroke(key.getType() == InputConstants.Type.MOUSE ? Kind.MOUSE : Kind.KEY,
                key, 0, null, null, nanos, tick);
    }

    public static Stroke scroll(int direction, long nanos, long tick) {
        return new Stroke(Kind.SCROLL, null, direction, null, null, nanos, tick);
    }

    public static Stroke env(EnvEvent env, @Nullable String detail, long nanos, long tick) {
        return new Stroke(Kind.ENV, null, 0, env, detail, nanos, tick);
    }

    /**
     * Time from this stroke to the next one. Merged strokes (wheel x3, a hit chain) count from their
     * last repeat, unless that repeat came after {@code next} (a hit chain that went on in parallel).
     */
    public long gapTo(Stroke next) {
        long end = lastNanos <= next.nanos ? lastNanos : nanos;
        return next.nanos - end;
    }

    public boolean isHeld() {
        return (kind == Kind.KEY || kind == Kind.MOUSE) && releaseNanos < 0;
    }
}
