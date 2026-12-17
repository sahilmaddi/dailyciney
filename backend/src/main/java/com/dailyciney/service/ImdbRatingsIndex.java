package com.dailyciney.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/**
 * Every IMDb rating, from IMDb's free daily file (title.ratings.tsv.gz, about 1.6 million films and series), kept in
 * memory as one sorted array of about 13 MB so any title's rating is a quick lookup. The file is saved in
 * data/imdb and downloaded again once a day.
 */
@Component
public class ImdbRatingsIndex {

    private static final Logger log = LoggerFactory.getLogger(ImdbRatingsIndex.class);
    private static final String USER_AGENT = "DailyCiney/1.0 (personal film calendar; https://dailyciney.local)";
    private static final Duration MAX_AGE = Duration.ofHours(20);
    private static final int VOTES_MASK = (1 << 25) - 1;

    /** A title's IMDb rating (out of 10) and number of votes. */
    public record Rating(double rating, int votes) {}

    private final String url;
    private final Path file;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();
    private final AtomicBoolean loading = new AtomicBoolean(false);

    /** id in the upper 32 bits, then rating x10 (7 bits) and votes (25 bits); sorted. */
    private volatile long[] entries;
    private volatile Instant loadedAt;
    private volatile String problem;
    private volatile Instant lastAttempt;

    public ImdbRatingsIndex(@Value("${dailyciney.ratings.imdb-ratings-url:https://datasets.imdbws.com/title.ratings.tsv.gz}") String url,
                            @Value("${dailyciney.ratings.imdb-index-file:data/imdb/title.ratings.tsv.gz}") String file) {
        this.url = url;
        this.file = Path.of(file);
    }

    @EventListener(ApplicationReadyEvent.class)
    void loadOnStartup() {
        loadAsync();
    }

    @Scheduled(cron = "${dailyciney.ratings.imdb-index-cron:0 40 5 * * *}")
    void daily() {
        loadAsync();
    }

    /** True once the ratings are in memory. */
    public boolean ready() {
        return entries != null;
    }

    public boolean isLoading() {
        return loading.get();
    }

    public String problem() {
        return problem;
    }

    /** Loads the file if it isn't in memory yet, trying again at most every 30 minutes after a failure. */
    public void ensureLoaded() {
        if (ready() || loading.get()) return;
        Instant last = lastAttempt;
        if (last == null || last.isBefore(Instant.now().minus(Duration.ofMinutes(30)))) loadAsync();
    }

    /** Starts loading (or refreshing) in the background unless that's already happening. */
    public void loadAsync() {
        if (loading.get()) return;
        Thread t = new Thread(this::load, "imdb-ratings-index");
        t.setDaemon(true);
        t.start();
    }

    /** The rating for an IMDb id such as tt0111161, or null if IMDb has none (or the file isn't loaded yet). */
    public Rating get(String imdbId) {
        long[] e = entries;
        if (e == null || imdbId == null) return null;
        long id = parseId(imdbId);
        if (id < 0) return null;
        int lo = 0, hi = e.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            long midId = e[mid] >>> 32;
            if (midId < id) lo = mid + 1;
            else if (midId > id) hi = mid - 1;
            else {
                int low = (int) e[mid];
                return new Rating(((low >>> 25) & 0x7F) / 10.0, low & VOTES_MASK);
            }
        }
        return null;
    }

    /**
     * A catalogue film's IMDb rating: the one saved by the ratings pass, or straight from the file when the film's
     * IMDb id was found after the last pass.
     */
    public Double ratingOf(com.dailyciney.model.Movie m) {
        if (m.getImdbRating() != null || m.getImdbId() == null) return m.getImdbRating();
        Rating r = get(m.getImdbId());
        return r == null ? null : r.rating();
    }

    void load() {
        if (!loading.compareAndSet(false, true)) return;
        lastAttempt = Instant.now();
        try {
            boolean fresh = Files.isRegularFile(file)
                    && Files.getLastModifiedTime(file).toInstant().isAfter(Instant.now().minus(MAX_AGE));
            if (!fresh) {
                try {
                    download();
                } catch (Exception e) {
                    problem = "Couldn't download IMDb's ratings file: " + describe(e);
                    log.warn(problem);
                    if (!Files.isRegularFile(file)) return;
                }
            }
            FileTime modified = Files.getLastModifiedTime(file);
            if (entries != null && loadedAt != null && !modified.toInstant().isAfter(loadedAt)) return;
            long started = System.nanoTime();
            long[] built = parse(file);
            entries = built;
            loadedAt = Instant.now();
            problem = null;
            log.info("IMDb ratings ready: {} titles ({} ms)", built.length, (System.nanoTime() - started) / 1_000_000);
        } catch (Exception e) {
            problem = "Couldn't read IMDb's ratings file: " + describe(e);
            log.warn(problem);
        } finally {
            loading.set(false);
        }
    }

    private void download() throws Exception {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".part");
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofMinutes(5))
                .GET().build();
        HttpResponse<Path> response = http.send(request, HttpResponse.BodyHandlers.ofFile(tmp));
        if (response.statusCode() != 200) {
            Files.deleteIfExists(tmp);
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        // Check it's a whole gzip file before replacing the old one.
        try (InputStream in = new GZIPInputStream(Files.newInputStream(tmp), 1 << 16)) {
            byte[] buf = new byte[1 << 16];
            while (in.read(buf) >= 0) {
                // read to the end
            }
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static long[] parse(Path file) throws Exception {
        long[] out = new long[1 << 21];
        int n = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(file), 1 << 16), StandardCharsets.UTF_8), 1 << 16)) {
            String line = reader.readLine(); // header: tconst averageRating numVotes
            while ((line = reader.readLine()) != null) {
                int t1 = line.indexOf('\t');
                int t2 = t1 < 0 ? -1 : line.indexOf('\t', t1 + 1);
                if (t2 < 0) continue;
                long id = parseId(line.substring(0, t1));
                if (id < 0) continue;
                int rating10;
                int votes;
                try {
                    rating10 = (int) Math.round(Double.parseDouble(line.substring(t1 + 1, t2)) * 10);
                    votes = Integer.parseInt(line.substring(t2 + 1).strip());
                } catch (NumberFormatException e) {
                    continue;
                }
                if (rating10 < 0 || rating10 > 100 || votes < 0) continue;
                if (n == out.length) out = Arrays.copyOf(out, out.length + (out.length >> 1));
                out[n++] = (id << 32) | ((long) rating10 << 25) | Math.min(votes, VOTES_MASK);
            }
        }
        long[] result = Arrays.copyOf(out, n);
        Arrays.sort(result);
        return result;
    }

    private static String describe(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }

    /** "tt0111161" -> 111161, or -1. */
    static long parseId(String imdbId) {
        if (imdbId == null || imdbId.length() < 3 || imdbId.length() > 12 || !imdbId.startsWith("tt")) return -1;
        long v = 0;
        for (int i = 2; i < imdbId.length(); i++) {
            char c = imdbId.charAt(i);
            if (c < '0' || c > '9') return -1;
            v = v * 10 + (c - '0');
        }
        return v > Integer.MAX_VALUE ? -1 : v;
    }
}
