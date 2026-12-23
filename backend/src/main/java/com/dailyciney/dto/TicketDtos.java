package com.dailyciney.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Shows on sale at the ticket site (Kursi). Seats and payments stay there; DailyCiney only lists and links. */
public final class TicketDtos {

    private TicketDtos() {
    }

    /** status: OFF (no ticket site set), OK, or WAITING (it hasn't answered yet: a free host may be waking up). */
    public record TicketsDto(String status, String myTicketsUrl, boolean demoPayments, List<TicketEventDto> events) {}

    public record TicketEventDto(
            String id,
            String title,
            String category,
            String language,
            String certificate,
            Integer durationMinutes,
            String about,
            String posterUrl,
            Long tmdbId,
            boolean sample,
            List<TicketShowDto> shows
    ) {}

    public record TicketShowDto(String venue, String city, Instant startsAt, BigDecimal fromPrice, String bookUrl) {}

    public record TicketsConfigDto(boolean enabled) {}
}
