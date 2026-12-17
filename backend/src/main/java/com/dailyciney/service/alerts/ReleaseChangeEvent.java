package com.dailyciney.service.alerts;

import java.time.LocalDate;

/**
 * A film's release changed: postponed, back on, or moved. Published inside the transaction that made the change;
 * handled after it commits (history entry + alerts for people who have the film on their watchlist).
 *
 * @param kind         a {@link com.dailyciney.model.FilmChange} action: POSTPONED, UNPOSTPONED, MOVED or BACK_ON
 * @param previousDate the date it was due before
 * @param newDate      the date it is due now (null when postponed)
 * @param actor        username of the member, or "sync"
 * @param note         extra words for the history line, e.g. "Undid @sam's change" (may be null)
 */
public record ReleaseChangeEvent(Long movieId, String kind, LocalDate previousDate, LocalDate newDate,
                                 String actor, String note) {
}
