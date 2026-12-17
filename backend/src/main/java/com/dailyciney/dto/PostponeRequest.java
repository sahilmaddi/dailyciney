package com.dailyciney.dto;

/** Mark a film as postponed (true) or take the mark off (false). */
public record PostponeRequest(boolean postponed) {
}
