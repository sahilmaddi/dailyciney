package com.dailyciney.controller;

import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.SocialDtos.MeDto;
import com.dailyciney.dto.SocialDtos.StreamingPrefsRequest;
import com.dailyciney.dto.StreamingDtos.CatalogDto;
import com.dailyciney.dto.StreamingDtos.LeavingDto;
import com.dailyciney.dto.StreamingDtos.OnStreamingDto;
import com.dailyciney.dto.StreamingDtos.OttDto;
import com.dailyciney.dto.StreamingDtos.ProvidersDto;
import com.dailyciney.dto.StreamingDtos.RatingsDto;
import com.dailyciney.dto.StreamingDtos.RecommendationsDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.social.MemberService;
import com.dailyciney.service.streaming.StreamingCatalogService;
import com.dailyciney.service.streaming.StreamingService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

/** What's streaming in a region, and recommendations from it. */
@RestController
@RequestMapping("/api")
public class StreamingController {

    private final StreamingService streamingService;
    private final StreamingCatalogService catalogService;
    private final MemberService memberService;

    public StreamingController(StreamingService streamingService, StreamingCatalogService catalogService,
                               MemberService memberService) {
        this.streamingService = streamingService;
        this.catalogService = catalogService;
        this.memberService = memberService;
    }

    /**
     * Everything on streaming in a region (films, series or both), a page at a time.
     * kind: all, movie or tv. sort: popular, rating or newest. providers: TMDB service ids (empty = all).
     */
    @GetMapping("/streaming/catalog")
    public CatalogDto catalog(@RequestParam(defaultValue = "IN") String region,
                              @RequestParam(defaultValue = "all") String kind,
                              @RequestParam(required = false) String providers,
                              @RequestParam(required = false) String lang,
                              @RequestParam(defaultValue = "popular") String sort,
                              @RequestParam(defaultValue = "1") int page) {
        return catalogService.catalog(region, kind, ids(providers), lang, sort, page);
    }

    /** IMDb and Rotten Tomatoes ratings; refs: comma-separated movie:123, tv:456 or IMDb ids (up to 80). */
    @GetMapping("/streaming/ratings")
    public RatingsDto ratings(@RequestParam(defaultValue = "") String refs) {
        return catalogService.ratings(Arrays.stream(refs.split(",")).map(String::strip).filter(r -> !r.isEmpty()).toList());
    }

    /**
     * Sends the browser to a title on a streaming service: straight to the title when a Streaming Availability key is
     * set, otherwise the service's search for it or TMDB's where-to-watch page.
     */
    @GetMapping("/streaming/open")
    public ResponseEntity<Void> open(@RequestParam(defaultValue = "movie") String kind,
                                     @RequestParam long id,
                                     @RequestParam int provider,
                                     @RequestParam(defaultValue = "IN") String region,
                                     @RequestParam(defaultValue = "") String title) {
        StreamingCatalogService.OpenLink link = catalogService.open(kind, id, provider, region, title);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(link.url()))
                .cacheControl(CacheControl.noStore())
                .header("X-DailyCiney-Link", link.how())
                .build();
    }

    /** Which films are on a streaming service in the region. ids: comma-separated TMDB film ids (up to 60). */
    @GetMapping("/streaming/on")
    public OnStreamingDto on(@RequestParam(defaultValue = "IN") String region, @RequestParam(defaultValue = "") String ids) {
        return catalogService.onStreaming(region, Arrays.stream(ids.split(",")).map(String::strip)
                .filter(s -> s.matches("\\d{1,9}")).map(Long::valueOf).limit(60).toList());
    }

    /** What's leaving streaming services in the region soon (needs a Streaming Availability key). */
    @GetMapping("/streaming/leaving")
    public LeavingDto leaving(@RequestParam(defaultValue = "IN") String region) {
        return catalogService.leaving(region);
    }

    private static List<Integer> ids(String providers) {
        return providers == null || providers.isBlank() ? List.of()
                : Arrays.stream(providers.split(",")).map(String::strip).filter(s -> s.matches("\\d{1,9}"))
                        .map(Integer::valueOf).limit(40).toList();
    }

    @GetMapping("/streaming/providers")
    public ProvidersDto providers(@RequestParam(defaultValue = "IN") String region) {
        return streamingService.providers(region);
    }

    /**
     * Films to stream in a region. providers: comma-separated TMDB provider ids (empty = any service).
     * Signed-in members get picks based on their ratings, likes and watchlist.
     */
    @GetMapping("/streaming/recommendations")
    public RecommendationsDto recommendations(@RequestParam(defaultValue = "IN") String region,
                                              @RequestParam(required = false) String providers,
                                              @RequestParam(defaultValue = "false") boolean refresh,
                                              @AuthUser(required = false) AppUser user) {
        List<Integer> ids = providers == null || providers.isBlank() ? List.of()
                : Arrays.stream(providers.split(",")).map(String::strip).filter(s -> s.matches("\\d{1,9}"))
                        .map(Integer::valueOf).limit(40).toList();
        return streamingService.recommend(user, region, ids, refresh);
    }

    /** Films coming to streaming in the region soon, and those that just arrived (needs a TMDB key). */
    @GetMapping("/streaming/coming")
    public OttDto coming(@RequestParam(defaultValue = "IN") String region,
                         @RequestParam(required = false) String providers) {
        List<Integer> ids = providers == null || providers.isBlank() ? List.of()
                : Arrays.stream(providers.split(",")).map(String::strip).filter(s -> s.matches("\\d{1,9}"))
                        .map(Integer::valueOf).limit(40).toList();
        return streamingService.comingToStreaming(region, ids);
    }

    @PutMapping("/me/streaming")
    public MeDto savePrefs(@AuthUser AppUser user, @Valid @RequestBody StreamingPrefsRequest req) {
        return memberService.updateStreamingPrefs(user, req);
    }
}
