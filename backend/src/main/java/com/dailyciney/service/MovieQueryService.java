package com.dailyciney.service;

import com.dailyciney.dto.*;
import com.dailyciney.model.*;
import com.dailyciney.repository.CountryReleaseRepository;
import com.dailyciney.repository.MovieRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
public class MovieQueryService {

    private final MovieRepository movieRepository;
    private final CountryReleaseRepository countryReleaseRepository;
    private final ImdbRatingsIndex imdbIndex;

    public MovieQueryService(MovieRepository movieRepository, CountryReleaseRepository countryReleaseRepository,
                             ImdbRatingsIndex imdbIndex) {
        this.imdbIndex = imdbIndex;
        this.movieRepository = movieRepository;
        this.countryReleaseRepository = countryReleaseRepository;
    }

    @Transactional(readOnly = true)
    public Page<MovieSummaryDto> searchMovies(
            Collection<Long> ids,
            ReleaseBucket bucket,
            LocalDate date,
            String country,
            Collection<String> fallback,
            String continent,
            String language,
            ReleaseType releaseType,
            String q,
            boolean hasPoster,
            String sortBy,
            int page,
            int size) {

        Specification<Movie> spec = buildSpec(ids, bucket, date, country, fallbackCountries(country, fallback),
                continent, language, releaseType, q, hasPoster);
        Sort sort = resolveSort(sortBy);
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Pageable pageable = PageRequest.of(safePage, safeSize, sort);

        Page<Movie> results = movieRepository.findAll(spec, pageable);
        return results.map(this::toSummaryDto);
    }

    @Transactional(readOnly = true)
    public Optional<MovieDetailDto> getMovieDetail(Long id) {
        return movieRepository.findById(id).map(this::toDetailDto);
    }

    @Transactional(readOnly = true)
    public List<CalendarDayDto> getCalendar(LocalDate start, LocalDate end) {
        LocalDate safeStart = start != null ? start : LocalDate.now().minusDays(7);
        LocalDate safeEnd = end != null ? end : LocalDate.now().plusDays(30);
        if (safeEnd.isBefore(safeStart)) {
            safeEnd = safeStart.plusDays(14);
        }

        List<Object[]> raw = countryReleaseRepository.findCalendarCountsBetween(safeStart, safeEnd);
        Map<LocalDate, Long> countByDate = new HashMap<>();
        for (Object[] row : raw) {
            countByDate.put((LocalDate) row[0], ((Number) row[1]).longValue());
        }

        List<CalendarDayDto> days = new ArrayList<>();
        LocalDate cursor = safeStart;
        while (!cursor.isAfter(safeEnd)) {
            days.add(new CalendarDayDto(cursor, countByDate.getOrDefault(cursor, 0L)));
            cursor = cursor.plusDays(1);
        }
        return days;
    }

    /** Longest range the calendar list may request at once. */
    private static final int MAX_AGENDA_DAYS = 180;

    /**
     * Release calendar as a list of days: each day holds the films opening somewhere that day and the
     * countries they open in. Days without releases are left out, except today.
     */
    @Transactional(readOnly = true)
    public List<AgendaDayDto> getAgenda(
            LocalDate start, LocalDate end, Collection<Long> ids, String country, Collection<String> fallback,
            String continent, String language, String q) {
        LocalDate today = LocalDate.now();
        LocalDate from = start != null ? start : today.minusDays(14);
        LocalDate to = end != null ? end : today.plusDays(60);
        if (to.isBefore(from)) {
            to = from.plusDays(30);
        }
        if (to.isAfter(from.plusDays(MAX_AGENDA_DAYS))) {
            to = from.plusDays(MAX_AGENDA_DAYS);
        }

        String countryNorm = blankToNull(country) == null ? null : country.trim().toUpperCase(Locale.ROOT);
        String continentNorm = blankToNull(continent) == null ? null : continent.trim().toLowerCase(Locale.ROOT);
        String languageNorm = blankToNull(language) == null ? null : language.trim().toLowerCase(Locale.ROOT);
        String needle = blankToNull(q) == null ? null : q.trim().toLowerCase(Locale.ROOT);
        Set<Long> idFilter = ids == null || ids.isEmpty() ? null : new HashSet<>(ids);
        Set<String> fallbackNorm = fallbackCountries(countryNorm, fallback);
        Set<Long> openInCountry = fallbackNorm.isEmpty() ? Set.of()
                : countryReleaseRepository.findMovieIdsReleasedIn(countryNorm);
        // Films with no date in the country, shown on their earliest fallback-country date only.
        Map<Long, LocalDate> fallbackDay = new HashMap<>();

        // date -> movie -> countries opening that day (insertion-ordered)
        Map<LocalDate, Map<Movie, List<CountryRelease>>> byDay = new TreeMap<>();
        for (CountryRelease cr : countryReleaseRepository.findWithMovieBetween(from, to)) {
            Movie m = cr.getMovie();
            if (idFilter != null && !idFilter.contains(m.getId())) continue;
            if (countryNorm != null && !countryNorm.equalsIgnoreCase(cr.getCountryCode())) {
                boolean fallbackRelease = fallbackNorm.contains(cr.getCountryCode().toUpperCase(Locale.ROOT))
                        && madeIn(m, fallbackNorm)
                        && !openInCountry.contains(m.getId());
                if (!fallbackRelease) continue;
                // Releases come in date order, so the first one seen is the earliest.
                LocalDate first = fallbackDay.putIfAbsent(m.getId(), cr.getReleaseDate());
                if (first != null && !first.equals(cr.getReleaseDate())) continue;
            }
            if (continentNorm != null && !continentNorm.equalsIgnoreCase(cr.getContinent())) continue;
            if (languageNorm != null && !languageNorm.equalsIgnoreCase(m.getOriginalLanguage())) continue;
            if (needle != null && !matchesText(m, cr, needle)) continue;
            byDay.computeIfAbsent(cr.getReleaseDate(), d -> new LinkedHashMap<>())
                    .computeIfAbsent(m, k -> new ArrayList<>())
                    .add(cr);
        }
        if (!today.isBefore(from) && !today.isAfter(to)) {
            byDay.putIfAbsent(today, new LinkedHashMap<>());
        }

        Comparator<Movie> order = Comparator
                .comparing((Movie m) -> m.getPosterUrl() == null)  // films with posters first
                .thenComparing(m -> m.getPopularity() == null ? 0.0 : m.getPopularity(), Comparator.reverseOrder())
                .thenComparing(Movie::getTitle, String.CASE_INSENSITIVE_ORDER);

        List<AgendaDayDto> days = new ArrayList<>();
        byDay.forEach((date, movies) -> {
            List<AgendaDayDto.Entry> entries = movies.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(order))
                    .map(e -> new AgendaDayDto.Entry(
                            toSummaryDto(e.getKey()),
                            e.getValue().stream().map(this::toCountryDto).toList()))
                    .toList();
            days.add(new AgendaDayDto(date, entries));
        });
        return days;
    }

    private boolean matchesText(Movie m, CountryRelease cr, String needle) {
        return containsIgnoreCase(m.getTitle(), needle)
                || containsIgnoreCase(m.getOriginalTitle(), needle)
                || containsIgnoreCase(m.getDirector(), needle)
                || containsIgnoreCase(m.getCastSummary(), needle)
                || containsIgnoreCase(m.getGenres(), needle)
                || containsIgnoreCase(m.getOriginalLanguageName(), needle)
                || containsIgnoreCase(cr.getCountryName(), needle);
    }

    private static boolean containsIgnoreCase(String haystack, String needleLower) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needleLower);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    @Transactional(readOnly = true)
    /** Original languages of films released in one country, biggest first. */
    public List<GlobalStatsDto.LanguageOptionDto> languagesForCountry(String country) {
        String code = country == null ? "" : country.trim().toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("[A-Z]{2}")) return List.of();
        return movieRepository.findLanguageCountsForCountry(code).stream()
                .map(row -> new GlobalStatsDto.LanguageOptionDto(
                        (String) row[0],
                        row[1] != null ? (String) row[1] : CountryMetadata.languageName((String) row[0]),
                        ((Number) row[2]).longValue()))
                .toList();
    }

    public GlobalStatsDto getGlobalStats() {
        LocalDate today = LocalDate.now();
        long total = movieRepository.count();
        long releasingToday = movieRepository.countByReleaseBucket(ReleaseBucket.RELEASING_TODAY);
        long inTheatres = movieRepository.countByReleaseBucket(ReleaseBucket.IN_THEATRES);
        long upcoming = movieRepository.countByReleaseBucket(ReleaseBucket.UPCOMING);
        long archive = movieRepository.countByReleaseBucket(ReleaseBucket.ARCHIVE);
        long countriesCovered = countryReleaseRepository.countDistinctCountries();

        List<GlobalStatsDto.FacetCountDto> countries = countryReleaseRepository.findCountryReleaseCounts().stream()
                .map(row -> new GlobalStatsDto.FacetCountDto(
                        (String) row[0],
                        (String) row[1],
                        (String) row[2],
                        ((Number) row[3]).longValue()))
                .toList();

        List<GlobalStatsDto.FacetCountDto> continents = countryReleaseRepository.findContinentCounts().stream()
                .map(row -> new GlobalStatsDto.FacetCountDto(
                        (String) row[0],
                        (String) row[0],
                        (String) row[0],
                        ((Number) row[1]).longValue()))
                .toList();

        List<GlobalStatsDto.LanguageOptionDto> languages = movieRepository.findLanguageCounts().stream()
                .map(row -> new GlobalStatsDto.LanguageOptionDto(
                        (String) row[0],
                        row[1] != null ? (String) row[1] : CountryMetadata.languageName((String) row[0]),
                        ((Number) row[2]).longValue()))
                .toList();

        return new GlobalStatsDto(
                today,
                total,
                releasingToday,
                inTheatres,
                upcoming,
                archive,
                countriesCovered,
                countries,
                continents,
                languages
        );
    }

    @Transactional
    public MovieDetailDto createManualRelease(CreateMovieRequest req) {
        LocalDate today = LocalDate.now();
        Movie movie = new Movie();
        movie.setTitle(req.title().trim());
        movie.setOriginalTitle(
                req.originalTitle() != null && !req.originalTitle().isBlank()
                        ? req.originalTitle().trim()
                        : req.title().trim());
        movie.setOverview(req.overview());
        String lang = req.originalLanguage().trim().toLowerCase(Locale.ROOT);
        movie.setOriginalLanguage(lang);
        movie.setOriginalLanguageName(CountryMetadata.languageName(lang));
        movie.setGenres(req.genres());
        movie.setRuntimeMinutes(req.runtimeMinutes());
        movie.setPosterUrl(req.posterUrl());
        movie.setDirector(req.director());
        movie.setCastSummary(req.castSummary());
        movie.setSource("USER_SUBMITTED");
        movie.setPopularity(50.0);
        movie.setLastSyncedAt(Instant.now());

        Set<String> origins = new LinkedHashSet<>();
        LocalDate earliest = null;
        for (CreateMovieRequest.CountryReleaseEntry entry : req.releases()) {
            String code = CountryMetadata.normalizeCountryCode(entry.countryCode());
            origins.add(code);

            CountryRelease cr = new CountryRelease();
            cr.setCountryCode(code);
            cr.setCountryName(CountryMetadata.countryName(code));
            cr.setContinent(CountryMetadata.continent(code));
            cr.setReleaseDate(entry.releaseDate());
            cr.setReleaseType(entry.releaseType() != null ? entry.releaseType() : ReleaseType.THEATRICAL);
            cr.setCertification(entry.certification());
            cr.setNote(entry.note());
            movie.addCountryRelease(cr);

            if (earliest == null || entry.releaseDate().isBefore(earliest)) {
                earliest = entry.releaseDate();
            }
        }
        movie.setOriginCountries(String.join(",", origins));
        movie.setPrimaryReleaseDate(earliest);
        movie.setReleaseBucket(MovieStatusCalculator.calculateBucket(movie, today));

        Movie saved = movieRepository.save(movie);
        return toDetailDto(saved);
    }

    /**
     * Countries whose dates stand in for {@code country} when a film has no date there (e.g. Hollywood films
     * shown on their US date in India). Empty unless a country is chosen; never includes that country.
     */
    /** True if the film comes from one of the countries (its origin countries, e.g. "US" or "US,GB"). */
    private static boolean madeIn(Movie m, Set<String> countries) {
        String origin = m.getOriginCountries();
        if (origin == null) return false;
        for (String c : origin.split("[,;\\s]+")) {
            if (countries.contains(c.trim().toUpperCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static Set<String> fallbackCountries(String country, Collection<String> fallback) {
        if (country == null || country.isBlank() || fallback == null) return Set.of();
        String c = country.trim().toUpperCase(Locale.ROOT);
        Set<String> out = new LinkedHashSet<>();
        for (String f : fallback) {
            String code = f == null ? "" : f.trim().toUpperCase(Locale.ROOT);
            if (code.matches("[A-Z]{2}") && !code.equals(c)) out.add(code);
        }
        return out;
    }

    private Specification<Movie> buildSpec(
            Collection<Long> ids,
            ReleaseBucket bucket,
            LocalDate date,
            String country,
            Set<String> fallback,
            String continent,
            String language,
            ReleaseType releaseType,
            String q,
            boolean hasPoster) {
        return (root, query, cb) -> {
            if (query != null) {
                query.distinct(true);
            }
            List<Predicate> predicates = new ArrayList<>();

            if (ids != null && !ids.isEmpty()) {
                predicates.add(root.get("id").in(ids));
            }

            if (hasPoster) {
                predicates.add(cb.isNotNull(root.get("posterUrl")));
            }

            if (bucket != null) {
                predicates.add(cb.equal(root.get("releaseBucket"), bucket));
            }

            // A postponed film isn't opening on its old date: leave it out of date-based lists (it still shows
            // under "Coming soon" and in search, marked postponed).
            if (date != null || (bucket != null && bucket != ReleaseBucket.UPCOMING)) {
                predicates.add(cb.or(cb.isNull(root.get("releaseStatus")),
                        cb.notEqual(root.get("releaseStatus"), com.dailyciney.model.ReleaseStatus.POSTPONED)));
            }

            if (language != null && !language.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("originalLanguage")), language.trim().toLowerCase(Locale.ROOT)));
            }

            boolean needsReleaseJoin = date != null
                    || (country != null && !country.isBlank())
                    || (continent != null && !continent.isBlank())
                    || releaseType != null;

            Join<Movie, CountryRelease> releaseJoin = null;
            if (needsReleaseJoin) {
                releaseJoin = root.join("countryReleases", JoinType.INNER);
                if (date != null) {
                    predicates.add(cb.equal(releaseJoin.get("releaseDate"), date));
                }
                if (country != null && !country.isBlank()) {
                    String code = country.trim().toUpperCase(Locale.ROOT);
                    Predicate inCountry = cb.equal(cb.upper(releaseJoin.get("countryCode")), code);
                    if (fallback.isEmpty()) {
                        predicates.add(inCountry);
                    } else {
                        // ...or a fallback country's date, for films with no date in the country at all.
                        Subquery<Long> local = query.subquery(Long.class);
                        Root<CountryRelease> lr = local.from(CountryRelease.class);
                        local.select(lr.get("movie").get("id")).where(
                                cb.equal(lr.get("movie"), root), cb.equal(cb.upper(lr.get("countryCode")), code));
                        // Only films made in a fallback country (Hollywood, British), not every film opening there.
                        Predicate madeThere = cb.or(fallback.stream()
                                .map(f -> cb.like(cb.upper(cb.coalesce(root.get("originCountries"), "")), "%" + f + "%"))
                                .toArray(Predicate[]::new));
                        predicates.add(cb.or(inCountry, cb.and(
                                cb.upper(releaseJoin.get("countryCode")).in(fallback), madeThere,
                                cb.not(cb.exists(local)))));
                    }
                }
                if (continent != null && !continent.isBlank()) {
                    predicates.add(cb.equal(cb.lower(releaseJoin.get("continent")), continent.trim().toLowerCase(Locale.ROOT)));
                }
                if (releaseType != null) {
                    predicates.add(cb.equal(releaseJoin.get("releaseType"), releaseType));
                }
            }

            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                Join<Movie, CountryRelease> searchJoin = releaseJoin != null
                        ? releaseJoin
                        : root.join("countryReleases", JoinType.LEFT);
                Predicate textMatch = cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("originalTitle")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("director"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("castSummary"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("genres"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("originalLanguageName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(searchJoin.get("countryName"), "")), pattern)
                );
                predicates.add(textMatch);
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private Sort resolveSort(String sortBy) {
        Sort sort = switch (sortBy == null ? "" : sortBy) {
            case "date_asc" -> Sort.by(Sort.Order.asc("primaryReleaseDate"), Sort.Order.desc("popularity"));
            case "date_desc" -> Sort.by(Sort.Order.desc("primaryReleaseDate"), Sort.Order.desc("popularity"));
            case "rating" -> Sort.by(Sort.Order.desc("voteAverage"), Sort.Order.desc("popularity"));
            case "title" -> Sort.by(Sort.Order.asc("title"));
            default -> Sort.by(Sort.Order.desc("popularity"), Sort.Order.desc("primaryReleaseDate"));
        };
        // Unique tie-breaker: many films share a popularity/date, and without it the database may order
        // ties differently on every query, so pages overlap and some films are never shown.
        return sort.and(Sort.by(Sort.Order.asc("id")));
    }

    private MovieSummaryDto toSummaryDto(Movie m) {
        // One entry per country (its earliest release; releases are ordered by date), so a premiere plus a
        // wide release in the same country isn't counted twice.
        Map<String, CountryReleaseDto> perCountry = new LinkedHashMap<>();
        for (CountryRelease cr : m.getCountryReleases()) {
            perCountry.putIfAbsent(cr.getCountryCode(), toCountryDto(cr));
        }
        List<CountryReleaseDto> allCountries = new ArrayList<>(perCountry.values());
        List<CountryReleaseDto> sample = allCountries.size() > 5 ? allCountries.subList(0, 5) : allCountries;
        return new MovieSummaryDto(
                m.getId(),
                m.getTmdbId(),
                m.getWikidataId(),
                m.getTitle(),
                m.getOriginalTitle(),
                m.getOverview(),
                m.getOriginalLanguage(),
                m.getOriginalLanguageName(),
                m.getOriginCountries(),
                m.getGenres(),
                m.getRuntimeMinutes(),
                m.getPosterUrl(),
                m.getBackdropUrl(),
                m.getPrimaryReleaseDate(),
                m.getReleaseBucket(),
                m.getPopularity(),
                m.getVoteAverage(),
                m.getVoteCount(),
                m.getDirector(),
                m.getSource(),
                allCountries.size(),
                sample,
                m.getReleaseStatus(),
                m.getPreviousReleaseDate(),
                imdbIndex.ratingOf(m),
                m.getRtScore()
        );
    }

    private com.dailyciney.dto.ExternalRatingsDto ratingsFor(Movie m) {
        ImdbRatingsIndex.Rating r = m.getImdbRating() == null ? imdbIndex.get(m.getImdbId()) : null;
        return com.dailyciney.dto.ExternalRatingsDto.of(m, r == null ? null : r.rating(), r == null ? null : r.votes());
    }

    private MovieDetailDto toDetailDto(Movie m) {
        List<CountryReleaseDto> allCountries = m.getCountryReleases().stream()
                .map(this::toCountryDto)
                .toList();
        return new MovieDetailDto(
                m.getId(),
                m.getTmdbId(),
                m.getWikidataId(),
                m.getTitle(),
                m.getOriginalTitle(),
                m.getOverview(),
                m.getOriginalLanguage(),
                m.getOriginalLanguageName(),
                m.getOriginCountries(),
                m.getGenres(),
                m.getRuntimeMinutes(),
                m.getPosterUrl(),
                m.getBackdropUrl(),
                m.getPrimaryReleaseDate(),
                m.getReleaseBucket(),
                m.getPopularity(),
                m.getVoteAverage(),
                m.getVoteCount(),
                m.getDirector(),
                m.getCastSummary(),
                m.getSource(),
                m.getLastSyncedAt(),
                allCountries,
                m.getImdbId(),
                ratingsFor(m),
                m.getReleaseStatus(),
                m.getPreviousReleaseDate(),
                m.getReleaseStatusNote(),
                m.getReleaseStatusBy(),
                m.getReleaseStatusAt()
        );
    }

    private CountryReleaseDto toCountryDto(CountryRelease cr) {
        return new CountryReleaseDto(
                cr.getId(),
                cr.getCountryCode(),
                cr.getCountryName(),
                cr.getContinent(),
                cr.getReleaseDate(),
                cr.getReleaseType(),
                cr.getCertification(),
                cr.getNote()
        );
    }
}
