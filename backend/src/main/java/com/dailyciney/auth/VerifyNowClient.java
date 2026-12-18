package com.dailyciney.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Texts sign-in codes through Message Central's VerifyNow, which sends the code from its own approved Indian
 * template and checks it, so DailyCiney never sees or stores the code. Turned on by DAILYCINEY_SMS_CUSTOMER_ID and
 * DAILYCINEY_SMS_PASSWORD (the customer ID and password from the Message Central console).
 */
@Component
public class VerifyNowClient {

    private static final Logger log = LoggerFactory.getLogger(VerifyNowClient.class);

    /** What VerifyNow said about a code. */
    public enum Check { OK, WRONG, EXPIRED, TOO_MANY, FAILED }

    private final String baseUrl;
    private final String customerId;
    private final String password;
    private final RestClient http;
    private final ObjectMapper json = new ObjectMapper();
    private volatile String token;

    public VerifyNowClient(@Value("${dailyciney.sms.url:https://cpaas.messagecentral.com}") String baseUrl,
                           @Value("${dailyciney.sms.customer-id:}") String customerId,
                           @Value("${dailyciney.sms.password:}") String password) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.customerId = customerId == null ? "" : customerId.strip();
        this.password = password == null ? "" : password.strip();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(15_000);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public boolean enabled() {
        return !customerId.isEmpty() && !password.isEmpty();
    }

    /** Asks VerifyNow to text a code to the number; returns its verification ID. */
    public String send(String countryCode, String nationalNumber, int codeLength) {
        URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/verification/v3/send")
                .queryParam("countryCode", countryCode)
                .queryParam("customerId", customerId)
                .queryParam("flowType", "SMS")
                .queryParam("mobileNumber", nationalNumber)
                .queryParam("otpLength", codeLength)
                .build().encode().toUri();
        JsonNode body = call(uri, true);
        String id = body.path("data").path("verificationId").asText("");
        if (id.isBlank()) throw new IllegalStateException("VerifyNow sent no verification ID: " + summary(body));
        return id;
    }

    /** Checks the code the person typed against the one VerifyNow sent. */
    public Check check(String verificationId, String code) {
        URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/verification/v3/validateOtp")
                .queryParam("verificationId", verificationId)
                .queryParam("code", code)
                .queryParam("customerId", customerId)
                .build().encode().toUri();
        JsonNode body;
        try {
            body = call(uri, false);
        } catch (VerifyNowRefused e) {
            body = e.body;
        }
        String status = body.path("data").path("verificationStatus").asText("");
        if ("VERIFICATION_COMPLETED".equals(status)) return Check.OK;
        int code1 = body.path("responseCode").asInt(0);
        int code2 = body.path("data").path("responseCode").asInt(0);
        for (int c : new int[] {code1, code2}) {
            switch (c) {
                case 702: return Check.WRONG;
                case 703: case 705: case 505: return Check.EXPIRED;
                case 800: return Check.TOO_MANY;
                default: break;
            }
        }
        log.warn("VerifyNow didn't confirm a code: {}", summary(body));
        return Check.FAILED;
    }

    /** GET for validateOtp, POST for send; signs in again once if the token has run out. */
    private JsonNode call(URI uri, boolean post) {
        for (int attempt = 0; ; attempt++) {
            String auth = token(attempt > 0);
            try {
                RestClient.RequestHeadersSpec<?> req = post
                        ? http.post().uri(uri).header("authToken", auth).header("User-Agent", "DailyCiney")
                        : http.get().uri(uri).header("authToken", auth).header("User-Agent", "DailyCiney");
                String text = req.retrieve().body(String.class);
                return parse(text);
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if ((status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) && attempt == 0) {
                    token = null;
                    continue;
                }
                throw new VerifyNowRefused(status, parse(e.getResponseBodyAsString()));
            }
        }
    }

    private String token(boolean fresh) {
        String t = token;
        if (t != null && !fresh) return t;
        synchronized (this) {
            if (token != null && !fresh) return token;
            URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/auth/v1/authentication/token")
                    .queryParam("customerId", customerId)
                    .queryParam("key", Base64.getEncoder().encodeToString(password.getBytes(StandardCharsets.UTF_8)))
                    .queryParam("scope", "NEW")
                    .build().encode().toUri();
            JsonNode body;
            try {
                body = parse(http.get().uri(uri).header("User-Agent", "DailyCiney").retrieve().body(String.class));
            } catch (RestClientResponseException e) {
                throw new IllegalStateException("VerifyNow sign-in refused (HTTP " + e.getStatusCode().value()
                        + "). Check DAILYCINEY_SMS_CUSTOMER_ID and DAILYCINEY_SMS_PASSWORD.");
            }
            String found = firstText(body.path("token"), body.path("data").path("authToken"), body.path("data").path("token"));
            if (found == null) throw new IllegalStateException("VerifyNow gave no token: " + summary(body));
            token = found;
            return found;
        }
    }

    private JsonNode parse(String text) {
        try {
            return text == null || text.isBlank() ? json.createObjectNode() : json.readTree(text);
        } catch (Exception e) {
            return json.createObjectNode().put("raw", text.length() > 200 ? text.substring(0, 200) : text);
        }
    }

    private static String firstText(JsonNode... nodes) {
        for (JsonNode n : nodes) {
            if (n != null && n.isTextual() && !n.asText().isBlank()) return n.asText();
        }
        return null;
    }

    /** The response without anything secret, for logs. */
    private static String summary(JsonNode body) {
        return "responseCode=" + body.path("responseCode").asText("?") + " message=" + body.path("message").asText("?")
                + " data.responseCode=" + body.path("data").path("responseCode").asText("?")
                + " data.errorMessage=" + body.path("data").path("errorMessage").asText("?");
    }

    /** VerifyNow answered with an error status. */
    static final class VerifyNowRefused extends RuntimeException {
        final int status;
        final transient JsonNode body;

        VerifyNowRefused(int status, JsonNode body) {
            super("VerifyNow refused the request (HTTP " + status + "): " + summary(body));
            this.status = status;
            this.body = body;
        }
    }
}
