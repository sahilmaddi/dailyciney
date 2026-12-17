package com.dailyciney.service;

import com.dailyciney.model.AppSettings;
import com.dailyciney.repository.AppSettingsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the catalogue current while the server stays up:
 * <ul>
 *   <li>just after midnight, moves films between Today / In Theatres / Upcoming / Archive;</li>
 *   <li>once a day (06:00 by default), runs a live sync - TMDB when a key is configured, otherwise the
 *       free Wikipedia world feed - if "auto daily sync" is switched on.</li>
 * </ul>
 * Either cron can be disabled with "-" (the test profile does this).
 */
@Component
public class DailySyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(DailySyncScheduler.class);

    private final ReleaseBucketRefresher bucketRefresher;
    private final AppSettingsRepository appSettingsRepository;
    private final TmdbGlobalSyncService tmdbSyncService;
    private final WikipediaGlobalSyncService wikipediaSyncService;
    private final WikidataGlobalSyncService wikidataSyncService;

    public DailySyncScheduler(
            ReleaseBucketRefresher bucketRefresher,
            AppSettingsRepository appSettingsRepository,
            TmdbGlobalSyncService tmdbSyncService,
            WikipediaGlobalSyncService wikipediaSyncService,
            WikidataGlobalSyncService wikidataSyncService) {
        this.bucketRefresher = bucketRefresher;
        this.appSettingsRepository = appSettingsRepository;
        this.tmdbSyncService = tmdbSyncService;
        this.wikipediaSyncService = wikipediaSyncService;
        this.wikidataSyncService = wikidataSyncService;
    }

    @Scheduled(cron = "${dailyciney.sync.bucket-refresh-cron:0 1 0 * * *}")
    public void refreshBucketsForNewDay() {
        int changed = bucketRefresher.refreshAll();
        log.info("New day: {} films moved to a different release bucket", changed);
    }

    @Scheduled(cron = "${dailyciney.sync.auto-cron:0 0 6 * * *}")
    public void dailyLiveSync() {
        bucketRefresher.refreshAll();
        AppSettings settings = appSettingsRepository.findById(1L).orElse(null);
        if (settings == null || !settings.isAutoDailySync()) {
            return;
        }
        if (tmdbSyncService.isRunning() || wikipediaSyncService.isRunning() || wikidataSyncService.isRunning()) {
            return;
        }
        if (tmdbSyncService.hasCredentials(settings)) {
            tmdbSyncService.syncWorldwideAsync();
        } else {
            wikipediaSyncService.syncWorldwideAsync();
        }
    }
}
