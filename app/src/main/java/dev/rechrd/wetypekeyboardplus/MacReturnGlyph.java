package dev.rechrd.wetypekeyboardplus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Imported glyph data (not a new drawing) from WeType macOS 3.0.4 (702),
 * Flutter candidate/icons/icon_v_list_enter.svg. Only the exact original
 * white path is packaged. The two source background rectangles are omitted
 * because both Android floating panels already share their own badge.
 */
final class MacReturnGlyph {
    static final String APK_ENTRY = "assets/panel/mac_v_list_enter.path";
    static final int VIEWPORT = 18;
    static final int BADGE_DESIGN = 60;
    static final int FALLBACK_DESIGN = 40;
    private static final int MAX_BYTES = 2048;
    private static final String NUMBER = "[-+]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)";
    private static final String POINT = "\\s*" + NUMBER + "\\s*[,\\s]\\s*" + NUMBER + "\\s*";
    // The imported asset is one filled polygon, M/L/H/V/Z only. Reject
    // malformed data instead of passing it to the small path reader.
    private static final String SEGMENT = "(?:L" + POINT + "|[HV]\\s*" + NUMBER + "\\s*)";
    private static final Pattern POLYGON = Pattern.compile("M" + POINT + SEGMENT + "{2,}Z");

    private MacReturnGlyph() {}

    static String readPath(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[256];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (output.size() + count > MAX_BYTES) {
                throw new IOException("Return glyph asset is too large");
            }
            output.write(buffer, 0, count);
        }
        String data = new String(output.toByteArray(), StandardCharsets.UTF_8);
        if (!POLYGON.matcher(data).matches()) {
            throw new IOException("Return glyph asset is not a single filled polygon");
        }
        // Do not normalize, scale, or regenerate any source coordinates.
        return data;
    }

    static int iconSlotDesign(boolean macAssetAvailable) {
        return macAssetAvailable ? BADGE_DESIGN : FALLBACK_DESIGN;
    }

    static float scaleForBadge(int width, int height) {
        return Math.min(width, height) / (float) VIEWPORT;
    }
}
