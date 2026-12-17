package com.dailyciney.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Lets stop.cmd close DailyCiney cleanly (so the database is closed properly) instead of killing it. Only works
 * from this computer, and only with the secret written to data/shutdown.token when the app started.
 */
@RestController
public class ShutdownController {

    private static final Logger log = LoggerFactory.getLogger(ShutdownController.class);
    static final Path TOKEN_FILE = Path.of("data", "shutdown.token");

    private final ConfigurableApplicationContext context;
    private final com.dailyciney.auth.AdminAccess adminAccess;
    private volatile String token;

    public ShutdownController(ConfigurableApplicationContext context, com.dailyciney.auth.AdminAccess adminAccess) {
        this.context = context;
        this.adminAccess = adminAccess;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void writeToken() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        token = HexFormat.of().formatHex(bytes);
        try {
            Files.createDirectories(TOKEN_FILE.getParent());
            Files.writeString(TOKEN_FILE, token);
        } catch (Exception e) {
            log.warn("Couldn't write {}; stop.cmd will fall back to ending the process: {}", TOKEN_FILE, e.getMessage());
        }
    }

    @PostMapping("/api/admin/shutdown")
    public ResponseEntity<String> shutdown(@RequestHeader(value = "X-Shutdown-Token", required = false) String given,
                                           HttpServletRequest request) {
        // From this computer only, and not through a tunnel (which also connects from this computer).
        boolean local = adminAccess.isLocal(request);
        String expected = token;
        if (!local || expected == null || given == null
                || !MessageDigest.isEqual(expected.getBytes(), given.strip().getBytes())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Not allowed.");
        }
        log.info("Stopping DailyCiney (asked by stop.cmd)");
        Thread stopper = new Thread(() -> {
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            try {
                Files.deleteIfExists(TOKEN_FILE);
            } catch (Exception ignored) {
                // nothing to do
            }
            System.exit(SpringApplication.exit(context, () -> 0));
        }, "dailyciney-stop");
        stopper.setDaemon(false);
        stopper.start();
        return ResponseEntity.accepted().body("Stopping.");
    }
}
