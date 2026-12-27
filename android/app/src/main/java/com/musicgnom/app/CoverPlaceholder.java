package com.musicgnom.app;

/** Filter download-site branding without treating ordinary album lettering as ads. */
final class CoverPlaceholder {
    private CoverPlaceholder() {}

    private static final java.util.regex.Pattern DOMAIN = java.util.regex.Pattern.compile(
        "(?iu)(?<![\\p{L}0-9-])(?:www\\s*\\.\\s*)?[\\p{L}0-9-]{3,48}\\s*[.·•]\\s*" +
        "(?:ru|net|com|org|su|me|fm|cc|uz|kz|ua|xyz|biz|top|club|online|pro|music|site|info|рф)(?![\\p{L}0-9])");

    // OCR often splits the logo, drops the dot or reads I as 1 and X as Cyrillic Х.
    private static final java.util.regex.Pattern AUDMIX = java.util.regex.Pattern.compile(
        "(?iu)(?<![\\p{L}0-9])(?:www[\\s.]+)?[aа]ud[\\s_-]*[mм][iіl1|!][xх][\\s.·•_-]*n[eе][tт](?![\\p{L}0-9])");
    private static final java.util.regex.Pattern LIGHTAUDIO = java.util.regex.Pattern.compile(
        "(?iu)(?<![\\p{L}0-9])(?:www[\\s.]+)?light[\\s._-]*audio[\\s.·_-]*ru(?![\\p{L}0-9])");

    static String stripDomains(String title) {
        String withoutBrands = LIGHTAUDIO.matcher(AUDMIX.matcher(title).replaceAll(" ")).replaceAll(" ");
        return DOMAIN.matcher(withoutBrands).replaceAll(" ");
    }

    static boolean hasSite(String text) {
        String folded = text.toLowerCase(java.util.Locale.ROOT).replace('о','o').replace('е','e')
            .replace('т','t').replace('м','m').replace('у','y');
        if (AUDMIX.matcher(text).find() || LIGHTAUDIO.matcher(text).find() || DOMAIN.matcher(folded).find()) return true;
        String compact = folded.replaceAll("[^a-z0-9]", "").replace('0','o');
        return compact.contains("lightaudioru") || compact.contains("audmixnet") || compact.contains("muzfonet") || compact.contains("muzmoru") ||
            compact.contains("muzmonet") || compact.contains("mp3partynet");
    }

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
