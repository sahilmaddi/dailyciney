package com.dailyciney.service;

import java.util.HashMap;
import java.util.IllformedLocaleException;
import java.util.Locale;
import java.util.Map;

public final class CountryMetadata {

    private static final Map<String, String> COUNTRY_TO_CONTINENT = new HashMap<>();
    private static final Map<String, String> EXTRA_LANGUAGES = Map.ofEntries(
            Map.entry("cn", "Chinese (Mandarin/Cantonese)"),
            Map.entry("zh", "Chinese"),
            Map.entry("yue", "Cantonese"),
            Map.entry("hi", "Hindi"),
            Map.entry("ta", "Tamil"),
            Map.entry("te", "Telugu"),
            Map.entry("ml", "Malayalam"),
            Map.entry("kn", "Kannada"),
            Map.entry("mr", "Marathi"),
            Map.entry("bn", "Bengali"),
            Map.entry("pa", "Punjabi"),
            Map.entry("ja", "Japanese"),
            Map.entry("ko", "Korean"),
            Map.entry("fr", "French"),
            Map.entry("es", "Spanish"),
            Map.entry("de", "German"),
            Map.entry("it", "Italian"),
            Map.entry("pt", "Portuguese"),
            Map.entry("ar", "Arabic"),
            Map.entry("fa", "Persian"),
            Map.entry("tr", "Turkish"),
            Map.entry("th", "Thai"),
            Map.entry("vi", "Vietnamese"),
            Map.entry("id", "Indonesian"),
            Map.entry("tl", "Tagalog / Filipino"),
            Map.entry("yo", "Yoruba"),
            Map.entry("sw", "Swahili"),
            Map.entry("pl", "Polish"),
            Map.entry("sv", "Swedish"),
            Map.entry("da", "Danish"),
            Map.entry("no", "Norwegian"),
            Map.entry("fi", "Finnish"),
            Map.entry("nl", "Dutch"),
            Map.entry("el", "Greek"),
            Map.entry("ru", "Russian"),
            Map.entry("uk", "Ukrainian"),
            Map.entry("he", "Hebrew"),
            Map.entry("en", "English")
    );

    static {
        // North America & Caribbean
        for (String c : new String[]{"US", "CA", "MX", "CR", "PA", "GT", "HN", "SV", "NI", "BZ", "CU", "DO", "HT", "JM", "TT", "BS", "BB", "PR"}) {
            COUNTRY_TO_CONTINENT.put(c, "North America");
        }
        // South America
        for (String c : new String[]{"BR", "AR", "CL", "CO", "PE", "VE", "EC", "BO", "PY", "UY", "GY", "SR"}) {
            COUNTRY_TO_CONTINENT.put(c, "South America");
        }
        // Europe
        for (String c : new String[]{"GB", "FR", "DE", "ES", "IT", "PT", "NL", "BE", "CH", "AT", "SE", "NO", "DK", "FI", "IS", "IE",
                "PL", "CZ", "SK", "HU", "RO", "BG", "GR", "HR", "RS", "SI", "BA", "MK", "AL", "UA", "BY", "LT", "LV", "EE",
                "MD", "LU", "MT", "CY", "RU"}) {
            COUNTRY_TO_CONTINENT.put(c, "Europe");
        }
        // Asia & Middle East
        for (String c : new String[]{"IN", "JP", "KR", "CN", "HK", "TW", "TH", "VN", "PH", "ID", "MY", "SG", "PK", "BD", "LK", "NP",
                "MM", "KH", "LA", "MN", "KZ", "UZ", "IR", "IQ", "SA", "AE", "QA", "KW", "BH", "OM", "JO", "LB", "IL", "PS", "TR",
                "GE", "AM", "AZ", "SY", "YE", "AF"}) {
            COUNTRY_TO_CONTINENT.put(c, "Asia");
        }
        // Africa
        for (String c : new String[]{"NG", "EG", "ZA", "KE", "MA", "TN", "DZ", "GH", "ET", "TZ", "UG", "SN", "CI", "CM", "AO",
                "MZ", "ZW", "ZM", "RW", "SD", "LY", "BF", "ML", "NE", "MG", "MU", "NA", "BW"}) {
            COUNTRY_TO_CONTINENT.put(c, "Africa");
        }
        // Oceania
        for (String c : new String[]{"AU", "NZ", "FJ", "PG", "WS", "TO", "VU"}) {
            COUNTRY_TO_CONTINENT.put(c, "Oceania");
        }
    }

    private CountryMetadata() {}

    public static String normalizeCountryCode(String code) {
        if (code == null || code.isBlank()) {
            return "WW";
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    public static String countryName(String code) {
        String normalized = normalizeCountryCode(code);
        if ("WW".equals(normalized)) {
            return "Worldwide";
        }
        try {
            Locale locale = new Locale.Builder().setRegion(normalized).build();
            String name = locale.getDisplayCountry(Locale.ENGLISH);
            return (name == null || name.isBlank() || name.equals(normalized)) ? normalized : name;
        } catch (IllformedLocaleException e) {
            // Feeds occasionally carry non-ISO region codes; show the raw code instead of failing the sync.
            return normalized;
        }
    }

    public static String continent(String code) {
        String normalized = normalizeCountryCode(code);
        return COUNTRY_TO_CONTINENT.getOrDefault(normalized, "International");
    }

    public static String languageName(String langCode) {
        if (langCode == null || langCode.isBlank()) {
            return "Unknown";
        }
        String norm = langCode.trim().toLowerCase(Locale.ROOT);
        if (EXTRA_LANGUAGES.containsKey(norm)) {
            return EXTRA_LANGUAGES.get(norm);
        }
        Locale locale = Locale.forLanguageTag(norm);
        String name = locale.getDisplayLanguage(Locale.ENGLISH);
        return (name == null || name.isBlank() || name.equalsIgnoreCase(norm)) ? norm.toUpperCase(Locale.ROOT) : name;
    }
}
