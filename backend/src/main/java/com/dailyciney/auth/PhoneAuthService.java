package com.dailyciney.auth;

import com.dailyciney.model.AppUser;
import com.dailyciney.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Sign-in with a mobile number: VerifyNow texts a code, the person types it in, and they are signed in. Someone new
 * is asked their name first and then gets an account. Indian numbers only by default.
 *
 * <p>Each text costs credit, so sending is limited: one code a minute and five an hour per number, ten an hour per
 * internet address, and a daily total for the whole site (DAILYCINEY_SMS_DAILY_LIMIT).
 */
@Service
public class PhoneAuthService {

    private static final Logger log = LoggerFactory.getLogger(PhoneAuthService.class);

    static final int CODE_LENGTH = 6;
    static final Duration CODE_TTL = Duration.ofMinutes(10);
    static final Duration RESEND_AFTER = Duration.ofSeconds(60);
    static final int SENDS_PER_NUMBER_PER_HOUR = 5;
    static final int SENDS_PER_ADDRESS_PER_HOUR = 10;
    static final int MAX_TRIES = 5;
    static final Duration NAME_TTL = Duration.ofMinutes(15);
    private static final Pattern INDIAN_MOBILE = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern CODE = Pattern.compile("^\\d{4,8}$");

    /** The outcome of checking a code. ticket is set only when a new member still has to give their name. */
    public record VerifyResult(AppUser user, String ticket) {}

    private record Pending(String verificationId, Instant expiresAt, AtomicInteger tries) {}

    private record NameTicket(String phone, Instant expiresAt) {}

    private final VerifyNowClient sms;
    private final AppUserRepository users;
    private final AuthService auth;
    private final OAuthAccountService accounts;
    private final int dailyLimit;
    private final SecureRandom random = new SecureRandom();

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final Map<String, NameTicket> tickets = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> sendsByNumber = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> sendsByAddress = new ConcurrentHashMap<>();
    private LocalDate today = LocalDate.now();
    private int sentToday;

    public PhoneAuthService(VerifyNowClient sms, AppUserRepository users, AuthService auth, OAuthAccountService accounts,
                            @Value("${dailyciney.sms.daily-limit:50}") int dailyLimit) {
        this.sms = sms;
        this.users = users;
        this.auth = auth;
        this.accounts = accounts;
        this.dailyLimit = Math.max(0, dailyLimit);
    }

    public boolean enabled() {
        return sms.enabled();
    }

    /** "+919876543210" from "98765 43210", "09876543210", "+91 98765-43210" or "919876543210"; null if not an Indian mobile. */
    static String normalize(String raw) {
        if (raw == null) return null;
        String digits = raw.replaceAll("[\\s().-]", "");
        if (digits.startsWith("+91")) digits = digits.substring(3);
        else if (digits.startsWith("0091")) digits = digits.substring(4);
        else if (digits.length() == 12 && digits.startsWith("91")) digits = digits.substring(2);
        else if (digits.length() == 11 && digits.startsWith("0")) digits = digits.substring(1);
        return INDIAN_MOBILE.matcher(digits).matches() ? "+91" + digits : null;
    }

    /** "+91 ••••• •3210" */
    static String masked(String phone) {
        return "+91 ••••• •" + phone.substring(phone.length() - 4);
    }

    /** Texts a code to the number. Returns the number as it will be shown, e.g. "+91 ••••• •3210". */
    public String start(String rawPhone, String address) {
        requireEnabled();
        String phone = normalize(rawPhone);
        if (phone == null) throw ApiException.badRequest("Enter a 10-digit Indian mobile number.");
        Instant now = Instant.now();
        synchronized (this) {
            Pending last = pending.get(phone);
            if (last != null && last.expiresAt().minus(CODE_TTL).plus(RESEND_AFTER).isAfter(now)) {
                long wait = Duration.between(now, last.expiresAt().minus(CODE_TTL).plus(RESEND_AFTER)).toSeconds() + 1;
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "WAIT", "Wait " + wait + " seconds before asking for another code.");
            }
            if (count(sendsByNumber, phone, now) >= SENDS_PER_NUMBER_PER_HOUR) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "WAIT", "Too many codes for this number. Try again in an hour.");
            }
            if (count(sendsByAddress, address, now) >= SENDS_PER_ADDRESS_PER_HOUR) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "WAIT", "Too many codes from this connection. Try again in an hour.");
            }
            if (!LocalDate.now().equals(today)) {
                today = LocalDate.now();
                sentToday = 0;
            }
            if (sentToday >= dailyLimit) {
                log.warn("Phone sign-in reached its daily limit of {} texts", dailyLimit);
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SMS_LIMIT",
                        "Sign-in by text is busy today. Try again tomorrow, or use another way to sign in.");
            }
            sentToday++;
            sendsByNumber.computeIfAbsent(phone, k -> new ArrayDeque<>()).addLast(now);
            sendsByAddress.computeIfAbsent(address, k -> new ArrayDeque<>()).addLast(now);
        }
        String verificationId;
        try {
            verificationId = sms.send("91", phone.substring(3), CODE_LENGTH);
        } catch (ResourceAccessException e) {
            log.warn("Couldn't reach VerifyNow: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SMS_FAILED", "Couldn't send the code just now. Try again in a minute.");
        } catch (RuntimeException e) {
            log.warn("VerifyNow didn't send a code: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SMS_FAILED", "Couldn't send the code just now. Try again in a minute.");
        }
        pending.put(phone, new Pending(verificationId, now.plus(CODE_TTL), new AtomicInteger()));
        return masked(phone);
    }

    /**
     * Checks the code. A known number is signed in straight away (the session cookie is set on response); a new one
     * gets a ticket to finish with their name.
     */
    @Transactional
    public VerifyResult verify(String rawPhone, String rawCode, HttpServletResponse response) {
        requireEnabled();
        String phone = normalize(rawPhone);
        String code = rawCode == null ? "" : rawCode.replaceAll("\\s", "");
        if (phone == null) throw ApiException.badRequest("Enter a 10-digit Indian mobile number.");
        if (!CODE.matcher(code).matches()) throw ApiException.badRequest("Enter the " + CODE_LENGTH + "-digit code from the text.");
        Pending p = pending.get(phone);
        if (p == null || p.expiresAt().isBefore(Instant.now())) {
            pending.remove(phone);
            throw ApiException.badRequest("That code has expired. Ask for a new one.");
        }
        if (p.tries().incrementAndGet() > MAX_TRIES) {
            pending.remove(phone);
            throw ApiException.badRequest("Too many wrong codes. Ask for a new one.");
        }
        VerifyNowClient.Check check;
        try {
            check = sms.check(p.verificationId(), code);
        } catch (RuntimeException e) {
            log.warn("Couldn't check a code with VerifyNow: {}", e.getMessage());
            p.tries().decrementAndGet();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SMS_FAILED", "Couldn't check the code just now. Try again.");
        }
        switch (check) {
            case WRONG -> throw ApiException.badRequest("That code isn't right. Check the text and try again.");
            case EXPIRED, TOO_MANY -> {
                pending.remove(phone);
                throw ApiException.badRequest("That code has expired. Ask for a new one.");
            }
            case FAILED -> throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SMS_FAILED", "Couldn't check the code just now. Try again.");
            case OK -> pending.remove(phone);
        }
        Optional<AppUser> member = users.findByPhone(phone);
        if (member.isPresent()) {
            auth.startSession(member.get(), response, "phone");
            return new VerifyResult(member.get(), null);
        }
        String ticket = token();
        tickets.put(ticket, new NameTicket(phone, Instant.now().plus(NAME_TTL)));
        return new VerifyResult(null, ticket);
    }

    /** Makes the account for a newly checked number, with the name they want to be called. */
    @Transactional
    public AppUser finish(String ticket, String rawName, HttpServletResponse response) {
        NameTicket t = ticket == null ? null : tickets.get(ticket);
        if (t == null || t.expiresAt().isBefore(Instant.now())) {
            if (ticket != null) tickets.remove(ticket);
            throw ApiException.badRequest("That took too long. Enter your number again.");
        }
        String name = rawName == null ? "" : rawName.strip().replaceAll("\\s+", " ");
        if (name.isEmpty()) throw ApiException.badRequest("Tell us what to call you.");
        if (name.length() > 40) throw ApiException.badRequest("Use a name of up to 40 characters.");
        tickets.remove(ticket);
        Optional<AppUser> existing = users.findByPhone(t.phone());
        AppUser user = existing.orElseGet(() -> {
            AppUser u = new AppUser();
            u.setUsername(accounts.uniqueUsername(name, name, "member"));
            u.setDisplayName(name);
            u.setPasswordHash(AuthService.NO_PASSWORD);
            u.setPhone(t.phone());
            return users.save(u);
        });
        auth.startSession(user, response, "phone");
        return user;
    }

    /** Forgets codes, tickets and counts that have run out. */
    @Scheduled(fixedDelay = 10 * 60 * 1000)
    public void purge() {
        Instant now = Instant.now();
        pending.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
        tickets.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
        synchronized (this) {
            sendsByNumber.entrySet().removeIf(e -> count(sendsByNumber, e.getKey(), now) == 0);
            sendsByAddress.entrySet().removeIf(e -> count(sendsByAddress, e.getKey(), now) == 0);
        }
    }

    private void requireEnabled() {
        if (!enabled()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PHONE_OFF", "Sign-in with a phone number isn't set up on this server.");
        }
    }

    /** Sends in the last hour for that key (and drops older ones). Call while holding this. */
    private static int count(Map<String, Deque<Instant>> map, String key, Instant now) {
        Deque<Instant> q = map.get(key);
        if (q == null) return 0;
        Instant hourAgo = now.minus(Duration.ofHours(1));
        while (!q.isEmpty() && q.peekFirst().isBefore(hourAgo)) q.pollFirst();
        return q.size();
    }

    private String token() {
        byte[] b = new byte[32];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
