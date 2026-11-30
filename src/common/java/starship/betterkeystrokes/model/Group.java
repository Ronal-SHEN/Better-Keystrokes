package starship.betterkeystrokes.model;

import java.util.ArrayList;
import java.util.List;

/** Strokes that happened in the same client tick. More than one is drawn wrapped in [ ]. */
public final class Group {
    public final long tick;
    public final List<Stroke> strokes = new ArrayList<>(2);

    public Group(long tick) {
        this.tick = tick;
    }

    public Stroke first() {
        return strokes.getFirst();
    }

    public Stroke last() {
        return strokes.getLast();
    }
}
