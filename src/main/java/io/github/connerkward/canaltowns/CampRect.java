package io.github.connerkward.canaltowns;

/** Footprint rectangle of a bridge camp part in site (u, v). Pure data, so the layout can be tested without a running game. */
record CampRect(int u0, int v0, int u1, int v1) {
    /** Rows from the end of an approach to its barricade: clear of the bridge's own rectangle, or the layout refuses it (it always did up to 0.7.22). */
    static final int BARRICADE_OFF = 4;

    boolean hit(CampRect o, int pad) { return u0 - pad <= o.u1 && o.u0 - pad <= u1 && v0 - pad <= o.v1 && o.v0 - pad <= v1; }
}
