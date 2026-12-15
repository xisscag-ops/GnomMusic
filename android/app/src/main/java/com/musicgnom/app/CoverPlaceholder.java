package com.musicgnom.app;

/** Recognizes the white Muzmo headphones placeholder, not arbitrary logos or album text. */
final class CoverPlaceholder {
    private CoverPlaceholder() {}

    // Use a normalized grid so the same test works on tags and recompressed JPEGs.
    interface Pixels {
        int rgb(int x, int y);
    }

    static boolean isMuzmo(int width, int height, Pixels pixels) {
        if (width < 32 || height < 32) return false;
        int light = 0, redLogo = 0, blackLogo = 0, ear = 0, band = 0, blueText = 0;
        for (int y = 0; y < 48; y++) {
            for (int x = 0; x < 48; x++) {
                int rgb = pixels.rgb((2 * x + 1) * width / 96, (2 * y + 1) * height / 96);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (r > 184 && g > 184 && b > 184) light++;
                boolean red = r > 135 && r > g + 55 && r > b + 45;
                // Black "muz", red "mo", then the red ear cup under a cyan headband.
                if (y >= 15 && y <= 24) {
                    if (x >= 4 && x < 20 && r < 100 && g < 100 && b < 100) blackLogo++;
                    if (x >= 18 && x < 30 && red) redLogo++;
                }
                if (x >= 29 && x <= 40) {
                    if (y >= 18 && y <= 29 && red) ear++;
                    if (y >= 5 && y <= 17 && b > 155 && b > r + 60 && g > r + 25) band++;
                }
                if (y >= 32 && b > r + 45 && b > g + 20 && r < 105) blueText++;
            }
        }
        return light > 1350 && blackLogo >= 6 && redLogo >= 10 &&
            ear >= 10 && band >= 12 && blueText >= 22;
    }
}
