package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.Assert.*;

public class MacReturnGlyphTest {
    private String read(String data) throws IOException {
        return MacReturnGlyph.readPath(
                new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void sourceCoordinatesAreReadVerbatimWithoutRedrawing() throws Exception {
        // A synthetic example using the same M/L/H/V/Z syntax and numeric precision.
        String sample = "M2.125 3.876L5.12345 4.876H1V9Z";
        assertEquals(sample, read(sample));
    }

    @Test
    public void actualImportedGlyphHasVerbatimSourceDigestAndCanBeLoaded() throws Exception {
        Path path = Path.of("src/main/assets/panel/mac_v_list_enter.path");
        if (!Files.isRegularFile(path)) {
            path = Path.of("app/src/main/assets/panel/mac_v_list_enter.path");
        }
        byte[] content = Files.readAllBytes(path);
        assertEquals("572024877fa4b0fc2668f7fe4c436f9f2695f40848100b027c4fae3dffadba24",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
        assertEquals(new String(content, StandardCharsets.UTF_8),
                MacReturnGlyph.readPath(new ByteArrayInputStream(content)));
    }

    @Test
    public void malformedOrUnsupportedAssetIsRejected() {
        for (String data : new String[]{"", "M1 2LZ", "M1 2C2 3 4 5 6 7Z",
                "M1 2L3 4L5 6Z\n", "M1 2L3 4L5 6"}) {
            assertThrows(IOException.class, () -> read(data));
        }
    }

    @Test
    public void badgeRemainsSixtyAndFallbackKeepsOldFortySlot() {
        assertEquals(60, MacReturnGlyph.BADGE_DESIGN);
        assertEquals(60, MacReturnGlyph.iconSlotDesign(true));
        assertEquals(40, MacReturnGlyph.iconSlotDesign(false));
    }

    @Test
    public void importedEightBySixGlyphKeepsOriginalMacBadgeRatio() {
        // The exact source SVG path bounds: (5,6)-(13,12) within 18x18.
        for (int badge : new int[]{18, 36, 60, 90}) {
            float scale = MacReturnGlyph.scaleForBadge(badge, badge);
            assertEquals(badge * 8f / 18f, 8f * scale, 0.0001f);
            assertEquals(badge * 6f / 18f, 6f * scale, 0.0001f);
            assertEquals(badge / 2f, 9f * scale, 0.0001f);
        }
        assertEquals(16f, 8f * MacReturnGlyph.scaleForBadge(36, 36), 0.0001f);
        assertEquals(12f, 6f * MacReturnGlyph.scaleForBadge(36, 36), 0.0001f);
    }

    @Test
    public void rectangularBadgeUsesSmallerSideForUniformScaling() {
        assertEquals(2f, MacReturnGlyph.scaleForBadge(36, 54), 0.0001f);
        assertEquals(2f, MacReturnGlyph.scaleForBadge(54, 36), 0.0001f);
    }
}
