package com.dailyciney.dto;

import com.dailyciney.model.Movie;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Ratings from other sites, each with a link: the film's own page when its id is known, otherwise a search.
 * Null scores mean the site has no score for the film (yet).
 */
public record ExternalRatingsDto(
        Double imdbRating,
        Integer imdbVotes,
        String imdbUrl,
        Integer rottenTomatoes,
        String rottenTomatoesUrl,
        Integer metascore,
        String metacriticUrl,
        Double tmdbRating,
        Integer tmdbVotes,
        String tmdbUrl,
        String letterboxdUrl,
        Instant updatedAt
) {
    public static ExternalRatingsDto of(Movie m) {
        return of(m, null, null);
    }

    /**
     * As {@link #of(Movie)}, with an IMDb rating to use when the film has none saved yet (e.g. straight from IMDb's
     * ratings file when its IMDb id was found after the last ratings pass).
     */
    public static ExternalRatingsDto of(Movie m, Double imdbFallback, Integer imdbVotesFallback) {
        String title = m.getTitle() == null ? "" : m.getTitle();
        String year = m.getPrimaryReleaseDate() == null ? "" : " " + m.getPrimaryReleaseDate().getYear();
        String imdbId = m.getImdbId();
        boolean hasImdb = imdbId != null && imdbId.matches("tt\\d{5,10}");

        String imdbUrl = hasImdb
                ? "https://www.imdb.com/title/" + imdbId + "/"
                : "https://www.imdb.com/find/?s=tt&ttype=ft&q=" + enc(title + year);
        String rtUrl = m.getRtId() != null
                ? "https://www.rottentomatoes.com/" + m.getRtId()
                : "https://www.rottentomatoes.com/search?search=" + enc(title);
        String mcUrl = m.getMetacriticId() != null
                ? "https://www.metacritic.com/" + m.getMetacriticId() + "/"
                : "https://www.metacritic.com/search/" + enc(title) + "/?category=2";
        String tmdbId = m.getTmdbId() != null ? String.valueOf(m.getTmdbId()) : m.getTmdbRef();
        String tmdbUrl = tmdbId != null
                ? "https://www.themoviedb.org/movie/" + tmdbId
                : "https://www.themoviedb.org/search/movie?query=" + enc(title);
        String letterboxdUrl = m.getLetterboxdId() != null
                ? "https://letterboxd.com/film/" + m.getLetterboxdId() + "/"
                : hasImdb
                ? "https://letterboxd.com/imdb/" + imdbId + "/"
                : "https://letterboxd.com/search/films/" + enc(title) + "/";

        boolean hasTmdbRating = m.getVoteCount() != null && m.getVoteCount() > 0
                && m.getVoteAverage() != null && m.getVoteAverage() > 0;
        return new ExternalRatingsDto(
                m.getImdbRating() != null ? m.getImdbRating() : imdbFallback,
                m.getImdbRating() != null ? m.getImdbVotes() : (imdbFallback != null ? imdbVotesFallback : m.getImdbVotes()),
                imdbUrl,
                m.getRtScore(), rtUrl,
                m.getMetascore(), mcUrl,
                hasTmdbRating ? Math.round(m.getVoteAverage() * 10) / 10.0 : null,
                hasTmdbRating ? m.getVoteCount() : null,
                tmdbUrl,
                letterboxdUrl,
                m.getRatingsUpdatedAt());
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
