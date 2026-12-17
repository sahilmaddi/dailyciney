package com.dailyciney.service;

import com.dailyciney.model.*;
import com.dailyciney.repository.MovieRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.dailyciney.service.alerts.ReleaseChangeEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WikipediaGlobalSyncService {

    private static final Logger log = LoggerFactory.getLogger(WikipediaGlobalSyncService.class);
    private static final String USER_AGENT = "DailyCiney/1.0 (https://dailyciney.local)";
    private static final Pattern DAY_PATTERN = Pattern.compile("\\b([1-9]|[12][0-9]|3[01])\\b");

    private static final Map<String, Month> MONTH_MAP = Map.ofEntries(
            Map.entry("JAN", Month.JANUARY), Map.entry("JANUARY", Month.JANUARY),
            Map.entry("FEB", Month.FEBRUARY), Map.entry("FEBRUARY", Month.FEBRUARY),
            Map.entry("MAR", Month.MARCH), Map.entry("MARCH", Month.MARCH),
            Map.entry("APR", Month.APRIL), Map.entry("APRIL", Month.APRIL),
            Map.entry("MAY", Month.MAY),
            Map.entry("JUN", Month.JUNE), Map.entry("JUNE", Month.JUNE),
            Map.entry("JUL", Month.JULY), Map.entry("JULY", Month.JULY),
            Map.entry("AUG", Month.AUGUST), Map.entry("AUGUST", Month.AUGUST),
            Map.entry("SEP", Month.SEPTEMBER), Map.entry("SEPT", Month.SEPTEMBER), Map.entry("SEPTEMBER", Month.SEPTEMBER),
            Map.entry("OCT", Month.OCTOBER), Map.entry("OCTOBER", Month.OCTOBER),
            Map.entry("NOV", Month.NOVEMBER), Map.entry("NOVEMBER", Month.NOVEMBER),
            Map.entry("DEC", Month.DECEMBER), Map.entry("DECEMBER", Month.DECEMBER)
    );

    private record IndustryFeed(String pagePrefix, String language, String countryCode, String label) {}

    private static final List<IndustryFeed> INDUSTRY_FEEDS = List.of(
            // India (pan-regional cinema)
            new IndustryFeed("List_of_Telugu_films_of_", "te", "IN", "India · Telugu"),
            new IndustryFeed("List_of_Hindi_films_of_", "hi", "IN", "India · Hindi"),
            new IndustryFeed("List_of_Tamil_films_of_", "ta", "IN", "India · Tamil"),
            new IndustryFeed("List_of_Malayalam_films_of_", "ml", "IN", "India · Malayalam"),
            new IndustryFeed("List_of_Kannada_films_of_", "kn", "IN", "India · Kannada"),
            new IndustryFeed("List_of_Marathi_films_of_", "mr", "IN", "India · Marathi"),
            new IndustryFeed("List_of_Bengali_films_of_", "bn", "IN", "India · Bengali"),
            new IndustryFeed("List_of_Punjabi_films_of_", "pa", "IN", "India · Punjabi"),
            // Global Industries
            new IndustryFeed("List_of_American_films_of_", "en", "US", "United States"),
            new IndustryFeed("List_of_British_films_of_", "en", "GB", "United Kingdom"),
            new IndustryFeed("List_of_Japanese_films_of_", "ja", "JP", "Japan"),
            new IndustryFeed("List_of_South_Korean_films_of_", "ko", "KR", "South Korea"),
            new IndustryFeed("List_of_French_films_of_", "fr", "FR", "France"),
            new IndustryFeed("List_of_Spanish_films_of_", "es", "ES", "Spain"),
            new IndustryFeed("List_of_Chinese_films_of_", "zh", "CN", "China"),
            new IndustryFeed("List_of_Hong_Kong_films_of_", "zh", "HK", "Hong Kong"),
            new IndustryFeed("List_of_Australian_films_of_", "en", "AU", "Australia"),
            new IndustryFeed("List_of_Canadian_films_of_", "en", "CA", "Canada"),
            new IndustryFeed("List_of_Nigerian_films_of_", "en", "NG", "Nigeria"),
            new IndustryFeed("List_of_Brazilian_films_of_", "pt", "BR", "Brazil"),
            new IndustryFeed("List_of_Russian_films_of_", "ru", "RU", "Russia"),
            new IndustryFeed("List_of_Pakistani_films_of_", "ur", "PK", "Pakistan"),
            new IndustryFeed("List_of_Bangladeshi_films_of_", "bn", "BD", "Bangladesh"),
            new IndustryFeed("List_of_Philippine_films_of_", "tl", "PH", "Philippines"),
            new IndustryFeed("List_of_Indonesian_films_of_", "id", "ID", "Indonesia"),
            new IndustryFeed("List_of_Turkish_films_of_", "tr", "TR", "Turkey"),
            new IndustryFeed("List_of_Egyptian_films_of_", "ar", "EG", "Egypt")
    );

    private final RestClient restClient;
    private final MovieRepository movieRepository;
    private final SyncStateWriter syncStateWriter;
    private final StarterCatalog starterCatalog;
    private final PosterResolverService posterResolverService;
    private final TransactionTemplate transactionTemplate;
    private final AtomicBoolean running = new AtomicBoolean(false);
    /** A poster pass was asked for while another sync was running; it runs as soon as that sync finishes. */
    private final AtomicBoolean posterPassRequested = new AtomicBoolean(false);
    private final RatingsService ratingsService;
    private final String wikipediaApiUrl;
    private final ApplicationEventPublisher events;
    private final LocalDatesService localDatesService;

    /** A list page that was read and had films on it, with the films it listed. */
    private record CheckedPage(IndustryFeed feed, int year, Set<Long> listedIds) {}

    public WikipediaGlobalSyncService(
            RestClient.Builder restClientBuilder,
            MovieRepository movieRepository,
            SyncStateWriter syncStateWriter,
            StarterCatalog starterCatalog,
            PosterResolverService posterResolverService,
            TransactionTemplate transactionTemplate,
            RatingsService ratingsService,
            @Value("${dailyciney.wikipedia.api-url:https://en.wikipedia.org/w/api.php}") String wikipediaApiUrl,
            ApplicationEventPublisher events,
            LocalDatesService localDatesService) {
        this.ratingsService = ratingsService;
        this.wikipediaApiUrl = wikipediaApiUrl;
        this.events = events;
        this.localDatesService = localDatesService;
        this.restClient = restClientBuilder.build();
        this.movieRepository = movieRepository;
        this.syncStateWriter = syncStateWriter;
        this.starterCatalog = starterCatalog;
        this.posterResolverService = posterResolverService;
        this.transactionTemplate = transactionTemplate;
    }

    public boolean isRunning() {
        return running.get();
    }

    @Async
    public void syncWorldwideAsync() {
        if (!running.compareAndSet(false, true)) {
            return;
        }

        LocalDate today = LocalDate.now();
        int currentYear = today.getYear();
        List<Integer> years = List.of(currentYear, currentYear + 1);
        int totalPages = INDUSTRY_FEEDS.size() * years.size();

        updateSyncState("RUNNING", "WIKIPEDIA_GLOBAL", 0, totalPages, 0, 0,
                "Fetching live worldwide & Indian theatrical release lists...");

        try {
            Set<String> countriesSeen = new HashSet<>();
            int pagesFetched = 0;
            int pagesFailed = 0;
            String lastError = null;
            int totalMoviesSynced = 0;
            LocalDate windowStart = today.minusDays(75);
            LocalDate windowEnd = today.plusDays(300);
            // Films already in DailyCiney are kept up to date even when a list moves them past the window.
            Set<String> knownFilms = new HashSet<>(movieRepository.findTitleLanguageKeys());
            List<CheckedPage> checkedPages = new ArrayList<>();

            for (int year : years) {
                for (IndustryFeed feed : INDUSTRY_FEEDS) {
                    String pageTitle = feed.pagePrefix + year;
                    try {
                        List<ParsedFilm> parsed = fetchAndParsePage(pageTitle, year, feed);
                        List<ParsedFilm> toSave = parsed.stream()
                                .filter(f -> (!f.releaseDate.isBefore(windowStart) && !f.releaseDate.isAfter(windowEnd))
                                        || (f.releaseDate.isAfter(windowEnd)
                                            && knownFilms.contains(filmKey(f.title, feed.language))))
                                .toList();

                        Set<Long> listedIds = Set.of();
                        if (!toSave.isEmpty()) {
                            listedIds = upsertBatch(toSave, feed, year, today);
                            countriesSeen.add(feed.countryCode);
                            totalMoviesSynced += listedIds.size();
                        }
                        if (!parsed.isEmpty()) {
                            checkedPages.add(new CheckedPage(feed, year, listedIds));
                        }
                    } catch (Exception e) {
                        pagesFailed++;
                        lastError = e.getMessage();
                        log.debug("Skipped {}: {}", pageTitle, e.getMessage());
                    }

                    pagesFetched++;
                    if (pagesFetched % 3 == 0 || pagesFetched == totalPages) {
                        updateSyncState("RUNNING", "WIKIPEDIA_GLOBAL", pagesFetched, totalPages,
                                totalMoviesSynced, countriesSeen.size(),
                                String.format("Indexed %d live films across %d countries (%s %d)...",
                                        totalMoviesSynced, countriesSeen.size(), feed.label, year));
                    }
                }
            }

            if (pagesFailed == totalPages) {
                // Nothing reachable (offline, firewall, Wikipedia down). Never leave the app empty.
                log.warn("Wikipedia global sync could not reach any page: {}", lastError);
                int seeded = starterCatalog.seedIfNoLiveData();
                updateSyncState("FAILED", "WIKIPEDIA_GLOBAL", pagesFetched, totalPages, 0, 0,
                        "Could not reach Wikipedia - check your internet connection and run the sync again."
                                + (seeded > 0 ? " Showing the built-in starter catalog (" + seeded + " films) meanwhile." : ""));
                return;
            }

            if (totalMoviesSynced > 0) {
                starterCatalog.retireIfLiveDataPresent();
            }

            int leftLists = markFilmsNoLongerListed(checkedPages, today);
            localDatesService.fillAsync();

            // Enrich real posters + overviews via Wikipedia REST & IMDb suggestion CDN
            final int baseMovies = totalMoviesSynced;
            final int countryCount = countriesSeen.size();
            updateSyncState("RUNNING", "WIKIPEDIA_GLOBAL", totalPages, totalPages,
                    baseMovies, countryCount,
                    "Resolving real movie posters & synopses worldwide...");

            int postersAdded = posterResolverService.enrichMissingPosters((done, total) ->
                    updateSyncState("RUNNING", "WIKIPEDIA_GLOBAL", totalPages, totalPages,
                            baseMovies, countryCount,
                            String.format("Resolving real posters (%d/%d)...", done, total)));

            starterCatalog.seedIfNoLiveData();
            syncStateWriter.markLiveSyncCompleted();
            updateSyncState("COMPLETED", "WIKIPEDIA_GLOBAL", totalPages, totalPages,
                    totalMoviesSynced, countriesSeen.size(),
                    String.format("Live global sync complete: %d films across %d countries (%d posters loaded%s%s).",
                            totalMoviesSynced, countriesSeen.size(), postersAdded,
                            leftLists > 0 ? ", " + leftLists + (leftLists == 1 ? " film" : " films")
                                    + " no longer listed, marked postponed" : "",
                            pagesFailed > 0 ? ", " + pagesFailed + " lists unreachable" : ""));
        } catch (Exception ex) {
            log.error("Wikipedia global sync failed", ex);
            try {
                starterCatalog.seedIfNoLiveData();
            } catch (Exception seedEx) {
                log.warn("Could not seed starter catalog after failed sync: {}", seedEx.getMessage());
            }
            updateSyncState("FAILED", "WIKIPEDIA_GLOBAL", 0, totalPages, 0, 0,
                    "Global live sync failed: " + ex.getMessage());
        } finally {
            running.set(false);
            if (!runRequestedPosterPass()) {
                ratingsService.refreshAsync(false);
            }
        }
    }

    /**
     * Looks up posters for films that don't have one yet (new films, or films whose lookup failed earlier),
     * without re-downloading all the release lists. Progress shows in the sync status like a normal sync.
     */
    @Async
    public void resolveMissingPostersAsync() {
        resolveMissingPosters();
    }

    /** Runs a poster pass that was asked for during a sync. True if one ran (it updates ratings itself). */
    private boolean runRequestedPosterPass() {
        if (posterPassRequested.getAndSet(false)) {
            resolveMissingPosters();
            return true;
        }
        return false;
    }

    private void resolveMissingPosters() {
        if (!running.compareAndSet(false, true)) {
            posterPassRequested.set(true);
            return;
        }
        try {
            updateSyncState("RUNNING", "POSTERS", 0, 0, 0, 0, "Loading missing movie posters...");
            int added = posterResolverService.enrichMissingPosters((done, total) ->
                    updateSyncState("RUNNING", "POSTERS", done, total, 0, 0,
                            String.format("Loading missing movie posters (%d/%d)...", done, total)));
            updateSyncState("COMPLETED", "POSTERS", 0, 0, 0, 0,
                    String.format("Poster check complete: %d new posters found.", added));
        } catch (Exception ex) {
            log.warn("Poster pass failed: {}", ex.getMessage());
            updateSyncState("FAILED", "POSTERS", 0, 0, 0, 0, "Could not load posters: " + ex.getMessage());
        } finally {
            running.set(false);
            if (!runRequestedPosterPass()) {
                ratingsService.refreshAsync(false);
            }
        }
    }

    private List<ParsedFilm> fetchAndParsePage(String pageTitle, int year, IndustryFeed feed) {
        // URI.create: the title is already URL-safe; a String would be re-encoded by RestClient.
        String encodedTitle = URLEncoder.encode(pageTitle, StandardCharsets.UTF_8);
        JsonNode root = restClient.get()
                .uri(URI.create(wikipediaApiUrl + "?action=parse&page=" + encodedTitle
                        + "&prop=text&format=json&redirects=1"))
                .header("User-Agent", USER_AGENT)
                .retrieve()
                .body(JsonNode.class);

        if (root == null || root.has("error")) {
            return List.of();
        }
        String html = root.path("parse").path("text").path("*").asText("");
        if (html.isBlank()) {
            return List.of();
        }

        Document doc = Jsoup.parse(html);
        List<ParsedFilm> results = new ArrayList<>();

        for (Element table : doc.select("table.wikitable")) {
            results.addAll(parseWikiTable(table, year, feed));
        }
        return results;
    }

    private List<ParsedFilm> parseWikiTable(Element table, int year, IndustryFeed feed) {
        Elements rows = table.select("> tbody > tr, > tr");
        if (rows.isEmpty()) return List.of();

        // Find header row
        int headerRowIdx = -1;
        int titleCol = -1;
        int directorCol = -1;
        int castCol = -1;
        int studioCol = -1;
        int openingColSpan = 2;

        for (int r = 0; r < Math.min(rows.size(), 4); r++) {
            Elements cells = rows.get(r).select("> th, > td");
            List<String> headerNames = new ArrayList<>();
            boolean hasOpening = false;
            boolean hasTitle = false;

            int colPtr = 0;
            for (Element cell : cells) {
                String txt = cleanText(cell).toLowerCase(Locale.ROOT);
                int span = parseSpan(cell.attr("colspan"));
                if (txt.contains("opening") || txt.equals("date") || txt.contains("release date")) {
                    hasOpening = true;
                    openingColSpan = span;
                } else if (txt.equals("title") || txt.startsWith("title")) {
                    hasTitle = true;
                    titleCol = colPtr;
                } else if (txt.contains("director")) {
                    directorCol = colPtr;
                } else if (txt.contains("cast and crew")) {
                    castCol = colPtr;
                } else if (txt.contains("cast")) {
                    castCol = colPtr;
                } else if (txt.contains("production")) {
                    studioCol = colPtr;
                }
                for (int s = 0; s < span; s++) {
                    headerNames.add(txt);
                }
                colPtr += span;
            }

            if (hasOpening && hasTitle) {
                headerRowIdx = r;
                break;
            }
        }

        if (headerRowIdx < 0 || titleCol < 0) {
            return List.of();
        }

        // Expand rowspan + colspan cleanly into a 2D cell matrix
        List<List<Element>> grid = new ArrayList<>();
        Map<Integer, SpanTracker> activeSpans = new HashMap<>();

        for (int r = headerRowIdx + 1; r < rows.size(); r++) {
            Element tr = rows.get(r);
            Elements rawCells = tr.select("> th, > td");
            if (rawCells.isEmpty()) continue;

            // Skip repeated month sub-header rows if any (all <th> with colspan >= 4)
            if (rawCells.size() == 1 && parseSpan(rawCells.get(0).attr("colspan")) >= 4) {
                continue;
            }

            List<Element> rowCells = new ArrayList<>();
            int rawIdx = 0;
            int col = 0;

            while (rawIdx < rawCells.size() || activeSpans.containsKey(col)) {
                SpanTracker active = activeSpans.get(col);
                if (active != null) {
                    rowCells.add(active.element);
                    active.remaining--;
                    if (active.remaining <= 0) {
                        activeSpans.remove(col);
                    }
                    col++;
                } else if (rawIdx < rawCells.size()) {
                    Element cell = rawCells.get(rawIdx++);
                    int colspan = parseSpan(cell.attr("colspan"));
                    int rowspan = parseSpan(cell.attr("rowspan"));
                    for (int c = 0; c < colspan; c++) {
                        rowCells.add(cell);
                        if (rowspan > 1) {
                            activeSpans.put(col, new SpanTracker(cell, rowspan - 1));
                        }
                        col++;
                    }
                } else {
                    break;
                }
            }
            grid.add(rowCells);
        }

        List<ParsedFilm> parsed = new ArrayList<>();
        Month currentMonth = null;
        int currentDay = 0;

        for (List<Element> row : grid) {
            if (row.size() <= titleCol) continue;

            if (openingColSpan >= 2) {
                Month m = parseMonth(cleanText(row.get(0)));
                if (m != null) currentMonth = m;
                Integer d = parseDay(cleanText(row.get(1)));
                if (d != null) currentDay = d;
            } else {
                String combined = cleanText(row.get(0));
                Month m = parseMonthFromAnyToken(combined);
                if (m != null) currentMonth = m;
                Integer d = parseDay(combined);
                if (d != null) currentDay = d;
            }

            if (currentMonth == null || currentDay <= 0) continue;

            LocalDate releaseDate;
            try {
                releaseDate = LocalDate.of(year, currentMonth, currentDay);
            } catch (Exception e) {
                continue;
            }

            Element titleEl = row.get(titleCol);
            String title = cleanText(titleEl);
            if (title.isBlank() || title.equalsIgnoreCase("Title") || title.equals("TBA")
                    || title.toLowerCase(Locale.ROOT).startsWith("untitled")) continue;

            String wikiTitle = extractWikiPageTitle(titleEl);
            String director = (directorCol >= 0 && row.size() > directorCol) ? cleanText(row.get(directorCol)) : null;
            String castRaw = (castCol >= 0 && row.size() > castCol) ? cleanText(row.get(castCol)) : null;
            String studio = (studioCol >= 0 && row.size() > studioCol) ? cleanText(row.get(studioCol)) : null;

            // On American/British tables, "Cast and crew" starts with "Name (director); ..."
            if ((director == null || director.isBlank()) && castRaw != null && castRaw.contains("(director")) {
                int idx = castRaw.indexOf("(director");
                String before = castRaw.substring(0, idx).trim();
                int lastSemi = before.lastIndexOf(';');
                director = (lastSemi >= 0 ? before.substring(lastSemi + 1) : before).trim();
            }

            parsed.add(new ParsedFilm(
                    title,
                    wikiTitle,
                    releaseDate,
                    blankToNull(director),
                    blankToNull(castRaw),
                    blankToNull(studio),
                    feed.language
            ));
        }

        return parsed;
    }

    private static String filmKey(String title, String language) {
        return title.toLowerCase(Locale.ROOT) + "|" + language.toLowerCase(Locale.ROOT);
    }

    /** Saves one list page's films and returns the ids of the films it lists. */
    private Set<Long> upsertBatch(List<ParsedFilm> films, IndustryFeed feed, int year, LocalDate today) {
        // A film can be listed more than once (e.g. a premiere and a wide release): handle its dates together.
        Map<String, List<ParsedFilm>> byTitle = new LinkedHashMap<>();
        for (ParsedFilm pf : films) {
            byTitle.computeIfAbsent(pf.title.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(pf);
        }
        Set<Long> listedIds = new HashSet<>();
        transactionTemplate.executeWithoutResult(status -> {
            for (List<ParsedFilm> sightings : byTitle.values()) {
                ParsedFilm pf = sightings.get(0);
                Movie movie = movieRepository
                        .findFirstByTitleIgnoreCaseAndOriginalLanguageIgnoreCase(pf.title, feed.language)
                        .orElseGet(Movie::new);

                movie.setTitle(truncate(pf.title, 480));
                if (movie.getOriginalTitle() == null || movie.getOriginalTitle().isBlank()) {
                    movie.setOriginalTitle(movie.getTitle());
                }
                if (pf.wikiTitle != null && (movie.getWikipediaTitle() == null || movie.getWikipediaTitle().isBlank())) {
                    movie.setWikipediaTitle(truncate(pf.wikiTitle, 480));
                }
                movie.setOriginalLanguage(feed.language);
                movie.setOriginalLanguageName(CountryMetadata.languageName(feed.language));
                if (movie.getOriginCountries() == null || movie.getOriginCountries().isBlank()) {
                    movie.setOriginCountries(feed.countryCode);
                }
                if (pf.director != null && (movie.getDirector() == null || movie.getDirector().isBlank())) {
                    movie.setDirector(truncate(pf.director, 480));
                }
                if (pf.cast != null && (movie.getCastSummary() == null || movie.getCastSummary().isBlank())) {
                    movie.setCastSummary(truncate(pf.cast, 980));
                }
                if (movie.getPopularity() == null || movie.getPopularity() == 0.0) {
                    movie.setPopularity(60.0);
                }
                movie.setSource("WIKIPEDIA_GLOBAL");
                movie.setLastSyncedAt(Instant.now());

                Set<LocalDate> listedDates = new TreeSet<>();
                sightings.forEach(s -> listedDates.add(s.releaseDate));
                String note = pf.studio != null ? truncate(pf.studio, 250) : feed.label + " theatrical release";
                applyListedDates(movie, feed, year, listedDates, note, today);

                LocalDate earliest = MovieStatusCalculator.earliestDate(movie);
                movie.setPrimaryReleaseDate(earliest != null ? earliest : pf.releaseDate);
                movie.setReleaseBucket(MovieStatusCalculator.calculateBucket(movie, today));
                listedIds.add(movieRepository.save(movie).getId());
            }
        });
        return listedIds;
    }

    /**
     * Makes the film's theatrical dates in the list's country and year match the list. A date the list no
     * longer shows is moved to the list's new date (or dropped), so a film that was pushed back moves on the
     * calendar instead of showing on both days, and remembers the date it was moved from. Dates in other
     * years are left to that year's list.
     */
    private void applyListedDates(Movie movie, IndustryFeed feed, int year, Set<LocalDate> listed, String note,
                                  LocalDate today) {
        if (movie.isPostponed() && !ReleaseStatus.BY_SYNC.equals(movie.getReleaseStatusBy())
                && listed.contains(movie.getPreviousReleaseDate())) {
            return;  // a member marked it postponed and the list still shows the old date: the list is behind
        }

        List<CountryRelease> sameYear = movie.getCountryReleases().stream()
                .filter(cr -> feed.countryCode.equals(cr.getCountryCode())
                        && cr.getReleaseType() == ReleaseType.THEATRICAL
                        && cr.getReleaseDate() != null && cr.getReleaseDate().getYear() == year)
                .toList();
        Set<LocalDate> have = new HashSet<>();
        sameYear.forEach(cr -> have.add(cr.getReleaseDate()));
        List<CountryRelease> stale = sameYear.stream().filter(cr -> !listed.contains(cr.getReleaseDate())).toList();
        Iterator<LocalDate> newDates = listed.stream().filter(d -> !have.contains(d)).toList().iterator();
        LocalDate movedFrom = stale.stream().map(CountryRelease::getReleaseDate)
                .filter(d -> !d.isBefore(today)).min(LocalDate::compareTo).orElse(null);

        for (CountryRelease cr : stale) {
            if (newDates.hasNext()) {
                cr.setReleaseDate(newDates.next());
                cr.setNote(note);
            } else {
                movie.getCountryReleases().remove(cr);
                cr.setMovie(null);
            }
        }
        while (newDates.hasNext()) {
            CountryRelease cr = new CountryRelease();
            cr.setCountryCode(feed.countryCode);
            cr.setCountryName(CountryMetadata.countryName(feed.countryCode));
            cr.setContinent(CountryMetadata.continent(feed.countryCode));
            cr.setReleaseDate(newDates.next());
            cr.setReleaseType(ReleaseType.THEATRICAL);
            cr.setNote(note);
            movie.addCountryRelease(cr);
        }

        LocalDate firstListed = listed.stream().min(LocalDate::compareTo).orElse(null);
        if (movie.isPostponed()) {
            LocalDate wasDue = movie.getPreviousReleaseDate();
            if (listed.contains(wasDue)) {
                movie.applyReleaseStatus(null, null, null, null);  // back on the list on its old date
                events.publishEvent(new ReleaseChangeEvent(movie.getId(), FilmChange.BACK_ON, wasDue, wasDue,
                        ReleaseStatus.BY_SYNC, null));
            } else {
                movie.applyReleaseStatus(ReleaseStatus.RESCHEDULED, wasDue, null, ReleaseStatus.BY_SYNC);
                events.publishEvent(new ReleaseChangeEvent(movie.getId(), FilmChange.MOVED, wasDue, firstListed,
                        ReleaseStatus.BY_SYNC, null));
            }
        } else if (movedFrom != null) {
            movie.applyReleaseStatus(ReleaseStatus.RESCHEDULED, movedFrom, null, ReleaseStatus.BY_SYNC);
            if (movie.getId() != null) {
                events.publishEvent(new ReleaseChangeEvent(movie.getId(), FilmChange.MOVED, movedFrom, firstListed,
                        ReleaseStatus.BY_SYNC, null));
            }
        }
    }

    /**
     * Films due to open later this year that a list no longer shows have been postponed (or renamed). A film
     * that turns up on another year's list was moved there; otherwise it is marked postponed. If a list
     * suddenly lacks many films, the page has probably changed shape, so nothing is marked.
     *
     * @return how many films were marked postponed
     */
    private int markFilmsNoLongerListed(List<CheckedPage> pages, LocalDate today) {
        int marked = 0;
        for (CheckedPage page : pages) {
            // Only this list's year, and only dates still to come.
            LocalDate yearStart = LocalDate.of(page.year(), 1, 1);
            LocalDate from = today.plusDays(1).isAfter(yearStart) ? today.plusDays(1) : yearStart;
            LocalDate to = LocalDate.of(page.year(), 12, 31);
            if (to.isBefore(from)) continue;
            Integer n = transactionTemplate.execute(status -> {
                IndustryFeed feed = page.feed();
                List<Movie> due = movieRepository.findListedBetween(
                        feed.language.toLowerCase(Locale.ROOT), feed.countryCode, from, to);
                List<Movie> gone = due.stream().filter(m -> !page.listedIds().contains(m.getId())).toList();
                if (gone.isEmpty()) return 0;
                int limit = Math.max(8, due.size() / 4);
                if (gone.size() > limit) {
                    log.warn("{}{}: {} of {} upcoming films are missing from the list; leaving them as they are",
                            feed.pagePrefix, page.year(), gone.size(), due.size());
                    return 0;
                }
                String listName = (feed.pagePrefix + page.year()).replace('_', ' ');
                int postponed = 0;
                for (Movie m : gone) {
                    List<CountryRelease> dropped = m.getCountryReleases().stream()
                            .filter(cr -> feed.countryCode.equals(cr.getCountryCode())
                                    && cr.getReleaseType() == ReleaseType.THEATRICAL
                                    && cr.getReleaseDate() != null
                                    && !cr.getReleaseDate().isBefore(from) && !cr.getReleaseDate().isAfter(to))
                            .toList();
                    LocalDate wasDue = dropped.stream().map(CountryRelease::getReleaseDate)
                            .min(LocalDate::compareTo).orElse(null);
                    boolean movedToAnotherYear = m.getCountryReleases().stream()
                            .anyMatch(cr -> feed.countryCode.equals(cr.getCountryCode())
                                    && cr.getReleaseType() == ReleaseType.THEATRICAL
                                    && cr.getReleaseDate() != null && cr.getReleaseDate().isAfter(to));
                    if (movedToAnotherYear) {
                        dropped.forEach(cr -> { m.getCountryReleases().remove(cr); cr.setMovie(null); });
                        m.applyReleaseStatus(ReleaseStatus.RESCHEDULED, wasDue, null, ReleaseStatus.BY_SYNC);
                        LocalDate newDate = m.getCountryReleases().stream()
                                .filter(cr -> feed.countryCode.equals(cr.getCountryCode()) && cr.getReleaseDate() != null
                                        && cr.getReleaseDate().isAfter(to))
                                .map(CountryRelease::getReleaseDate).min(LocalDate::compareTo).orElse(null);
                        events.publishEvent(new ReleaseChangeEvent(m.getId(), FilmChange.MOVED, wasDue, newDate,
                                ReleaseStatus.BY_SYNC, null));
                    } else {
                        postponed++;
                        m.applyReleaseStatus(ReleaseStatus.POSTPONED, wasDue,
                                "Taken off Wikipedia's " + listName + ". It may have been postponed or renamed.",
                                ReleaseStatus.BY_SYNC);
                        events.publishEvent(new ReleaseChangeEvent(m.getId(), FilmChange.POSTPONED, wasDue, null,
                                ReleaseStatus.BY_SYNC, null));
                    }
                    LocalDate earliest = MovieStatusCalculator.earliestDate(m);
                    if (earliest != null) m.setPrimaryReleaseDate(earliest);
                    m.setReleaseBucket(MovieStatusCalculator.calculateBucket(m, today));
                    movieRepository.save(m);
                    log.info("{} is no longer on {} ({})", m.getTitle(), listName,
                            movedToAnotherYear ? "moved to another year" : "marked postponed");
                }
                return postponed;
            });
            marked += n == null ? 0 : n;
        }
        return marked;
    }

    private String extractWikiPageTitle(Element titleEl) {
        for (Element a : titleEl.select("a[href^=/wiki/]")) {
            String href = a.attr("href");
            if (href.contains("redlink=1") || href.contains(":")) continue;
            String raw = href.substring("/wiki/".length());
            int hash = raw.indexOf('#');
            if (hash >= 0) raw = raw.substring(0, hash);
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        }
        return null;
    }

    private String cleanText(Element el) {
        Element clone = el.clone();
        clone.select("sup.reference, .mw-ref, style, script").remove();
        return clone.text().replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    private Month parseMonth(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String compact = raw.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT);
        if (MONTH_MAP.containsKey(compact)) {
            return MONTH_MAP.get(compact);
        }
        return null;
    }

    private Month parseMonthFromAnyToken(String raw) {
        if (raw == null || raw.isBlank()) return null;
        for (String token : raw.split("[\\s,;/-]+")) {
            Month m = parseMonth(token);
            if (m != null) return m;
        }
        return null;
    }

    private Integer parseDay(String raw) {
        if (raw == null || raw.isBlank()) return null;
        Matcher m = DAY_PATTERN.matcher(raw);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return null;
    }

    private int parseSpan(String attr) {
        if (attr == null || attr.isBlank()) return 1;
        try {
            return Math.max(1, Integer.parseInt(attr.trim()));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private void updateSyncState(
            String status, String provider, int pagesFetched, int totalPages,
            int moviesSynced, int countriesDiscovered, String message) {
        syncStateWriter.update(status, provider, pagesFetched, totalPages, moviesSynced, countriesDiscovered, message);
    }

    private static class SpanTracker {
        final Element element;
        int remaining;

        SpanTracker(Element element, int remaining) {
            this.element = element;
            this.remaining = remaining;
        }
    }

    private record ParsedFilm(
            String title,
            String wikiTitle,
            LocalDate releaseDate,
            String director,
            String cast,
            String studio,
            String language
    ) {}
}
