package com.dailyciney.service.streaming;

import com.dailyciney.dto.GlobalStatsDto;
import com.dailyciney.dto.StreamingDtos.CatalogDto;
import com.dailyciney.dto.StreamingDtos.CatalogItemDto;
import com.dailyciney.dto.StreamingDtos.LanguageDto;
import com.dailyciney.dto.StreamingDtos.LeavingDto;
import com.dailyciney.dto.StreamingDtos.LeavingItemDto;
import com.dailyciney.dto.StreamingDtos.LeavingServiceDto;
import com.dailyciney.dto.StreamingDtos.OnStreamingDto;
import com.dailyciney.dto.StreamingDtos.OnStreamingItemDto;
import com.dailyciney.dto.StreamingDtos.PlatformDto;
import com.dailyciney.dto.StreamingDtos.ProviderDto;
import com.dailyciney.dto.StreamingDtos.RatingsDto;
import com.dailyciney.dto.StreamingDtos.TitleRatingsDto;
import com.dailyciney.model.Movie;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.service.CountryMetadata;
import com.dailyciney.service.ImdbRatingsIndex;
import com.dailyciney.service.MovieQueryService;
import com.dailyciney.service.TitleRatingsService;
import com.dailyciney.service.streaming.StreamingAvailabilityClient.Answer;
import com.dailyciney.service.streaming.StreamingAvailabilityClient.Problem;
import com.dailyciney.service.streaming.StreamingAvailabilityClient.SaException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Everything on streaming in a region, films and series, from TMDB (whose watch data comes from JustWatch), with
 * IMDb and Rotten Tomatoes ratings; direct links to a title on a service; and what's leaving services soon.
 *
 * <p>Direct links and "leaving soon" need a Streaming Availability key. Without one, a platform link opens the
 * service's own search for the title where its address is known, otherwise TMDB's where-to-watch page.
 */
@Service
public class StreamingCatalogService {

    private static final Logger log = LoggerFactory.getLogger(StreamingCatalogService.class);

    private static final Duration DISCOVER_TTL = Duration.ofHours(3);
    private static final Duration PROVIDERS_TTL = Duration.ofHours(24);
    private static final Duration IDS_TTL = Duration.ofDays(7);
    private static final Duration PAGE_TTL = Duration.ofMinutes(30);
    private static final Duration SHOW_TTL = Duration.ofDays(3);
    private static final Duration LEAVING_TTL = Duration.ofHours(12);
    static final int LEAVING_DAYS = 60;
    private static final int LEAVING_PAGES = 8;
    private static final List<String> ACCESS = List.of("flatrate", "free", "ads");

    private final StreamingService streaming;
    private final StreamingAvailabilityClient sa;
    private final TitleRatingsService titleRatings;
    private final MovieRepository movieRepository;
    private final MovieQueryService movieQueryService;
    private final ObjectMapper mapper;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private final StreamingService.TtlCache<String, CatalogDto> pages = new StreamingService.TtlCache<>(300);
    private final Object leavingLock = new Object();

    public StreamingCatalogService(StreamingService streaming,
                                   StreamingAvailabilityClient sa,
                                   TitleRatingsService titleRatings,
                                   MovieRepository movieRepository,
                                   MovieQueryService movieQueryService,
                                   ObjectMapper mapper) {
        this.streaming = streaming;
        this.sa = sa;
        this.titleRatings = titleRatings;
        this.movieRepository = movieRepository;
        this.movieQueryService = movieQueryService;
        this.mapper = mapper;
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }

    // --- Everything on streaming -------------------------------------------------------------------------------

    /**
     * One page of the films and/or series on streaming in a region.
     *
     * @param kindRaw     movie, tv or all
     * @param providerIds TMDB service ids to limit to (empty = every service in the region)
     * @param langRaw     original language (ISO 639-1) or blank
     * @param sortRaw     popular, rating or newest
     */
    public CatalogDto catalog(String regionRaw, String kindRaw, List<Integer> providerIds, String langRaw,
                              String sortRaw, int pageRaw) {
        String region = StreamingService.normRegion(regionRaw);
        String regionName = CountryMetadata.countryName(region);
        String kind = "movie".equals(kindRaw) || "tv".equals(kindRaw) ? kindRaw : "all";
        String sort = "rating".equals(sortRaw) || "newest".equals(sortRaw) ? sortRaw : "popular";
        String lang = langRaw != null && langRaw.strip().matches("[a-z]{2}") ? langRaw.strip() : null;
        int page = Math.max(1, Math.min(500, pageRaw));
        List<Integer> providers = providerIds == null ? List.of()
                : providerIds.stream().filter(Objects::nonNull).filter(p -> p > 0).distinct().sorted().limit(30).toList();
        List<LanguageDto> languages = languages(region);
        boolean direct = sa.configured();
        if (!streaming.hasTmdb()) {
            return new CatalogDto("NEEDS_TMDB_KEY", null, region, regionName, kind, sort, lang, providers, page, 0, 0,
                    List.of(), languages, direct, Instant.now());
        }
        String cacheKey = String.join("|", region, kind, sort, String.valueOf(lang), providers.toString(), String.valueOf(page));
        CatalogDto cached = pages.get(cacheKey);
        if (cached != null) return withDirect(cached, direct);

        try {
            List<String> kinds = kind.equals("all") ? List.of("movie", "tv") : List.of(kind);
            Map<String, Future<JsonNode>> lists = new LinkedHashMap<>();
            for (String k : kinds) {
                String q = discoverQuery(k, region, providers, lang, sort, page);
                lists.put(k, pool.submit(() -> streaming.tmdb(q, DISCOVER_TTL)));
            }
            List<Row> rows = new ArrayList<>();
            int totalPages = 0;
            long totalResults = 0;
            int failures = 0;
            for (Map.Entry<String, Future<JsonNode>> e : lists.entrySet()) {
                JsonNode root;
                try {
                    root = e.getValue().get(30, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    failures++;
                    log.debug("TMDB {} list failed: {}", e.getKey(), ex.getMessage());
                    continue;
                }
                totalPages = Math.max(totalPages, Math.min(500, root.path("total_pages").asInt(0)));
                totalResults += root.path("total_results").asLong(0);
                for (JsonNode r : root.path("results")) {
                    if (r.path("id").asLong(0) > 0) rows.add(new Row(e.getKey(), r));
                }
            }
            if (failures == lists.size()) throw new IllegalStateException("TMDB unreachable");
            rows.sort(order(sort));

            List<Future<CatalogItemDto>> jobs = rows.stream().map(r -> pool.submit(() -> item(r, region))).toList();
            List<CatalogItemDto> items = new ArrayList<>();
            for (Future<CatalogItemDto> job : jobs) {
                try {
                    CatalogItemDto item = job.get(30, TimeUnit.SECONDS);
                    if (item != null) items.add(item);
                } catch (Exception ex) {
                    job.cancel(true);
                }
            }
            items = withRatingsAndFilms(items);
            CatalogDto dto = new CatalogDto("OK", null, region, regionName, kind, sort, lang, providers, page,
                    totalPages, totalResults, items, languages, direct, Instant.now());
            pages.put(cacheKey, dto, PAGE_TTL);
            return dto;
        } catch (Exception e) {
            log.warn("Streaming catalogue failed for {}: {}", region, e.getMessage());
            return new CatalogDto("UNAVAILABLE", "Couldn't reach TMDB for the streaming catalogue. Try again in a moment.",
                    region, regionName, kind, sort, lang, providers, page, 0, 0, List.of(), languages, direct, Instant.now());
        }
    }

    private record Row(String kind, JsonNode r) {
        double popularity() { return r.path("popularity").asDouble(0); }
        double vote() { return r.path("vote_average").asDouble(0); }
        String date() { return r.path(kind.equals("movie") ? "release_date" : "first_air_date").asText(""); }
    }

    private static Comparator<Row> order(String sort) {
        return switch (sort) {
            case "rating" -> Comparator.comparingDouble(Row::vote).reversed();
            case "newest" -> Comparator.comparing(Row::date).reversed();
            default -> Comparator.comparingDouble(Row::popularity).reversed();
        };
    }

    private static String discoverQuery(String kind, String region, List<Integer> providers, String lang, String sort, int page) {
        StringBuilder q = new StringBuilder("/discover/").append(kind)
                .append("?include_adult=false&language=en-US&watch_region=").append(region)
                .append("&with_watch_monetization_types=flatrate%7Cfree%7Cads");
        if (!providers.isEmpty()) {
            q.append("&with_watch_providers=").append(providers.stream().map(String::valueOf).collect(Collectors.joining("%7C")));
        }
        if (lang != null) q.append("&with_original_language=").append(lang);
        boolean movie = kind.equals("movie");
        switch (sort) {
            case "rating" -> q.append("&sort_by=vote_average.desc&vote_count.gte=")
                    .append(lang == null ? (movie ? 250 : 120) : (movie ? 40 : 20));
            case "newest" -> q.append(movie ? "&sort_by=primary_release_date.desc&primary_release_date.lte="
                            : "&sort_by=first_air_date.desc&first_air_date.lte=")
                    .append(LocalDate.now()).append("&vote_count.gte=1");
            default -> q.append("&sort_by=popularity.desc");
        }
        return q.append("&page=").append(page).toString();
    }

    private CatalogItemDto item(Row row, String region) {
        JsonNode r = row.r();
        String kind = row.kind();
        boolean movie = kind.equals("movie");
        long id = r.path("id").asLong();
        String title = r.path(movie ? "title" : "name").asText("").strip();
        String original = r.path(movie ? "original_title" : "original_name").asText("").strip();
        if (title.isEmpty()) title = original.isEmpty() ? "Untitled" : original;
        String date = row.date();
        Integer year = date.length() >= 4 && date.substring(0, 4).matches("\\d{4}") ? Integer.valueOf(date.substring(0, 4)) : null;
        String lang = r.path("original_language").asText("");
        String poster = r.path("poster_path").asText("");
        String overview = r.path("overview").asText("");
        if (overview.length() > 300) overview = overview.substring(0, 297).replaceAll("\\s+\\S*$", "") + "...";
        int votes = r.path("vote_count").asInt(0);

        List<PlatformDto> platforms = List.of();
        String watchUrl = "https://www.themoviedb.org/" + kind + "/" + id + "/watch?locale=" + region;
        try {
            JsonNode here = streaming.tmdb("/" + kind + "/" + id + "/watch/providers", PROVIDERS_TTL).path("results").path(region);
            platforms = platforms(here, region);
            String link = here.path("link").asText("");
            if (link.startsWith("https://")) watchUrl = link;
        } catch (Exception e) {
            log.debug("Watch providers unavailable for {}/{}: {}", kind, id, e.getMessage());
        }
        String imdbId = imdbIdFor(kind, id);
        return new CatalogItemDto(kind, id, title, !original.isEmpty() && !original.equals(title) ? original : null,
                year, lang.isBlank() ? null : CountryMetadata.languageName(lang), overview,
                poster.startsWith("/") ? "https://image.tmdb.org/t/p/w342" + poster : null,
                votes > 0 ? Math.round(r.path("vote_average").asDouble(0) * 10) / 10.0 : null,
                imdbId, null, null, null, imdbId != null, platforms, watchUrl, null);
    }

    /** Which of these films are on a streaming service in the region (rent and buy don't count). Up to 60 TMDB ids. */
    public OnStreamingDto onStreaming(String regionRaw, List<Long> ids) {
        String region = StreamingService.normRegion(regionRaw);
        if (!streaming.hasTmdb()) return new OnStreamingDto("NEEDS_TMDB_KEY", region, List.of());
        List<Future<OnStreamingItemDto>> jobs = ids.stream().distinct().limit(60).map(id -> pool.submit(() -> {
            JsonNode here = streaming.tmdb("/movie/" + id + "/watch/providers", PROVIDERS_TTL).path("results").path(region);
            String link = here.path("link").asText("");
            return new OnStreamingItemDto(id, platforms(here, region), link.startsWith("https://") ? link
                    : "https://www.themoviedb.org/movie/" + id + "/watch?locale=" + region);
        })).toList();
        List<OnStreamingItemDto> items = new ArrayList<>();
        for (Future<OnStreamingItemDto> job : jobs) {
            try {
                items.add(job.get(20, TimeUnit.SECONDS));
            } catch (Exception e) {
                job.cancel(true);
            }
        }
        return new OnStreamingDto("OK", region, items);
    }

    /** The services that stream it in the region (subscription, free or with ads), most prominent first. */
    private static List<PlatformDto> platforms(JsonNode here, String region) {
        Map<Integer, PlatformDto> out = new LinkedHashMap<>();
        Map<Integer, Integer> priority = new HashMap<>();
        for (String access : ACCESS) {
            for (JsonNode p : here.path(access)) {
                int pid = p.path("provider_id").asInt(0);
                if (pid <= 0 || StreamingService.STORE_ONLY.contains(pid) || out.containsKey(pid)) continue;
                String name = p.path("provider_name").asText("").strip();
                if (name.isEmpty()) continue;
                out.put(pid, new PlatformDto(pid, name, StreamingService.logo(p.path("logo_path").asText("")),
                        access.equals("flatrate") ? "subscription" : access));
                priority.put(pid, p.path("display_priority").asInt(999));
            }
        }
        return out.values().stream().sorted(Comparator.comparingInt(p -> priority.get(p.id()))).toList();
    }

    private String imdbIdFor(String kind, long id) {
        try {
            String imdb = streaming.tmdb("/" + kind + "/" + id + "/external_ids", IDS_TTL).path("imdb_id").asText("");
            return imdb.matches("tt\\d{5,10}") ? imdb : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Adds IMDb ratings, the Rotten Tomatoes scores already known, and links to DailyCiney film pages. */
    private List<CatalogItemDto> withRatingsAndFilms(List<CatalogItemDto> items) {
        List<String> imdbIds = items.stream().map(CatalogItemDto::imdbId).filter(Objects::nonNull).toList();
        Map<String, Integer> rt = titleRatings.knownRt(imdbIds);
        Set<String> needRt = titleRatings.needingLookup(imdbIds);
        boolean imdbLoading = titleRatings.imdbLoading();
        Map<Long, Long> films = new HashMap<>();
        List<Long> movieIds = items.stream().filter(i -> i.kind().equals("movie")).map(CatalogItemDto::tmdbId).toList();
        if (!movieIds.isEmpty()) {
            for (Movie m : movieRepository.findByTmdbIdIn(movieIds)) films.put(m.getTmdbId(), m.getId());
        }
        List<CatalogItemDto> out = new ArrayList<>(items.size());
        for (CatalogItemDto i : items) {
            ImdbRatingsIndex.Rating ir = titleRatings.imdb(i.imdbId());
            boolean pending = i.imdbId() != null && (needRt.contains(i.imdbId()) || (ir == null && imdbLoading));
            out.add(new CatalogItemDto(i.kind(), i.tmdbId(), i.title(), i.originalTitle(), i.year(), i.languageName(),
                    i.overview(), i.posterUrl(), i.tmdbRating(), i.imdbId(), ir == null ? null : ir.rating(),
                    ir == null ? null : ir.votes(), i.imdbId() == null ? null : rt.get(i.imdbId()), pending,
                    i.platforms(), i.watchUrl(), i.kind().equals("movie") ? films.get(i.tmdbId()) : null));
        }
        return out;
    }

    private static CatalogDto withDirect(CatalogDto c, boolean direct) {
        if (c.directLinks() == direct) return c;
        return new CatalogDto(c.status(), c.message(), c.region(), c.regionName(), c.kind(), c.sort(), c.language(),
                c.platforms(), c.page(), c.totalPages(), c.totalResults(), c.items(), c.languages(), direct, c.generatedAt());
    }

    /** Languages for the filter: the region's own film languages first, then widely streamed ones. */
    private List<LanguageDto> languages(String region) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        try {
            for (GlobalStatsDto.LanguageOptionDto l : movieQueryService.languagesForCountry(region)) {
                if (l.code() != null && l.code().matches("[a-z]{2}") && out.size() < 10) {
                    out.putIfAbsent(l.code(), CountryMetadata.languageName(l.code()));
                }
            }
        } catch (Exception e) {
            log.debug("Region languages unavailable: {}", e.getMessage());
        }
        for (String code : List.of("en", "hi", "ko", "ja", "es", "fr", "ta", "te", "ml")) {
            out.putIfAbsent(code, CountryMetadata.languageName(code));
        }
        return out.entrySet().stream().map(e -> new LanguageDto(e.getKey(), e.getValue())).toList();
    }

    // --- Ratings for any title ---------------------------------------------------------------------------------

    /**
     * IMDb and Rotten Tomatoes ratings for titles by reference: "movie:550", "tv:1396" (TMDB ids) or an IMDb id.
     * Rotten Tomatoes scores not known yet are looked up first, so this can take a second or two.
     */
    public RatingsDto ratings(List<String> refsRaw) {
        List<String> refs = refsRaw == null ? List.of()
                : refsRaw.stream().map(String::strip).filter(r -> r.matches("(movie|tv):\\d{1,9}|tt\\d{5,10}"))
                .distinct().limit(80).toList();
        Map<String, Future<String>> idJobs = new LinkedHashMap<>();
        for (String ref : refs) {
            if (ref.startsWith("tt")) continue;
            if (!streaming.hasTmdb()) break;
            String[] parts = ref.split(":");
            idJobs.put(ref, pool.submit(() -> imdbIdFor(parts[0], Long.parseLong(parts[1]))));
        }
        Map<String, String> imdbByRef = new LinkedHashMap<>();
        for (String ref : refs) {
            if (ref.startsWith("tt")) {
                imdbByRef.put(ref, ref);
                continue;
            }
            Future<String> job = idJobs.get(ref);
            if (job == null) continue;
            try {
                String imdb = job.get(20, TimeUnit.SECONDS);
                if (imdb != null) imdbByRef.put(ref, imdb);
            } catch (Exception e) {
                job.cancel(true);
            }
        }
        Map<String, TitleRatingsService.Ratings> found = titleRatings.ratings(imdbByRef.values(), true);
        List<TitleRatingsDto> items = new ArrayList<>();
        for (Map.Entry<String, String> e : imdbByRef.entrySet()) {
            TitleRatingsService.Ratings r = found.get(e.getValue());
            if (r == null) continue;
            items.add(new TitleRatingsDto(e.getKey(), e.getValue(), r.imdb(), r.imdbVotes(), r.rt()));
        }
        return new RatingsDto(titleRatings.imdbLoading(), items);
    }

    // --- Opening a title on a service ---------------------------------------------------------------------------

    /** Where to send someone who wants to watch a title on a service; how is direct, search or watch-page. */
    public record OpenLink(String url, String how) {}

    public OpenLink open(String kindRaw, long tmdbId, int providerId, String regionRaw, String titleRaw) {
        String kind = "tv".equals(kindRaw) ? "tv" : "movie";
        String region = StreamingService.normRegion(regionRaw);
        String cc = region.toLowerCase(Locale.ROOT);
        String title = titleRaw == null ? "" : titleRaw.strip();
        if (title.length() > 150) title = title.substring(0, 150);
        String watchUrl = "https://www.themoviedb.org/" + kind + "/" + tmdbId + "/watch?locale=" + region;
        String providerName = null;
        if (streaming.hasTmdb()) {
            try {
                JsonNode here = streaming.tmdb("/" + kind + "/" + tmdbId + "/watch/providers", PROVIDERS_TTL)
                        .path("results").path(region);
                String link = here.path("link").asText("");
                if (link.startsWith("https://")) watchUrl = link;
                for (String access : List.of("flatrate", "free", "ads", "rent", "buy")) {
                    for (JsonNode p : here.path(access)) {
                        if (p.path("provider_id").asInt() == providerId) providerName = p.path("provider_name").asText(null);
                    }
                    if (providerName != null) break;
                }
                if (providerName == null) {
                    providerName = streaming.providers(region).providers().stream().filter(p -> p.id() == providerId)
                            .map(ProviderDto::name).findFirst().orElse(null);
                }
            } catch (Exception e) {
                log.debug("Couldn't read services for {}/{}: {}", kind, tmdbId, e.getMessage());
            }
        }
        String serviceId = providerName == null ? null : serviceId(providerName);
        if (providerName != null && sa.configured()) {
            try {
                Answer a = sa.get("sa:show:" + kind + "/" + tmdbId + ":" + cc,
                        "/shows/" + kind + "%2F" + tmdbId + "?country=" + cc + "&series_granularity=show&output_language=en",
                        SHOW_TTL);
                String link = pickLink(a.body().path("streamingOptions").path(cc), serviceId, providerName);
                if (link != null) return new OpenLink(link, "direct");
            } catch (SaException e) {
                log.debug("No direct link for {}/{}: {}", kind, tmdbId, e.getMessage());
            }
        }
        String search = searchUrl(serviceId, title, cc);
        if (search != null) return new OpenLink(search, "search");
        return new OpenLink(watchUrl, "watch-page");
    }

    /** The best matching link among a show's streaming options in one country. */
    static String pickLink(JsonNode options, String serviceId, String providerName) {
        String wantName = StreamingService.norm(providerName);
        String best = null;
        int bestRank = Integer.MAX_VALUE;
        for (JsonNode o : options) {
            String sid = o.path("service").path("id").asText("");
            String sname = StreamingService.norm(o.path("service").path("name").asText(""));
            String addon = o.path("addon").path("id").asText("") + " " + StreamingService.norm(o.path("addon").path("name").asText(""));
            boolean match = sid.equals(serviceId) || (!sname.isEmpty() && sname.equals(wantName))
                    || (serviceId != null && serviceId.length() >= 3 && addon.contains(serviceId));
            if (!match) continue;
            String link = o.path("link").asText("");
            if (!link.startsWith("https://")) continue;
            int rank = switch (o.path("type").asText("")) {
                case "subscription" -> 0;
                case "free" -> 1;
                case "addon" -> 2;
                case "rent" -> 3;
                default -> 4;
            };
            if (rank < bestRank) {
                bestRank = rank;
                best = link;
            }
        }
        return best;
    }

    /** The service's own search for a title, for the services whose search address is known. */
    static String searchUrl(String serviceId, String title, String cc) {
        if (serviceId == null || title == null || title.isBlank()) return null;
        String q = StreamingService.enc(title);
        return switch (serviceId) {
            case "netflix" -> "https://www.netflix.com/search?q=" + q;
            case "prime" -> "https://www.primevideo.com/search/ref=atv_nb_sug?ie=UTF8&phrase=" + q;
            case "apple" -> "https://tv.apple.com/" + cc + "/search?term=" + q;
            case "youtube" -> "https://www.youtube.com/results?search_query=" + q;
            case "crunchyroll" -> "https://www.crunchyroll.com/search?q=" + q;
            default -> null;
        };
    }

    /** Streaming Availability's id for a service, from its name on TMDB ("Amazon Prime Video" -> prime). */
    static String serviceId(String tmdbName) {
        String n = StreamingService.norm(tmdbName);
        if (n.isEmpty()) return null;
        if (n.startsWith("netflix")) return "netflix";
        if (n.contains("primevideo") || n.equals("amazonprime")) return "prime";
        if (n.contains("hotstar")) return "hotstar";
        if (n.startsWith("zee5")) return "zee5";
        if (n.startsWith("sonyliv")) return "sonyliv";
        if (n.startsWith("appletv")) return "apple";
        if (n.startsWith("mubi")) return "mubi";
        if (n.startsWith("curiositystream")) return "curiosity";
        if (n.startsWith("crunchyroll")) return "crunchyroll";
        if (n.startsWith("disneyplus") || n.equals("disney")) return "disney";
        if (n.equals("max") || n.startsWith("hbomax") || n.equals("hbo")) return "hbo";
        if (n.startsWith("hulu")) return "hulu";
        if (n.startsWith("paramount")) return "paramount";
        if (n.startsWith("peacock")) return "peacock";
        if (n.startsWith("starz")) return "starz";
        if (n.startsWith("mgm")) return "mgm";
        if (n.startsWith("britbox")) return "britbox";
        if (n.startsWith("tubi")) return "tubi";
        if (n.startsWith("plutotv")) return "pluto";
        if (n.startsWith("youtube")) return "youtube";
        return n;
    }

    // --- Leaving soon ------------------------------------------------------------------------------------------

    /** What's leaving streaming services in a region over the next two months (needs a Streaming Availability key). */
    public LeavingDto leaving(String regionRaw) {
        String region = StreamingService.normRegion(regionRaw);
        String regionName = CountryMetadata.countryName(region);
        String cc = region.toLowerCase(Locale.ROOT);
        if (!sa.configured()) {
            return new LeavingDto("NEEDS_KEY", null, region, regionName, LEAVING_DAYS, List.of(), List.of(), null, false);
        }
        String cacheKey = "sa:leaving:" + cc;
        Answer saved = sa.saved(cacheKey);
        JsonNode data;
        Instant updatedAt;
        boolean stale = false;
        String message = null;
        if (saved != null && saved.fetchedAt().isAfter(Instant.now().minus(LEAVING_TTL))) {
            data = saved.body();
            updatedAt = saved.fetchedAt();
        } else {
            synchronized (leavingLock) {
                Answer again = sa.saved(cacheKey);
                if (again != null && again.fetchedAt().isAfter(Instant.now().minus(LEAVING_TTL))) {
                    data = again.body();
                    updatedAt = again.fetchedAt();
                } else {
                    try {
                        data = fetchLeaving(cc);
                        sa.put(cacheKey, data);
                        updatedAt = Instant.now();
                    } catch (SaException e) {
                        if (saved == null) {
                            String status = switch (e.problem()) {
                                case BAD_KEY -> "BAD_KEY";
                                case LIMIT -> "LIMIT";
                                default -> "UNAVAILABLE";
                            };
                            return new LeavingDto(status, e.getMessage(), region, regionName, LEAVING_DAYS, List.of(),
                                    List.of(), null, false);
                        }
                        data = saved.body();
                        updatedAt = saved.fetchedAt();
                        stale = true;
                        message = e.getMessage();
                    }
                }
            }
        }
        return buildLeaving(data, region, regionName, updatedAt, stale, message);
    }

    /** Pages through Streaming Availability's "expiring" changes and keeps a compact copy of each. */
    private JsonNode fetchLeaving(String cc) {
        long now = Instant.now().getEpochSecond();
        long until = now + Duration.ofDays(LEAVING_DAYS).toSeconds();
        String base = "/changes?change_type=expiring&item_type=show&country=" + cc + "&order_direction=asc&output_language=en";
        boolean withRange = true;
        String cursor = null;
        ArrayNode items = mapper.createArrayNode();
        boolean complete = false;
        int page = 0;
        while (page < LEAVING_PAGES) {
            String q = base + (withRange ? "&from=" + now + "&to=" + until : "")
                    + (cursor == null ? "" : "&cursor=" + StreamingService.enc(cursor));
            JsonNode root;
            try {
                root = sa.fetch(q);
            } catch (SaException e) {
                if (page == 0 && withRange && e.problem() == Problem.REJECTED) {
                    withRange = false; // fall back to the service's default window (about a month)
                    continue;
                }
                if (page == 0) throw e;
                break;
            }
            page++;
            JsonNode shows = root.path("shows");
            for (JsonNode c : root.path("changes")) {
                JsonNode show = shows.path(c.path("showId").asText(""));
                if (show.isMissingNode() || show.isNull()) continue;
                items.add(compact(c, show));
            }
            String next = root.path("nextCursor").asText("");
            if (!root.path("hasMore").asBoolean(false) || next.isBlank()) {
                complete = true;
                break;
            }
            cursor = next;
        }
        ObjectNode out = mapper.createObjectNode();
        out.set("items", items);
        out.put("complete", complete);
        out.put("days", withRange ? LEAVING_DAYS : 31);
        return out;
    }

    private ObjectNode compact(JsonNode c, JsonNode show) {
        ObjectNode o = mapper.createObjectNode();
        o.put("showId", c.path("showId").asText(""));
        o.put("showType", show.path("showType").asText(c.path("showType").asText("movie")));
        o.put("title", show.path("title").asText(""));
        o.put("imdbId", show.path("imdbId").asText(""));
        o.put("tmdbId", show.path("tmdbId").asText(""));
        int year = show.path("releaseYear").asInt(show.path("firstAirYear").asInt(0));
        if (year > 0) o.put("year", year);
        JsonNode vp = show.path("imageSet").path("verticalPoster");
        String poster = firstText(vp, "w360", "w480", "w240", "w600");
        if (poster != null) o.put("poster", poster);
        if (show.has("rating")) o.put("rating", show.path("rating").asInt());
        ArrayNode genres = o.putArray("genres");
        for (JsonNode g : show.path("genres")) {
            String name = g.path("name").asText("");
            if (!name.isBlank() && genres.size() < 3) genres.add(name);
        }
        JsonNode service = c.path("service");
        o.put("serviceId", service.path("id").asText(""));
        o.put("serviceName", service.path("name").asText(""));
        String logo = firstText(service.path("imageSet"), "darkThemeImage", "whiteImage", "lightThemeImage");
        if (logo != null) o.put("serviceLogo", logo);
        String type = c.path("streamingOptionType").asText(service.path("streamingOptionType").asText(""));
        o.put("type", type);
        String addonName = c.path("addon").path("name").asText(service.path("addon").path("name").asText(""));
        if (!addonName.isBlank()) o.put("addon", addonName);
        if (c.hasNonNull("timestamp")) o.put("timestamp", c.path("timestamp").asLong());
        String link = c.path("link").asText("");
        if (link.startsWith("https://")) o.put("link", link);
        return o;
    }

    private LeavingDto buildLeaving(JsonNode data, String region, String regionName, Instant updatedAt, boolean stale,
                                    String message) {
        long now = Instant.now().getEpochSecond();
        // Match each Streaming Availability service to the region's TMDB service, so "yours" can be marked.
        Map<String, Integer> providerBySa = new HashMap<>();
        Map<String, String> tmdbLogoBySa = new HashMap<>();
        Map<String, Integer> rankBySa = new HashMap<>();
        if (streaming.hasTmdb()) {
            try {
                for (ProviderDto p : streaming.providers(region).providers()) {
                    String sid = serviceId(p.name());
                    if (sid != null && !providerBySa.containsKey(sid)) {
                        rankBySa.put(sid, rankBySa.size());
                        providerBySa.put(sid, p.id());
                        if (p.logoUrl() != null) tmdbLogoBySa.put(sid, p.logoUrl());
                    }
                }
            } catch (Exception e) {
                log.debug("Region services unavailable: {}", e.getMessage());
            }
        }
        List<JsonNode> nodes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode n : data.path("items")) {
            long ts = n.path("timestamp").asLong(0);
            if (ts <= now) continue;
            if (!seen.add(n.path("showId").asText() + "|" + n.path("serviceId").asText() + "|" + n.path("addon").asText(""))) continue;
            nodes.add(n);
        }
        List<String> imdbIds = nodes.stream().map(n -> n.path("imdbId").asText("")).filter(s -> !s.isBlank()).toList();
        Map<String, TitleRatingsService.Ratings> ratings = titleRatings.ratings(imdbIds, true);
        Map<Long, Long> films = new HashMap<>();
        List<Long> movieTmdbIds = nodes.stream().map(n -> tmdbNumber(n.path("tmdbId").asText(""), "movie"))
                .filter(Objects::nonNull).toList();
        if (!movieTmdbIds.isEmpty()) {
            for (Movie m : movieRepository.findByTmdbIdIn(movieTmdbIds)) films.put(m.getTmdbId(), m.getId());
        }

        List<LeavingItemDto> items = new ArrayList<>();
        LinkedHashMap<String, LeavingServiceDto> services = new LinkedHashMap<>();
        for (JsonNode n : nodes) {
            String imdbId = n.path("imdbId").asText("");
            TitleRatingsService.Ratings r = ratings.get(imdbId);
            Double imdb = r == null ? null : r.imdb();
            Integer imdbVotes = r == null ? null : r.imdbVotes();
            Integer rt = r == null ? null : r.rt();
            Integer saRating = n.has("rating") ? n.path("rating").asInt() : null;
            boolean good = (imdb != null && imdb >= 7.0 && imdbVotes != null && imdbVotes >= 1000)
                    || (rt != null && rt >= 75)
                    || (imdb == null && rt == null && saRating != null && saRating >= 72);
            String tmdbRef = n.path("tmdbId").asText("");
            String kind = tmdbRef.startsWith("tv/") || "series".equals(n.path("showType").asText()) ? "tv" : "movie";
            Long tmdbId = tmdbNumber(tmdbRef, kind);
            String sid = n.path("serviceId").asText("");
            Integer providerId = providerBySa.get(sid);
            String logo = tmdbLogoBySa.getOrDefault(sid, n.path("serviceLogo").asText(null));
            List<String> genres = new ArrayList<>();
            n.path("genres").forEach(g -> genres.add(g.asText()));
            items.add(new LeavingItemDto(kind, tmdbId, imdbId.isBlank() ? null : imdbId, n.path("title").asText("Untitled"),
                    n.has("year") ? n.path("year").asInt() : null, n.path("poster").asText(null), genres, sid,
                    n.path("serviceName").asText(sid), logo, providerId, n.path("type").asText(null),
                    n.path("addon").asText(null),
                    Instant.ofEpochSecond(n.path("timestamp").asLong()).atZone(ZoneOffset.UTC).toLocalDate(),
                    n.path("link").asText(null), saRating, imdb, imdbVotes, rt, good,
                    "movie".equals(kind) && tmdbId != null ? films.get(tmdbId) : null));
            services.putIfAbsent(sid, new LeavingServiceDto(sid, n.path("serviceName").asText(sid), logo, providerId));
        }
        items.sort(Comparator.comparing(LeavingItemDto::leavesOn)
                .thenComparing(i -> -(i.imdbRating() == null ? 0 : i.imdbRating())));
        List<LeavingServiceDto> serviceList = new ArrayList<>(services.values());
        // The region's most prominent services first, as in the subscriptions picker.
        serviceList.sort(Comparator.comparingInt(sv -> rankBySa.getOrDefault(sv.id(), Integer.MAX_VALUE)));
        return new LeavingDto("OK", message, region, regionName, data.path("days").asInt(LEAVING_DAYS), items,
                serviceList, updatedAt, stale);
    }

    private static Long tmdbNumber(String ref, String kind) {
        if (ref == null || !ref.startsWith(kind + "/")) return null;
        String num = ref.substring(kind.length() + 1);
        return num.matches("\\d{1,9}") ? Long.valueOf(num) : null;
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String f : fields) {
            String v = node.path(f).asText("");
            if (v.startsWith("https://")) return v;
        }
        return null;
    }
}
