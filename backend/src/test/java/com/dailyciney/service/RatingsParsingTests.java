package com.dailyciney.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The score formats Wikidata and OMDb use ("93%", "74/100", "8.8/10"). */
class RatingsParsingTests {

    @Test
    void readsReviewScoresAndRejectsOtherScales() {
        assertEquals(93, RatingsService.percent("93%"));
        assertEquals(100, RatingsService.percent("100 %"));
        assertNull(RatingsService.percent("8.1/10"));
        assertNull(RatingsService.percent("140%"));

        assertEquals(74, RatingsService.outOf("74/100", 100));
        assertNull(RatingsService.outOf("8/10", 100));
        assertNull(RatingsService.outOf("N/A", 100));

        assertEquals(8.8, RatingsService.outOfTen("8.8/10"));
        assertNull(RatingsService.outOfTen("N/A/10"));
        assertNull(RatingsService.outOfTen("74/100"));
    }
}
