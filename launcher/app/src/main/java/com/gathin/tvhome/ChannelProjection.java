package com.gathin.tvhome;

/** Geometry shared by the grid and the channel preview. */
final class ChannelProjection {
    // At t=0 the viewport covers the screen. At t=1 it covers one tile.
    static float scale(float t, float tileFraction) {
        return 1f / (1f - t + tileFraction * t);
    }

    static int neighbor(int index, int direction, int distance, int count) {
        return Math.floorMod(index + direction * distance, count);
    }
}
