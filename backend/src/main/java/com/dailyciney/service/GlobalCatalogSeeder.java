package com.dailyciney.service;

import com.dailyciney.model.AppSettings;
import com.dailyciney.model.SyncState;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.repository.SyncStateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;

/**
 * Boot-time initialisation: settings row, sync-state row, release buckets and the first live sync.
 */
@Component
public class GlobalCatalogSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(GlobalCatalogSeeder.class);
    private static final Duration STALE_AFTER = Duration.ofHours(20);

    private final RatingsService ratingsService;
    private final MovieRepository movieRepository;
    private final SyncStateRepository syncStateRepository;
    private final AppSettingsRepository appSettingsRepository;
    private final WikipediaGlobalSyncService wikipediaGlobalSyncService;
    private final TmdbGlobalSyncService tmdbGlobalSyncService;
    private final StarterCatalog starterCatalog;
    private final PosterResolverService posterResolverService;
    private final ReleaseBucketRefresher bucketRefresher;
    private final SyncStateWriter syncStateWriter;
    private final TransactionTemplate transactionTemplate;

    @Value("${dailyciney.tmdb.api-key:}")
    private String envApiKey;

    @Value("${dailyciney.tmdb.bearer-token:}")
    private String envBearerToken;

    @Value("${dailyciney.sync.boot-live-sync:true}")
    private boolean bootLiveSync;

    public GlobalCatalogSeeder(
            MovieRepository movieRepository,
            SyncStateRepository syncStateRepository,
            AppSettingsRepository appSettingsRepository,
            WikipediaGlobalSyncService wikipediaGlobalSyncService,
            TmdbGlobalSyncService tmdbGlobalSyncService,
            StarterCatalog starterCatalog,
            PosterResolverService posterResolverService,
            ReleaseBucketRefresher bucketRefresher,
            SyncStateWriter syncStateWriter,
            TransactionTemplate transactionTemplate,
            RatingsService ratingsService) {
        this.ratingsService = ratingsService;
        this.movieRepository = movieRepository;
        this.syncStateRepository = syncStateRepository;
        this.appSettingsRepository = appSettingsRepository;
        this.wikipediaGlobalSyncService = wikipediaGlobalSyncService;
        this.tmdbGlobalSyncService = tmdbGlobalSyncService;
        this.starterCatalog = starterCatalog;
        this.posterResolverService = posterResolverService;
        this.bucketRefresher = bucketRefresher;
        this.syncStateWriter = syncStateWriter;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public void run(String... args) {
        transactionTemplate.executeWithoutResult(status -> initSettingsAndSyncState());
        syncStateWriter.resetInterruptedRun();

        if (!bootLiveSync) {
            // Demo / test mode: starter catalog only, no network calls.
            starterCatalog.seedIfNoLiveData();
            bucketRefresher.refreshAll();
            return;
        }

        // Live mode: starter titles are only an offline fallback, never mixed with real releases.
        transactionTemplate.executeWithoutResult(status -> {
            movieRepository.deleteBySource(StarterCatalog.SOURCE);
            movieRepository.deleteByTitleStartingWithIgnoreCaseAndSource("Untitled", "WIKIPEDIA_GLOBAL");
        });
        bucketRefresher.refreshAll();

        boolean empty = movieRepository.count() == 0;
        AppSettings settings = appSettingsRepository.findById(1L).orElse(null);
        boolean autoSync = settings == null || settings.isAutoDailySync();
        boolean stale = syncStateWriter.lastSuccessfulSyncOlderThan(STALE_AFTER);

        if (empty || (autoSync && stale)) {
            log.info("Starting live worldwide sync at boot (empty={}, stale={})", empty, stale);
            // Both syncs fall back to the starter catalog by themselves if nothing can be reached.
            if (tmdbGlobalSyncService.hasCredentials(settings)) {
                tmdbGlobalSyncService.syncWorldwideAsync();
            } else {
                wikipediaGlobalSyncService.syncWorldwideAsync();
            }
        } else if (posterResolverService.countCandidates() > 0) {
            // Data is fresh, but some films still have no poster (new, or an earlier lookup failed).
            // The poster pass updates ratings when it finishes.
            wikipediaGlobalSyncService.resolveMissingPostersAsync();
        } else {
            ratingsService.refreshAsync(false);
        }
    }

    private void initSettingsAndSyncState() {
        if (!appSettingsRepository.existsById(1L)) {
            AppSettings settings = new AppSettings();
            settings.setId(1L);
            settings.setTmdbApiKey(envApiKey != null ? envApiKey : "");
            settings.setTmdbBearerToken(envBearerToken != null ? envBearerToken : "");
            settings.setAutoDailySync(true);
            settings.setMaxPagesPerWindow(25);
            appSettingsRepository.save(settings);
        }
        if (!syncStateRepository.existsById(1L)) {
            SyncState state = new SyncState();
            state.setId(1L);
            state.setStatus(SyncStateWriter.IDLE);
            state.setProvider(StarterCatalog.SOURCE);
            state.setMessage(bootLiveSync
                    ? "Preparing the first live worldwide sync..."
                    : "Worldwide starter theatrical catalog loaded. Connect TMDB or run a live sync for real-time global feeds.");
            syncStateRepository.save(state);
        }
    }
}
