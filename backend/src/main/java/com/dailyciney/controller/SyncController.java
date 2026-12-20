package com.dailyciney.controller;

import com.dailyciney.auth.AdminAccess;
import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.SettingsDto;
import com.dailyciney.dto.UpdateSettingsRequest;
import com.dailyciney.model.AppSettings;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.SyncState;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.repository.SyncStateRepository;
import com.dailyciney.service.RatingsService;
import com.dailyciney.service.TmdbGlobalSyncService;
import com.dailyciney.service.WikidataGlobalSyncService;
import com.dailyciney.service.WikipediaGlobalSyncService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class SyncController {

    private static final org.slf4j.Logger auditLog = org.slf4j.LoggerFactory.getLogger("com.dailyciney.AdminLog");


    private final TmdbGlobalSyncService tmdbSyncService;
    private final WikidataGlobalSyncService wikidataSyncService;
    private final WikipediaGlobalSyncService wikipediaSyncService;
    private final SyncStateRepository syncStateRepository;
    private final AppSettingsRepository appSettingsRepository;
    private final MovieRepository movieRepository;
    private final RatingsService ratingsService;
    private final com.dailyciney.service.LocalDatesService localDatesService;
    private final AdminAccess adminAccess;

    public SyncController(
            TmdbGlobalSyncService tmdbSyncService,
            WikidataGlobalSyncService wikidataSyncService,
            WikipediaGlobalSyncService wikipediaSyncService,
            SyncStateRepository syncStateRepository,
            AppSettingsRepository appSettingsRepository,
            MovieRepository movieRepository,
            RatingsService ratingsService,
            com.dailyciney.service.LocalDatesService localDatesService,
            AdminAccess adminAccess) {
        this.adminAccess = adminAccess;
        this.ratingsService = ratingsService;
        this.localDatesService = localDatesService;
        this.tmdbSyncService = tmdbSyncService;
        this.wikidataSyncService = wikidataSyncService;
        this.wikipediaSyncService = wikipediaSyncService;
        this.syncStateRepository = syncStateRepository;
        this.appSettingsRepository = appSettingsRepository;
        this.movieRepository = movieRepository;
    }

    private boolean anySyncRunning() {
        return tmdbSyncService.isRunning() || wikidataSyncService.isRunning() || wikipediaSyncService.isRunning();
    }

    @GetMapping("/sync/status")
    public SyncState getSyncStatus() {
        return syncStateRepository.findById(1L).orElseGet(SyncState::new);
    }

    @PostMapping("/sync/tmdb")
    public ResponseEntity<Map<String, Object>> triggerTmdbSync(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        AppSettings settings = appSettingsRepository.findById(1L).orElse(null);
        if (!tmdbSyncService.hasCredentials(settings)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "started", false,
                    "message", "TMDB credentials are not configured yet. Add your free TMDB Read Access Token or API Key in Data Sources."
            ));
        }
        if (anySyncRunning()) {
            return ResponseEntity.accepted().body(Map.of(
                    "started", false,
                    "message", "A global sync is already running."
            ));
        }
        tmdbSyncService.syncWorldwideAsync();
        return ResponseEntity.accepted().body(Map.of(
                "started", true,
                "message", "Started worldwide TMDB theatrical sync across all regions and pages."
        ));
    }

    @PostMapping("/sync/wikidata")
    public ResponseEntity<Map<String, Object>> triggerWikidataSync(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        if (anySyncRunning()) {
            return ResponseEntity.accepted().body(Map.of(
                    "started", false,
                    "message", "A global sync is already running."
            ));
        }
        wikidataSyncService.syncWorldwideAsync();
        return ResponseEntity.accepted().body(Map.of(
                "started", true,
                "message", "Started zero-key Wikidata worldwide film release sync."
        ));
    }

    /** Re-reads ratings from IMDb, Wikidata and (with keys) OMDb and TMDB for every film. */
    @PostMapping("/sync/ratings")
    public ResponseEntity<Map<String, Object>> refreshRatings(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        if (ratingsService.isRunning()) {
            return ResponseEntity.accepted().body(Map.of("started", false, "message", "Ratings are already being updated."));
        }
        ratingsService.refreshEverythingAsync(false);
        return ResponseEntity.accepted().body(Map.of("started", true, "message", "Updating ratings for every film."));
    }

    @PostMapping("/sync/wikipedia")
    public ResponseEntity<Map<String, Object>> triggerWikipediaGlobalSync(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        if (anySyncRunning()) {
            return ResponseEntity.accepted().body(Map.of(
                    "started", false,
                    "message", "A global sync is already running."
            ));
        }
        wikipediaSyncService.syncWorldwideAsync();
        return ResponseEntity.accepted().body(Map.of(
                "started", true,
                "message", "Started live global & Indian regional theatrical sync with real poster resolution."
        ));
    }

    @GetMapping("/settings")
    public SettingsDto getSettings(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        AppSettings settings = appSettingsRepository.findById(1L).orElseGet(AppSettings::new);
        return toDto(settings);
    }

    @PutMapping("/settings")
    public SettingsDto updateSettings(@RequestBody UpdateSettingsRequest req, HttpServletRequest request,
                                      @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        auditLog.info("Admin log: Data sources changed by {}", user == null ? "this computer" : "@" + user.getUsername());
        AppSettings settings = appSettingsRepository.findById(1L).orElseGet(() -> {
            AppSettings s = new AppSettings();
            s.setId(1L);
            return s;
        });
        boolean keyAdded = false;
        if (req.tmdbBearerToken() != null) {
            String token = req.tmdbBearerToken().trim();
            keyAdded |= !token.isEmpty() && !token.equals(settings.getTmdbBearerToken());
            settings.setTmdbBearerToken(token);
        }
        if (req.tmdbApiKey() != null) {
            String key = req.tmdbApiKey().trim();
            keyAdded |= !key.isEmpty() && !key.equals(settings.getTmdbApiKey());
            settings.setTmdbApiKey(key);
        }
        boolean omdbKeyAdded = false;
        if (req.omdbApiKey() != null) {
            String key = req.omdbApiKey().trim();
            omdbKeyAdded = !key.isEmpty() && !key.equals(settings.getOmdbApiKey());
            settings.setOmdbApiKey(key);
        }
        if (req.anthropicApiKey() != null) {
            settings.setAnthropicApiKey(req.anthropicApiKey().trim());
        }
        if (req.streamingAvailabilityKey() != null) {
            settings.setStreamingAvailabilityKey(req.streamingAvailabilityKey().trim());
        }
        if (req.autoDailySync() != null) {
            settings.setAutoDailySync(req.autoDailySync());
        }
        if (req.maxPagesPerWindow() != null) {
            settings.setMaxPagesPerWindow(Math.max(1, Math.min(req.maxPagesPerWindow(), 200)));
        }
        AppSettings saved = appSettingsRepository.save(settings);
        if (keyAdded) {
            // A new TMDB key can find posters (and TMDB ratings) the free sources couldn't: look again now instead
            // of in a few days. The poster pass updates ratings when it finishes.
            movieRepository.clearPosterLookups();
            movieRepository.clearRatingsLookups();
            wikipediaSyncService.resolveMissingPostersAsync();
            // ...and other countries' release dates (e.g. India dates for Hollywood films).
            localDatesService.fillAsync();
        } else if (omdbKeyAdded) {
            ratingsService.refreshEverythingAsync(true);
        }
        return toDto(saved);
    }

    private SettingsDto toDto(AppSettings s) {
        return new SettingsDto(
                tmdbSyncService.hasCredentials(s),
                mask(s.getTmdbBearerToken()),
                mask(s.getTmdbApiKey()),
                s.isAutoDailySync(),
                s.getMaxPagesPerWindow(),
                !s.getOmdbApiKey().isBlank(),
                mask(s.getOmdbApiKey()),
                !s.getAnthropicApiKey().isBlank(),
                mask(s.getAnthropicApiKey()),
                !s.getStreamingAvailabilityKey().isBlank(),
                mask(s.getStreamingAvailabilityKey())
        );
    }

    private String mask(String val) {
        if (val == null || val.isBlank()) return "";
        if (val.length() <= 6) return "******";
        return val.substring(0, 3) + "••••" + val.substring(val.length() - 3);
    }
}
