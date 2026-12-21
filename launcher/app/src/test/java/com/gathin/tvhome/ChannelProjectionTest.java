package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ChannelProjectionTest {
    @Test public void tileAndPreviewStayAlignedDuringZoom() {
        for (float size : new float[]{380f / 1900f, 210f / 1060f}) {
            assertEquals(1f, ChannelProjection.scale(0f, size), .00001f);
            assertEquals(1f, size * ChannelProjection.scale(1f, size), .00001f);
            for (float offset : new float[]{-607f, -202f, 202f, 607f}) {
                for (int frame=0; frame<=28; frame++) {
                    float t = frame / 28f;
                    t = t * t * (3 - 2*t);
                    float scale = ChannelProjection.scale(t, size);
                    float gridCenter = offset * scale - offset * t * scale;
                    float previewCenter = offset * (1-t) * scale;
                    assertEquals(gridCenter, previewCenter, .001f);
                }
            }
        }
    }

    @Test public void channelSearchWrapsInBothDirections() {
        assertEquals(17, ChannelProjection.neighbor(0, -1, 1, 18));
        assertEquals(0, ChannelProjection.neighbor(17, 1, 1, 18));
        assertEquals(12, ChannelProjection.neighbor(11, 1, 1, 18));
        assertEquals(16, ChannelProjection.neighbor(0, -1, 2, 18));
    }
}
