package com.dailyciney.model;

/** Values of {@link Movie#getReleaseStatus()}. */
public final class ReleaseStatus {
    /** No longer opening on its date, and no new date yet. */
    public static final String POSTPONED = "POSTPONED";
    /** Moved to a new date; the old one is in previousReleaseDate. */
    public static final String RESCHEDULED = "RESCHEDULED";
    /** releaseStatusBy value when the sync, not a member, set the status. */
    public static final String BY_SYNC = "sync";

    private ReleaseStatus() {}
}
