package starship.betterkeystrokes.model;

import java.util.ArrayList;
import java.util.List;

/** A burst of input; a pause longer than the configured gap starts a new row. */
public final class Row {
    private static long nextId;

    /** Increasing per sequence (lets tests tell sequences apart after they left the screen). */
    public final long id = nextId++;
    public final List<Group> groups = new ArrayList<>();
    /** Time of the latest stroke, drives fading. */
    public long lastNanos;
    /** Set when the row was pushed out by newer rows (over the row limit); it then fades quickly. */
    public long expireNanos;

    /** Render state: animated distance from the anchor in pixels (NaN until first drawn). */
    public float slide = Float.NaN;

    public Group lastGroup() {
        return groups.getLast();
    }
}
