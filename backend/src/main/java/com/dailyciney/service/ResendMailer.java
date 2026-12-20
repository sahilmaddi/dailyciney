package com.dailyciney.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends email through Resend (resend.com). Turned on by RESEND_API_KEY. Until a domain is verified in Resend, mail
 * goes from onboarding@resend.dev and only to the email address of the Resend account itself.
 */
@Component
public class ResendMailer {

    private final String baseUrl;
    private final String apiKey;
    private final String from;
    private final RestClient http;
    private final ObjectMapper json = new ObjectMapper();

    public ResendMailer(@Value("${dailyciney.mail.resend-url:https://api.resend.com}") String baseUrl,
                        @Value("${dailyciney.mail.resend-api-key:}") String apiKey,
                        @Value("${dailyciney.mail.from:DailyCiney <onboarding@resend.dev>}") String from) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.from = from == null || from.isBlank() ? "DailyCiney <onboarding@resend.dev>" : from.strip();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(20_000);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public boolean enabled() {
        return !apiKey.isEmpty();
    }

    /** Sends one email and returns Resend's ID for it. Throws {@link MailRefused} if Resend says no. */
    public String send(String to, String subject, String html, String text) {
        if (!enabled()) throw new MailRefused(0, "Email isn't set up: add RESEND_API_KEY in Render.");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", from);
        body.put("to", List.of(to));
        body.put("subject", subject);
        body.put("html", html);
        body.put("text", text);
        try {
            byte[] payload = json.writeValueAsBytes(body); // sent with its length, not in chunks
            String response = http.post()
                    .uri(baseUrl + "/emails")
                    .header("Authorization", "Bearer " + apiKey)
                    .header("User-Agent", "DailyCiney/1.0")
                    .contentType(MediaType.APPLICATION_JSON)
                    .contentLength(payload.length)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            JsonNode node = response == null ? null : json.readTree(response);
            return node == null ? "" : node.path("id").asText("");
        } catch (RestClientResponseException e) {
            throw new MailRefused(e.getStatusCode().value(), message(e.getResponseBodyAsString()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return "";
        }
    }

    private String message(String responseBody) {
        try {
            JsonNode node = json.readTree(responseBody);
            String m = node.path("message").asText("");
            if (!m.isBlank()) return m.length() > 300 ? m.substring(0, 300) : m;
        } catch (Exception ignored) {
            // not JSON
        }
        return "no details";
    }

    /** Resend turned the email down (status 0: email isn't set up). */
    public static class MailRefused extends RuntimeException {
        private final int status;

        public MailRefused(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() { return status; }
    }
}
