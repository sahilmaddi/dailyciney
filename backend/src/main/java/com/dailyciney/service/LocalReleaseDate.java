package com.dailyciney.service;

import com.dailyciney.model.CountryRelease;
import com.dailyciney.model.Movie;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

/**
 * Which opening date a member in a given country should see for a film: the date in their country; for a
 * Hollywood or British film with no date there, its US or UK date (as the calendar does); otherwise its first
 * date anywhere.
 */
public record LocalReleaseDate(LocalDate date, String countryCode, boolean local) {

    private static final Set<String> STAND_IN = Set.of("US", "GB");

    public static LocalReleaseDate of(Movie movie, String region) {
        String r = region == null || region.isBlank() ? null : region.trim().toUpperCase(Locale.ROOT);
        if (r != null && r.length() == 2) {
            CountryRelease here = earliest(movie, r);
            if (here != null) return new LocalReleaseDate(here.getReleaseDate(), r, true);
            if (madeIn(movie, STAND_IN)) {
                CountryRelease standIn = movie.getCountryReleases().stream()
                        .filter(cr -> cr.getReleaseDate() != null && STAND_IN.contains(cr.getCountryCode()))
                        .min(Comparator.comparing(CountryRelease::getReleaseDate)).orElse(null);
                if (standIn != null) return new LocalReleaseDate(standIn.getReleaseDate(), standIn.getCountryCode(), false);
            }
        }
        CountryRelease first = movie.getCountryReleases().stream()
                .filter(cr -> cr.getReleaseDate() != null)
                .min(Comparator.comparing(CountryRelease::getReleaseDate)).orElse(null);
        if (first != null) return new LocalReleaseDate(first.getReleaseDate(), first.getCountryCode(), r == null);
        return movie.getPrimaryReleaseDate() == null ? null
                : new LocalReleaseDate(movie.getPrimaryReleaseDate(), null, r == null);
    }

    private static CountryRelease earliest(Movie movie, String country) {
        return movie.getCountryReleases().stream()
                .filter(cr -> cr.getReleaseDate() != null && country.equalsIgnoreCase(cr.getCountryCode()))
                .min(Comparator.comparing(CountryRelease::getReleaseDate)).orElse(null);
    }

    private static boolean madeIn(Movie m, Set<String> countries) {
        String origin = m.getOriginCountries();
        if (origin == null) return false;
        for (String c : origin.split("[,;\\s]+")) {
            if (countries.contains(c.trim().toUpperCase(Locale.ROOT))) return true;
        }
        return false;
    }

    /** "in India" / "in the United States" / "" when the country isn't known. */
    public String wherePhrase() {
        if (countryCode == null) return "";
        String name = CountryMetadata.countryName(countryCode);
        boolean the = Set.of("US", "GB", "AE", "NL", "PH", "CZ").contains(countryCode);
        return " in " + (the ? "the " : "") + name;
    }
}
