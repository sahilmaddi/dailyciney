package com.dailyciney.service;

import com.dailyciney.model.AppSettings;
import com.dailyciney.model.SyncState;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.SyncStateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

/**
 * Single place that writes the shared sync_state row, so every provider reports progress the same way.
 */
@Service
public class SyncStateWriter {

    public static final String RUNNING = "RUNNING";
    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";
    public static final String IDLE = "IDLE";

    private final SyncStateRepository syncStateRepository;
    private final AppSettingsRepository appSettingsRepository;
    private final TransactionTemplate transactionTemplate;

    public SyncStateWriter(SyncStateRepository syncStateRepository,
                           AppSettingsRepository appSettingsRepository,
                           TransactionTemplate transactionTemplate) {
        this.syncStateRepository = syncStateRepository;
        this.appSettingsRepository = appSettingsRepository;
        this.transactionTemplate = transactionTemplate;
    }

    public void update(String status, String provider, int pagesFetched, int totalPages,
                       int moviesSynced, int countriesDiscovered, String message) {
        transactionTemplate.executeWithoutResult(tx -> {
            SyncState state = syncStateRepository.findById(1L).orElseGet(SyncState::new);
            boolean startingNewRun = RUNNING.equals(status)
                    && (!RUNNING.equals(state.getStatus())
                        || state.getStartedAt() == null
                        || !provider.equals(state.getProvider()));

            state.setId(1L);
            state.setStatus(status);
            state.setProvider(provider);
            state.setPagesFetched(pagesFetched);
            state.setTotalPages(totalPages);
            state.setMoviesSynced(moviesSynced);
            state.setCountriesDiscovered(countriesDiscovered);
            if (startingNewRun) {
                state.setStartedAt(Instant.now());
                state.setFinishedAt(null);
            } else if (COMPLETED.equals(status) || FAILED.equals(status)) {
                state.setFinishedAt(Instant.now());
            }
            state.setMessage(message != null && message.length() > 980 ? message.substring(0, 980) : message);
            syncStateRepository.save(state);
        });
    }

    /**
     * A sync cannot survive a restart, so a RUNNING row left behind by a killed process would keep the
     * UI stuck on "Syncing..." forever. Called once at boot.
     */
    public void resetInterruptedRun() {
        transactionTemplate.executeWithoutResult(tx ->
                syncStateRepository.findById(1L)
                        .filter(s -> RUNNING.equals(s.getStatus()))
                        .ifPresent(s -> {
                            s.setStatus(IDLE);
                            s.setFinishedAt(Instant.now());
                            s.setMessage("The previous sync was interrupted when the server stopped. Run it again from Global Feeds & Sync.");
                            syncStateRepository.save(s);
                        }));
    }

    /** Records that a live sync (Wikipedia / Wikidata / TMDB) finished successfully. */
    public void markLiveSyncCompleted() {
        transactionTemplate.executeWithoutResult(tx -> {
            AppSettings settings = appSettingsRepository.findById(1L).orElseGet(() -> {
                AppSettings s = new AppSettings();
                s.setId(1L);
                return s;
            });
            settings.setLastLiveSyncAt(Instant.now());
            appSettingsRepository.save(settings);
        });
    }

    /** True when no live sync has completed within the given window (or ever). */
    public boolean lastSuccessfulSyncOlderThan(Duration maxAge) {
        Instant last = appSettingsRepository.findById(1L).map(AppSettings::getLastLiveSyncAt).orElse(null);
        return last == null || last.isBefore(Instant.now().minus(maxAge));
    }
}
