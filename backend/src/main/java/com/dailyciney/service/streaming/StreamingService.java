package com.dailyciney.service.streaming;

import com.dailyciney.dto.StreamingDtos.OttDto;
import com.dailyciney.dto.StreamingDtos.OttItemDto;
import com.dailyciney.dto.StreamingDtos.PickDto;
import com.dailyciney.dto.StreamingDtos.ProviderDto;
import com.dailyciney.dto.StreamingDtos.ProvidersDto;
import com.dailyciney.dto.StreamingDtos.RecommendationsDto;
import com.dailyciney.model.AppSettings;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.Movie;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.repository.UserFilmRepository;
import com.dailyciney.service.CountryMetadata;
import com.dailyciney.service.MovieQueryService;
import com.dailyciney.service.PosterResolverService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * "What to stream tonight": films on the member's streaming services in their region, ranked for them.
 *
 * <p>Streaming availability comes from TMDB (which gets it from JustWatch), so a TMDB key is needed. Candidates are
 * TMDB's flat-rate (subscription) films in the region, from popular lists, the region's own film industries and the
 * member's favourite languages and genres. A built-in recommender ranks them from the member's ratings, likes and
 * watchlist. With an Anthropic API key, Claude picks the final list from those same candidates (so it can only
 * suggest films that really are streaming) and writes a short reason for each.
 */
@Service
public class StreamingService {

    private static final Logger log = LoggerFactory.getLogger(StreamingService.class);

    private static final int PICKS = 18;
    private static final int AI_PICKS = 12;
    private static final int RANKED_CANDIDATES = 40;
    private static final int MAX_SEEDS_WITH_LOOKUP = 25;
    private static final Duration DISCOVER_TTL = Duration.ofHours(6);
    private static final Duration PROVIDERS_TTL = Duration.ofHours(24);
    private static final Duration DETAILS_TTL = Duration.ofDays(7);
    private static final Duration RESULT_TTL = Duration.ofHours(6);
    /** When Claude failed and built-in picks were shown, try Claude again soon rather than in six hours. */
    private static final Duration FALLBACK_TTL = Duration.ofMinutes(5);
    private static final Duration AI_REFRESH_GAP = Duration.ofMinutes(2);

    private final AppSettingsRepository settingsRepository;
    private final UserFilmRepository userFilmRepository;
    private final MovieRepository movieRepository;
    private final MovieQueryService movieQueryService;
    private final PosterResolverService posterResolver;
    private final TransactionTemplate tx;
    private final ObjectMapper mapper;
    private final RestClient http;
    private final RestClient aiHttp;
    private final String tmdbBaseUrl;
    private final String anthropicUrl;
    private final String model;
    private final ExecutorService pool = Executors.newFixedThreadPool(6);

    private final TtlCache<String, JsonNode> tmdbCache = new TtlCache<>(3000);
    private final TtlCache<String, RecommendationsDto> results = new TtlCache<>(500);
    private final TtlCache<String, OttDto> ottResults = new TtlCache<>(200);
    private final Map<String, Instant> lastRefresh = new ConcurrentHashMap<>();

    public StreamingService(AppSettingsRepository settingsRepository,
                            UserFilmRepository userFilmRepository,
                            MovieRepository movieRepository,
                            MovieQueryService movieQueryService,
                            PosterResolverService posterResolver,
                            TransactionTemplate tx,
                            ObjectMapper mapper,
                            RestClient.Builder restClientBuilder,
                            @Value("${dailyciney.tmdb.base-url:https://api.themoviedb.org/3}") String tmdbBaseUrl,
                            @Value("${dailyciney.ai.anthropic-url:https://api.anthropic.com/v1/messages}") String anthropicUrl,
                            @Value("${dailyciney.ai.model:claude-haiku-5-5}") String model) {
        this.settingsRepository = settingsRepository;
        this.userFilmRepository = userFilmRepository;
        this.movieRepository = movieRepository;
        this.movieQueryService = movieQueryService;
        this.posterResolver = posterResolver;
        this.tx = tx;
        this.mapper = mapper;
        this.http = restClientBuilder.clone().build();
        SimpleClientHttpRequestFactory aiTimeouts = new SimpleClientHttpRequestFactory();
        aiTimeouts.setConnectTimeout(Duration.ofSeconds(10));
        aiTimeouts.setReadTimeout(Duration.ofSeconds(60));
        this.aiHttp = restClientBuilder.clone().requestFactory(aiTimeouts).build();
        this.tmdbBaseUrl = tmdbBaseUrl.replaceAll("/+$", "");
        this.anthropicUrl = anthropicUrl;
        this.model = model;
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }

    // --- Public API --------------------------------------------------------------------------------------------

    /**
     * TMDB ids of shops that only rent or sell (Apple TV store, Google Play Movies, Fandango At Home, Amazon Video,
     * Microsoft Store, Rakuten TV, Sky Store, Chili): they aren't streaming services to subscribe to.
     */
    static final Set<Integer> STORE_ONLY = Set.of(2, 3, 7, 10, 35, 40, 68, 130);

    /** Streaming services available in a region (for films or series), most prominent first. */
    public ProvidersDto providers(String regionRaw) {
        String region = normRegion(regionRaw);
        String name = CountryMetadata.countryName(region);
        if (!hasTmdb()) return new ProvidersDto(region, name, false, List.of());
        Map<Integer, JsonNode> rows = new LinkedHashMap<>();
        Map<Integer, Integer> priority = new HashMap<>();
        for (String kind : List.of("movie", "tv")) {
            JsonNode root;
            try {
                root = tmdb("/watch/providers/" + kind + "?language=en-US&watch_region=" + region, PROVIDERS_TTL);
            } catch (RuntimeException e) {
                if (kind.equals("movie")) throw e;
                continue;
            }
            for (JsonNode r : root.path("results")) {
                int id = r.path("provider_id").asInt(0);
                if (id <= 0 || STORE_ONLY.contains(id) || r.path("provider_name").asText("").isBlank()) continue;
                int p = r.path("display_priorities").path(region).asInt(r.path("display_priority").asInt(999));
                rows.putIfAbsent(id, r);
                priority.merge(id, p, Math::min);
            }
        }
        List<ProviderDto> list = rows.values().stream()
                .sorted(Comparator.comparingInt(r -> priority.get(r.path("provider_id").asInt())))
                .limit(80)
                .map(r -> new ProviderDto(r.path("provider_id").asInt(), r.path("provider_name").asText().strip(),
                        logo(r.path("logo_path").asText(""))))
                .toList();
        return new ProvidersDto(region, name, true, list);
    }

    /** Recommendations for a member (or a guest when user is null) in a region, limited to some services. */
    public RecommendationsDto recommend(AppUser user, String regionRaw, List<Integer> providerIds, boolean refresh) {
        String region = normRegion(regionRaw);
        String regionName = CountryMetadata.countryName(region);
        List<Integer> providers = providerIds == null ? List.of()
                : providerIds.stream().filter(Objects::nonNull).filter(p -> p > 0).distinct().sorted().limit(40).toList();
        AppSettings settings = settingsRepository.findById(1L).orElse(null);
        String aiKey = settings == null ? "" : settings.getAnthropicApiKey().trim();
        boolean aiAvailable = !aiKey.isEmpty();
        if (!hasTmdb()) {
            return new RecommendationsDto("NEEDS_TMDB_KEY", "BUILT_IN", false, aiAvailable, null, region, regionName,
                    List.of(), List.of(), Instant.now());
        }

        Taste taste = user == null ? new Taste() : taste(user);
        String who = user == null ? "guest" : "u" + user.getId();
        String cacheKey = who + "|" + region + "|" + providers + "|" + taste.hash + "|" + aiAvailable;
        RecommendationsDto cached = results.get(cacheKey);
        if (cached != null) {
            Instant last = lastRefresh.get(who);
            boolean tooSoon = last != null && last.isAfter(Instant.now().minus(AI_REFRESH_GAP));
            if (!refresh || tooSoon) return cached;
        }
        if (refresh) lastRefresh.put(who, Instant.now());

        RecommendationsDto dto;
        try {
            dto = build(taste, region, regionName, providers, aiKey);
        } catch (Exception e) {
            log.warn("Streaming recommendations failed for {}: {}", region, e.getMessage());
            return new RecommendationsDto("UNAVAILABLE", "BUILT_IN", taste.personal(), aiAvailable,
                    "Couldn't reach TMDB for streaming data. Try again in a moment.", region, regionName,
                    List.of(), List.of(), Instant.now());
        }
        results.put(cacheKey, dto, dto.aiNote() != null ? FALLBACK_TTL : RESULT_TTL);
        return dto;
    }

    /**
     * Films coming to streaming in a region soon (next 60 days) and those that arrived in the last 3 weeks, from
     * TMDB's digital release dates, with the services that have them. {@code providerIds} only marks which are
     * on the member's services; nothing is hidden.
     */
    public OttDto comingToStreaming(String regionRaw, List<Integer> providerIds) {
        String region = normRegion(regionRaw);
        String regionName = CountryMetadata.countryName(region);
        Set<Integer> mine = providerIds == null ? Set.of()
                : providerIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (!hasTmdb()) {
            return new OttDto("NEEDS_TMDB_KEY", region, regionName, List.of(), List.of(), Instant.now());
        }
        String cacheKey = region + "|" + new TreeSet<>(mine);
        OttDto cached = ottResults.get(cacheKey);
        if (cached != null) return cached;
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(21);
        LocalDate to = today.plusDays(60);
        try {
            LinkedHashMap<Long, JsonNode> found = new LinkedHashMap<>();
            for (int page = 1; page <= 3 && found.size() < 40; page++) {
                JsonNode root = tmdb("/discover/movie?region=" + region + "&with_release_type=4&release_date.gte=" + from
                        + "&release_date.lte=" + to + "&sort_by=popularity.desc&include_adult=false&page=" + page, DISCOVER_TTL);
                for (JsonNode r : root.path("results")) {
                    long id = r.path("id").asLong(0);
                    if (id > 0) found.putIfAbsent(id, r);
                }
                if (page >= root.path("total_pages").asInt(1)) break;
            }
            List<Future<OttItemDto>> jobs = new ArrayList<>();
            for (JsonNode r : found.values().stream().limit(40).toList()) {
                jobs.add(pool.submit(() -> ottItem(r, region, from, to, mine)));
            }
            List<OttItemDto> items = new ArrayList<>();
            for (Future<OttItemDto> job : jobs) {
                try {
                    OttItemDto item = job.get(20, TimeUnit.SECONDS);
                    if (item != null) items.add(item);
                } catch (Exception e) {
                    job.cancel(true);
                }
            }
            // Link films that are in DailyCiney to their pages.
            List<OttItemDto> linked = items.stream().map(i -> {
                Long filmId = movieRepository.findByTmdbId(i.tmdbId())
                        .or(() -> movieRepository.findFirstByTmdbRefAndTmdbIdIsNull(String.valueOf(i.tmdbId())))
                        .map(com.dailyciney.model.Movie::getId).orElse(null);
                return new OttItemDto(i.tmdbId(), i.title(), i.year(), i.languageName(), i.posterUrl(), i.date(),
                        i.providers(), i.watchUrl(), filmId, i.onYourServices());
            }).toList();
            List<OttItemDto> upcoming = linked.stream().filter(i -> !i.date().isBefore(today))
                    .sorted(Comparator.comparing(OttItemDto::date)).limit(24).toList();
            List<OttItemDto> recent = linked.stream().filter(i -> i.date().isBefore(today))
                    .sorted(Comparator.comparing(OttItemDto::date).reversed()).limit(12).toList();
            OttDto dto = new OttDto("OK", region, regionName, upcoming, recent, Instant.now());
            ottResults.put(cacheKey, dto, RESULT_TTL);
            return dto;
        } catch (Exception e) {
            log.warn("Coming-to-streaming list failed for {}: {}", region, e.getMessage());
            return new OttDto("UNAVAILABLE", region, regionName, List.of(), List.of(), Instant.now());
        }
    }

    /** One film's digital release date in the region (null if TMDB has none in the window) and its services. */
    private OttItemDto ottItem(JsonNode r, String region, LocalDate from, LocalDate to, Set<Integer> mine) {
        long id = r.path("id").asLong();
        LocalDate digital = null;
        for (JsonNode c : tmdb("/movie/" + id + "/release_dates", PROVIDERS_TTL).path("results")) {
            if (!region.equals(c.path("iso_3166_1").asText())) continue;
            for (JsonNode d : c.path("release_dates")) {
                if (d.path("type").asInt() != 4) continue;
                String iso = d.path("release_date").asText("");
                if (iso.length() < 10) continue;
                LocalDate day = LocalDate.parse(iso.substring(0, 10));
                if (!day.isBefore(from) && !day.isAfter(to) && (digital == null || day.isBefore(digital))) digital = day;
            }
        }
        if (digital == null) return null;
        Cand c = new Cand();
        c.id = id;
        loadProviders(c, region);
        String date = r.path("release_date").asText("");
        String lang = r.path("original_language").asText(null);
        String poster = r.path("poster_path").asText("");
        return new OttItemDto(id, r.path("title").asText(r.path("original_title").asText("Untitled")),
                date.length() >= 4 ? Integer.valueOf(date.substring(0, 4)) : null,
                lang == null ? null : CountryMetadata.languageName(lang),
                poster.isBlank() ? null : "https://image.tmdb.org/t/p/w342" + poster,
                digital, c.providers.stream().limit(4).toList(), c.watchUrl, null,
                c.providers.stream().anyMatch(p -> mine.contains(p.id())));
    }

    // --- Building the list -------------------------------------------------------------------------------------

    private RecommendationsDto build(Taste taste, String region, String regionName, List<Integer> providers, String aiKey) {
        Map<Integer, String> genreNames = genreNames();
        Map<Long, Cand> pool = candidates(region, providers, taste);
        List<String> regionLangs = movieQueryService.languagesForCountry(region).stream()
                .map(l -> l.code()).filter(Objects::nonNull).limit(4).toList();

        int thisYear = LocalDate.now().getYear();
        List<Cand> ranked = pool.values().stream()
                .filter(c -> !taste.seen(c))
                .peek(c -> c.score = score(c, taste, regionLangs, thisYear))
                .sorted(Comparator.comparingDouble((Cand c) -> c.score).reversed())
                .limit(RANKED_CANDIDATES + 20)
                .toList();

        // Where each one streams (one TMDB call per film, cached for a day), keeping only the member's services.
        List<CompletableFuture<Void>> lookups = ranked.stream()
                .map(c -> CompletableFuture.runAsync(() -> loadProviders(c, region), this.pool))
                .toList();
        CompletableFuture.allOf(lookups.toArray(CompletableFuture[]::new)).join();
        Set<Integer> wanted = new HashSet<>(providers);
        List<Cand> available = ranked.stream()
                .filter(c -> !c.providers.isEmpty())
                .filter(c -> wanted.isEmpty() || c.providers.stream().anyMatch(p -> wanted.contains(p.id())))
                .limit(RANKED_CANDIDATES)
                .toList();

        String source = "BUILT_IN";
        String aiNote = null;
        List<PickDto> picks = null;
        if (!aiKey.isEmpty() && available.size() >= 6) {
            try {
                picks = aiPicks(aiKey, available, taste, regionName, providerNames(available, wanted), genreNames);
                source = "CLAUDE";
            } catch (AiProblem p) {
                aiNote = p.getMessage();
            } catch (Exception e) {
                log.warn("Claude recommendations failed: {}", e.getMessage());
                aiNote = "Couldn't reach Claude, so these are DailyCiney's own picks.";
            }
        }
        if (picks == null) picks = builtInPicks(available, taste, regionName, genreNames);

        List<String> basedOn = taste.seeds.stream().filter(s -> s.weight > 0)
                .sorted(Comparator.comparingDouble((Seed s) -> s.weight).reversed())
                .map(s -> s.title).distinct().limit(5).toList();
        return new RecommendationsDto("OK", source, taste.personal(), !aiKey.isEmpty(), aiNote, region, regionName,
                basedOn, picks, Instant.now());
    }

    /** Films streaming (flat-rate) in the region, from several TMDB lists, deduplicated. */
    private Map<Long, Cand> candidates(String region, List<Integer> providers, Taste taste) {
        String base = "/discover/movie?include_adult=false&language=en-US&watch_region=" + region
                + "&with_watch_monetization_types=flatrate"
                + (providers.isEmpty() ? "" : "&with_watch_providers="
                + providers.stream().map(String::valueOf).collect(Collectors.joining("%7C")));
        List<String> queries = new ArrayList<>();
        for (int p = 1; p <= 3; p++) queries.add(base + "&sort_by=popularity.desc&vote_count.gte=10&page=" + p);
        queries.add(base + "&sort_by=vote_average.desc&vote_count.gte=300&primary_release_date.gte="
                + LocalDate.now().minusYears(4) + "&page=1");

        // The region's own film industries (by how many of its releases are in each language) ...
        LinkedHashSet<String> langs = new LinkedHashSet<>();
        movieQueryService.languagesForCountry(region).stream().map(l -> l.code())
                .filter(c -> c != null && c.matches("[a-z]{2}")).limit(3).forEach(langs::add);
        // ... and the member's favourite languages and genres.
        List<String> tasteLangs = taste.topLanguages(3);
        langs.addAll(tasteLangs);
        for (String lang : langs.stream().limit(5).toList()) {
            queries.add(base + "&sort_by=popularity.desc&vote_count.gte=3&with_original_language=" + lang + "&page=1");
            if (tasteLangs.contains(lang)) {
                queries.add(base + "&sort_by=vote_average.desc&vote_count.gte=50&with_original_language=" + lang + "&page=1");
            }
        }
        for (Integer g : taste.topGenres(2)) {
            queries.add(base + "&sort_by=popularity.desc&vote_count.gte=20&with_genres=" + g + "&page=1");
        }

        List<CompletableFuture<JsonNode>> futures = queries.stream()
                .map(q -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return tmdb(q, DISCOVER_TTL);
                    } catch (Exception e) {
                        log.debug("TMDB list skipped ({}): {}", q, e.getMessage());
                        return null;
                    }
                }, pool))
                .toList();
        Map<Long, Cand> out = new LinkedHashMap<>();
        int failures = 0;
        for (CompletableFuture<JsonNode> f : futures) {
            JsonNode root = f.join();
            if (root == null) {
                failures++;
                continue;
            }
            for (JsonNode r : root.path("results")) {
                long id = r.path("id").asLong(0);
                if (id <= 0 || out.containsKey(id)) continue;
                out.put(id, Cand.from(r));
            }
        }
        if (out.isEmpty() && failures == queries.size()) throw new IllegalStateException("TMDB unreachable");
        return out;
    }

    private double score(Cand c, Taste t, List<String> regionLangs, int thisYear) {
        double quality = clamp((c.vote - 5) / 4.0) * Math.sqrt(Math.min(1.0, c.votes / 400.0));
        double pop = clamp(Math.log10(1 + c.popularity) / 2.5);
        int age = c.year == null ? 10 : Math.max(0, thisYear - c.year);
        double recency = age <= 1 ? 1 : age <= 3 ? 0.6 : age <= 8 ? 0.3 : 0.1;
        boolean local = c.lang != null && regionLangs.contains(c.lang);
        if (!t.personal()) {
            return 0.45 * quality + 0.30 * pop + 0.15 * recency + (local ? 0.15 : 0) + (t.onWatchlist(c) ? 0.5 : 0);
        }
        double lang = t.lang.getOrDefault(c.lang, 0.0);
        double genre = c.genres.stream().mapToDouble(g -> t.genre.getOrDefault(g, 0.0)).max().orElse(0);
        double dislike = c.genres.stream().mapToDouble(g -> Math.min(0, t.genre.getOrDefault(g, 0.0))).sum();
        return 0.30 * genre + 0.25 * lang + 0.25 * quality + 0.10 * pop + 0.10 * recency
                + 0.10 * Math.max(-1, dislike) + (local ? 0.05 : 0) + (t.onWatchlist(c) ? 0.5 : 0);
    }

    /** Best-first with a little variety: repeated genres and languages are nudged down. */
    private List<PickDto> builtInPicks(List<Cand> available, Taste taste, String regionName, Map<Integer, String> genreNames) {
        List<Cand> left = new ArrayList<>(available);
        List<Cand> chosen = new ArrayList<>();
        Map<Integer, Integer> genreCount = new HashMap<>();
        Map<String, Integer> langCount = new HashMap<>();
        while (chosen.size() < PICKS && !left.isEmpty()) {
            Cand best = null;
            double bestScore = -9;
            for (Cand c : left) {
                double s = c.score;
                if (!c.genres.isEmpty()) s *= Math.pow(0.88, genreCount.getOrDefault(c.genres.get(0), 0));
                int sameLang = langCount.getOrDefault(c.lang, 0);
                if (sameLang >= 4) s *= Math.pow(0.9, sameLang - 3);
                if (s > bestScore) {
                    bestScore = s;
                    best = c;
                }
            }
            left.remove(best);
            chosen.add(best);
            if (!best.genres.isEmpty()) genreCount.merge(best.genres.get(0), 1, Integer::sum);
            langCount.merge(best.lang, 1, Integer::sum);
        }
        return chosen.stream().map(c -> pick(c, builtInReason(c, taste, regionName, genreNames), taste, genreNames)).toList();
    }

    private String builtInReason(Cand c, Taste t, String regionName, Map<Integer, String> genreNames) {
        if (t.onWatchlist(c)) return "It's on your watchlist, and it's streaming now.";
        String langName = c.lang == null ? null : CountryMetadata.languageName(c.lang);
        if (t.personal()) {
            Seed best = null;
            int bestOverlap = 0;
            Integer sharedGenre = null;
            for (Seed s : t.seeds) {
                if (s.weight < 0.4) continue;
                Integer shared = c.genres.stream().filter(s.genres::contains).findFirst().orElse(null);
                int overlap = (shared != null ? 2 : 0) + (Objects.equals(s.language, c.lang) ? 1 : 0);
                if (shared != null && overlap > bestOverlap) {
                    best = s;
                    bestOverlap = overlap;
                    sharedGenre = shared;
                }
            }
            if (best != null) {
                String genre = genreNames.getOrDefault(sharedGenre, "film").toLowerCase(Locale.ROOT);
                String what = bestOverlap >= 3 && langName != null ? langName + " " + genre : genre;
                return "Because you " + best.verb + " " + best.title + (best.stars != null ? " " + best.stars : "")
                        + ": another " + what + ".";
            }
            if (c.lang != null && t.lang.getOrDefault(c.lang, 0.0) >= 0.6 && langName != null) {
                return "You rate " + langName + " films highly.";
            }
        }
        if (c.votes >= 200 && c.vote >= 7.0) {
            return String.format(Locale.ROOT, "Rated %.1f by %s people on TMDB.", c.vote, compact(c.votes));
        }
        String service = c.providers.isEmpty() ? "streaming" : c.providers.get(0).name();
        return "Popular on " + service + " in " + regionName + ".";
    }

    // --- Claude -------------------------------------------------------------------------------------------------

    static final class AiProblem extends RuntimeException {
        AiProblem(String message) {
            super(message);
        }
    }

    private List<PickDto> aiPicks(String key, List<Cand> candidates, Taste taste, String regionName,
                                  String services, Map<Integer, String> genreNames) throws Exception {
        StringBuilder p = new StringBuilder();
        p.append("Viewer in ").append(regionName).append(". Streaming services: ").append(services).append(".\n\n");
        if (taste.personal()) {
            p.append("What they've told DailyCiney (their own ratings out of 5 stars):\n");
            taste.seeds.stream().sorted(Comparator.comparingDouble((Seed s) -> -s.weight)).limit(25).forEach(s ->
                    p.append("- ").append(s.title).append(s.year != null ? " (" + s.year + ")" : "")
                            .append(s.language != null ? ", " + CountryMetadata.languageName(s.language) : "")
                            .append(": ").append(s.verb).append(s.stars != null ? " " + s.stars : "").append('\n'));
        } else {
            p.append("They haven't rated anything yet: pick a varied, crowd-pleasing mix, including films from ")
                    .append(regionName).append("'s own film industries.\n");
        }
        p.append("\nCandidates, all streaming for them now (id | title | year | language | genres | TMDB rating (votes) | on):\n");
        for (Cand c : candidates) {
            p.append(c.id).append(" | ").append(c.title.replace('|', '/'))
                    .append(" | ").append(c.year == null ? "?" : c.year)
                    .append(" | ").append(c.lang == null ? "?" : CountryMetadata.languageName(c.lang))
                    .append(" | ").append(c.genres.stream().map(g -> genreNames.getOrDefault(g, "")).filter(s -> !s.isBlank())
                            .collect(Collectors.joining(", ")))
                    .append(" | ").append(String.format(Locale.ROOT, "%.1f (%d)", c.vote, c.votes))
                    .append(" | ").append(c.providers.stream().map(ProviderDto::name).limit(3).collect(Collectors.joining(", ")))
                    .append('\n');
        }
        p.append("\nPick the ").append(AI_PICKS).append(" best for this viewer, best first. Vary languages and moods where it suits them. ")
                .append("Never pick a film they already rated or liked. Each reason: one sentence under 20 words, ")
                .append("speaking to them as \"you\", tied to their taste, no plot spoilers.\n")
                .append("Return only JSON: {\"picks\":[{\"id\":123,\"reason\":\"...\"}]}");

        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        body.put("max_tokens", 2000);
        body.put("system", "You recommend films to stream tonight. Only choose films from the candidate list you are given, "
                + "by their id. Answer with JSON only, no other text.");
        ArrayNode messages = body.putArray("messages");
        ObjectNode msg = messages.addObject();
        msg.put("role", "user");
        msg.put("content", p.toString());

        JsonNode resp;
        try {
            resp = aiHttp.post()
                    .uri(URI.create(anthropicUrl))
                    .header("x-api-key", key)
                    .header("anthropic-version", "2023-06-01")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    // Bytes, so the request has a Content-Length instead of being sent in chunks.
                    .body(mapper.writeValueAsBytes(body))
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            int code = e.getStatusCode().value();
            if (code == 401 || code == 403) throw new AiProblem("Claude didn't accept the Anthropic API key, so these are DailyCiney's own picks.");
            if (code == 429) throw new AiProblem("Claude is rate-limited right now, so these are DailyCiney's own picks.");
            if (code == 404 || code == 400) throw new AiProblem("Claude couldn't use model \"" + model + "\", so these are DailyCiney's own picks.");
            throw e;
        } catch (HttpServerErrorException e) {
            throw new AiProblem("Claude is busy right now, so these are DailyCiney's own picks.");
        }
        StringBuilder text = new StringBuilder();
        if (resp != null) {
            for (JsonNode part : resp.path("content")) {
                if ("text".equals(part.path("type").asText())) text.append(part.path("text").asText(""));
            }
        }
        int start = text.indexOf("{");
        int end = text.lastIndexOf("}");
        if (start < 0 || end <= start) throw new AiProblem("Claude's answer couldn't be read, so these are DailyCiney's own picks.");
        JsonNode parsed = mapper.readTree(text.substring(start, end + 1));

        Map<Long, Cand> byId = new HashMap<>();
        candidates.forEach(c -> byId.put(c.id, c));
        List<PickDto> picks = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (JsonNode node : parsed.path("picks")) {
            long id = node.path("id").asLong(0);
            Cand c = byId.get(id);
            if (c == null || !used.add(id)) continue; // only real candidates, once each
            String reason = node.path("reason").asText("").strip().replaceAll("\\s+", " ");
            if (reason.length() > 220) reason = reason.substring(0, 217) + "...";
            if (reason.isBlank()) reason = builtInReason(c, taste, "", genreNames);
            picks.add(pick(c, reason, taste, genreNames));
            if (picks.size() >= AI_PICKS) break;
        }
        if (picks.size() < 6) throw new AiProblem("Claude's answer didn't match the films on offer, so these are DailyCiney's own picks.");
        return picks;
    }

    // --- Taste -------------------------------------------------------------------------------------------------

    /** A film the member told us about, with how much it counts (-1 disliked .. +1 loved). */
    static final class Seed {
        long movieId;
        String title;
        Integer year;
        String language;
        Set<Integer> genres = new HashSet<>();
        double weight;
        String verb;
        String stars;
        Long tmdbId;
        String genreText;
    }

    static final class Taste {
        final Map<String, Double> lang = new HashMap<>();
        final Map<Integer, Double> genre = new HashMap<>();
        final List<Seed> seeds = new ArrayList<>();
        final Set<String> seenKeys = new HashSet<>();
        final Set<Long> seenTmdb = new HashSet<>();
        final Set<String> watchlistKeys = new HashSet<>();
        final Set<Long> watchlistTmdb = new HashSet<>();
        String hash = "none";

        boolean personal() {
            return seeds.stream().anyMatch(s -> s.weight != 0);
        }

        boolean seen(Cand c) {
            return seenTmdb.contains(c.id) || keys(c).stream().anyMatch(seenKeys::contains);
        }

        boolean onWatchlist(Cand c) {
            return watchlistTmdb.contains(c.id) || keys(c).stream().anyMatch(watchlistKeys::contains);
        }

        List<String> topLanguages(int n) {
            return lang.entrySet().stream().filter(e -> e.getValue() > 0.2)
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .map(Map.Entry::getKey).filter(l -> l.matches("[a-z]{2}")).limit(n).toList();
        }

        List<Integer> topGenres(int n) {
            return genre.entrySet().stream().filter(e -> e.getValue() > 0.2)
                    .sorted(Map.Entry.<Integer, Double>comparingByValue().reversed())
                    .map(Map.Entry::getKey).limit(n).toList();
        }

        private static List<String> keys(Cand c) {
            List<String> k = new ArrayList<>();
            for (String t : List.of(c.title, c.original == null ? "" : c.original)) {
                String n = norm(t);
                if (n.isEmpty()) continue;
                if (c.year == null) k.add(n + "|?");
                else for (int d = -1; d <= 1; d++) k.add(n + "|" + (c.year + d));
            }
            return k;
        }
    }

    private Taste taste(AppUser user) {
        Taste t = new Taste();
        List<Seed> raw = tx.execute(s -> {
            List<Seed> out = new ArrayList<>();
            userFilmRepository.findByUserId(user.getId()).forEach(uf -> {
                Movie m = uf.getMovie();
                Integer year = m.getPrimaryReleaseDate() == null ? null : m.getPrimaryReleaseDate().getYear();
                Long tmdb = m.getTmdbId() != null ? m.getTmdbId()
                        : m.getTmdbRef() != null && m.getTmdbRef().matches("\\d+") ? Long.valueOf(m.getTmdbRef()) : null;
                String key = norm(m.getTitle()) + "|" + (year == null ? "?" : year);
                if (uf.isWatched()) {
                    t.seenKeys.add(key);
                    if (tmdb != null) t.seenTmdb.add(tmdb);
                } else if (uf.isWatchlisted()) {
                    t.watchlistKeys.add(key);
                    if (tmdb != null) t.watchlistTmdb.add(tmdb);
                }
                double w = 0;
                String verb = null;
                String stars = null;
                Integer r = uf.getRating();
                if (r != null && r > 0) {
                    w = (r - 5) / 5.0;
                    verb = "rated";
                    stars = stars(r);
                }
                if (uf.isLiked()) {
                    w = verb != null ? w + 0.3 : 0.6;
                    if (verb == null) verb = "liked";
                }
                if (w == 0 && uf.isWatchlisted() && !uf.isWatched()) {
                    w = 0.4;
                    verb = "saved";
                }
                if (w == 0 && uf.isWatched()) {
                    w = 0.15;
                    verb = "watched";
                }
                if (w == 0) return;
                Seed seed = new Seed();
                seed.movieId = m.getId();
                seed.title = m.getTitle();
                seed.year = year;
                seed.language = m.getOriginalLanguage();
                seed.weight = Math.max(-1, Math.min(1.3, w));
                seed.verb = verb;
                seed.stars = stars;
                seed.tmdbId = tmdb;
                seed.genreText = m.getGenres();
                out.add(seed);
            });
            return out;
        });
        if (raw == null || raw.isEmpty()) return t;

        // Genres: from the film record, or looked up on TMDB (and saved back) for the strongest signals.
        Map<String, Integer> genreIds = new HashMap<>();
        genreNames().forEach((id, name) -> genreIds.put(name.toLowerCase(Locale.ROOT), id));
        raw.sort(Comparator.comparingDouble((Seed s) -> -Math.abs(s.weight)));
        List<CompletableFuture<Void>> lookups = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            Seed s = raw.get(i);
            if (s.genreText != null && !s.genreText.isBlank()) {
                for (String g : s.genreText.split(",")) {
                    Integer id = genreIds.get(g.strip().toLowerCase(Locale.ROOT));
                    if (id != null) s.genres.add(id);
                }
            } else if (i < MAX_SEEDS_WITH_LOOKUP) {
                lookups.add(CompletableFuture.runAsync(() -> fillGenres(s), pool));
            }
        }
        CompletableFuture.allOf(lookups.toArray(CompletableFuture[]::new)).join();

        for (Seed s : raw) {
            if (s.language != null) t.lang.merge(s.language, s.weight, Double::sum);
            for (Integer g : s.genres) t.genre.merge(g, s.weight, Double::sum);
            t.seeds.add(s);
        }
        normalize(t.lang);
        normalize(t.genre);
        t.hash = Integer.toHexString(raw.stream().map(s -> s.movieId + ":" + Math.round(s.weight * 10))
                .sorted().collect(Collectors.joining(",")).hashCode());
        return t;
    }

    /** Looks the film up on TMDB for its genres, and saves them (and the TMDB id) to the film record. */
    private void fillGenres(Seed s) {
        try {
            Long id = s.tmdbId;
            if (id == null) {
                PosterResolverService.TmdbMatch match = posterResolver.lookupTmdbMatch(s.title, s.year, s.language, false);
                if (match == null || match.id() <= 0) return;
                id = match.id();
            }
            JsonNode details = tmdb("/movie/" + id + "?language=en-US", DETAILS_TTL);
            List<String> names = new ArrayList<>();
            for (JsonNode g : details.path("genres")) {
                int gid = g.path("id").asInt(0);
                if (gid > 0) s.genres.add(gid);
                String name = g.path("name").asText("");
                if (!name.isBlank()) names.add(name);
            }
            long tmdbId = id;
            tx.executeWithoutResult(st -> movieRepository.findById(s.movieId).ifPresent(m -> {
                boolean changed = false;
                if ((m.getGenres() == null || m.getGenres().isBlank()) && !names.isEmpty()) {
                    m.setGenres(String.join(", ", names));
                    changed = true;
                }
                if (m.getTmdbId() == null && m.getTmdbRef() == null) {
                    m.setTmdbRef(String.valueOf(tmdbId));
                    changed = true;
                }
                if (changed) movieRepository.save(m);
            }));
        } catch (Exception e) {
            log.debug("Genre lookup skipped for {}: {}", s.title, e.getMessage());
        }
    }

    // --- TMDB helpers ------------------------------------------------------------------------------------------

    /** A streaming candidate from TMDB's discover results. */
    static final class Cand {
        long id;
        String title;
        String original;
        Integer year;
        String lang;
        List<Integer> genres = new ArrayList<>();
        String overview;
        String posterPath;
        double vote;
        int votes;
        double popularity;
        double score;
        List<ProviderDto> providers = List.of();
        String watchUrl;

        static Cand from(JsonNode r) {
            Cand c = new Cand();
            c.id = r.path("id").asLong();
            c.title = r.path("title").asText("").strip();
            c.original = r.path("original_title").asText("").strip();
            String date = r.path("release_date").asText("");
            c.year = date.length() >= 4 && date.substring(0, 4).matches("\\d{4}") ? Integer.parseInt(date.substring(0, 4)) : null;
            String lang = r.path("original_language").asText("");
            c.lang = lang.isBlank() ? null : lang;
            r.path("genre_ids").forEach(g -> c.genres.add(g.asInt()));
            c.overview = r.path("overview").asText("");
            c.posterPath = r.path("poster_path").asText("");
            c.vote = r.path("vote_average").asDouble(0);
            c.votes = r.path("vote_count").asInt(0);
            c.popularity = r.path("popularity").asDouble(0);
            return c;
        }
    }

    private void loadProviders(Cand c, String region) {
        try {
            JsonNode root = tmdb("/movie/" + c.id + "/watch/providers", PROVIDERS_TTL);
            JsonNode here = root.path("results").path(region);
            List<ProviderDto> list = new ArrayList<>();
            for (JsonNode p : here.path("flatrate")) {
                int id = p.path("provider_id").asInt(0);
                if (id > 0) list.add(new ProviderDto(id, p.path("provider_name").asText(""), logo(p.path("logo_path").asText(""))));
            }
            c.providers = list;
            String link = here.path("link").asText("");
            c.watchUrl = link.startsWith("https://") ? link
                    : "https://www.themoviedb.org/movie/" + c.id + "/watch?locale=" + region;
        } catch (Exception e) {
            c.providers = List.of();
        }
    }

    private PickDto pick(Cand c, String reason, Taste taste, Map<Integer, String> genreNames) {
        String overview = c.overview == null ? "" : c.overview;
        if (overview.length() > 400) overview = overview.substring(0, 397).replaceAll("\\s+\\S*$", "") + "...";
        return new PickDto(c.id, c.title,
                c.original != null && !c.original.equals(c.title) ? c.original : null,
                c.year, c.lang, c.lang == null ? null : CountryMetadata.languageName(c.lang),
                c.genres.stream().map(genreNames::get).filter(Objects::nonNull).limit(3).toList(),
                overview,
                c.posterPath == null || c.posterPath.isBlank() ? null : "https://image.tmdb.org/t/p/w342" + c.posterPath,
                c.votes > 0 ? Math.round(c.vote * 10) / 10.0 : null,
                c.votes,
                c.providers.stream().limit(4).toList(),
                c.watchUrl,
                reason,
                taste.onWatchlist(c));
    }

    private Map<Integer, String> genreNames() {
        Map<Integer, String> map = new HashMap<>();
        try {
            for (JsonNode g : tmdb("/genre/movie/list?language=en", DETAILS_TTL).path("genres")) {
                map.put(g.path("id").asInt(), g.path("name").asText(""));
            }
        } catch (Exception e) {
            log.debug("TMDB genres unavailable: {}", e.getMessage());
        }
        return map;
    }

    private static String providerNames(List<Cand> available, Set<Integer> wanted) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (Cand c : available) {
            for (ProviderDto p : c.providers) {
                if (wanted.isEmpty() || wanted.contains(p.id())) names.add(p.name());
            }
        }
        return names.isEmpty() ? "any" : String.join(", ", names.stream().limit(8).toList());
    }

    boolean hasTmdb() {
        return posterResolver.hasTmdbKey();
    }

    JsonNode tmdb(String pathAndQuery, Duration ttl) {
        JsonNode cached = tmdbCache.get(pathAndQuery);
        if (cached != null) return cached;
        AppSettings s = settingsRepository.findById(1L).orElseThrow(() -> new IllegalStateException("no settings"));
        String bearer = s.getTmdbBearerToken() == null ? "" : s.getTmdbBearerToken().trim();
        String apiKey = s.getTmdbApiKey() == null ? "" : s.getTmdbApiKey().trim();
        if (bearer.isEmpty() && apiKey.isEmpty()) throw new IllegalStateException("no TMDB key");
        String url = tmdbBaseUrl + pathAndQuery
                + (bearer.isEmpty() ? (pathAndQuery.contains("?") ? "&" : "?") + "api_key=" + enc(apiKey) : "");
        RestClient.RequestHeadersSpec<?> req = http.get().uri(URI.create(url)).accept(MediaType.APPLICATION_JSON);
        if (!bearer.isEmpty()) req = req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        JsonNode body = req.retrieve().body(JsonNode.class);
        if (body == null) throw new IllegalStateException("empty TMDB answer");
        tmdbCache.put(pathAndQuery, body, ttl);
        return body;
    }

    // --- small helpers -----------------------------------------------------------------------------------------

    /** A tiny time-limited cache. */
    static final class TtlCache<K, V> {
        private record Entry<V>(V value, Instant expires) {}

        private final Map<K, Entry<V>> map = new ConcurrentHashMap<>();
        private final int max;

        TtlCache(int max) {
            this.max = max;
        }

        V get(K key) {
            Entry<V> e = map.get(key);
            if (e == null) return null;
            if (e.expires().isBefore(Instant.now())) {
                map.remove(key);
                return null;
            }
            return e.value();
        }

        void put(K key, V value, Duration ttl) {
            if (map.size() >= max) {
                Instant now = Instant.now();
                map.values().removeIf(e -> e.expires().isBefore(now));
                if (map.size() >= max) map.clear();
            }
            map.put(key, new Entry<>(value, Instant.now().plus(ttl)));
        }
    }

    static String normRegion(String raw) {
        String r = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        return r.matches("[A-Z]{2}") ? r : "US";
    }

    static String logo(String path) {
        return path == null || path.isBlank() || !path.startsWith("/") ? null : "https://image.tmdb.org/t/p/w92" + path;
    }

    private static String stars(int halfStars) {
        int full = halfStars / 2;
        return "★".repeat(full) + (halfStars % 2 == 1 ? "½" : "");
    }

    private static String compact(int n) {
        if (n >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0).replace(".0M", "M");
        if (n >= 1_000) return String.format(Locale.ROOT, "%.1fK", n / 1_000.0).replace(".0K", "K");
        return String.valueOf(n);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static <K> void normalize(Map<K, Double> m) {
        double maxPos = m.values().stream().filter(v -> v > 0).max(Double::compare).orElse(0.0);
        double maxNeg = m.values().stream().filter(v -> v < 0).map(Math::abs).max(Double::compare).orElse(0.0);
        m.replaceAll((k, v) -> v > 0 ? (maxPos > 0 ? v / maxPos : 0) : (maxNeg > 0 ? v / maxNeg : 0));
    }

    static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
