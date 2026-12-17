package com.dailyciney;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import jakarta.servlet.http.Cookie;

import java.time.LocalDate;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DailyCineyApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void statsAndBucketsReflectGlobalCatalog() throws Exception {
        mockMvc.perform(get("/api/movies/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMovies", greaterThanOrEqualTo(30)))
                .andExpect(jsonPath("$.releasingToday", greaterThanOrEqualTo(5)))
                .andExpect(jsonPath("$.inTheatres", greaterThanOrEqualTo(5)))
                .andExpect(jsonPath("$.upcoming", greaterThanOrEqualTo(5)))
                .andExpect(jsonPath("$.countriesCovered", greaterThanOrEqualTo(15)));
    }

    @Test
    void filterByBucketCountryContinentAndLanguageWorks() throws Exception {
        String today = LocalDate.now().toString();

        mockMvc.perform(get("/api/movies")
                        .param("bucket", "RELEASING_TODAY")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", not(empty())))
                .andExpect(jsonPath("$.content[*].releaseBucket", everyItem(is("RELEASING_TODAY"))));

        mockMvc.perform(get("/api/movies")
                        .param("date", today)
                        .param("country", "IN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", hasItem("Monsoon Signal")));

        mockMvc.perform(get("/api/movies")
                        .param("continent", "Africa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", hasItem("Lagos Express 04")));

        mockMvc.perform(get("/api/movies")
                        .param("language", "ja"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", hasItem("Glass Harbor")));
    }

    @Test
    void calendarAndManualSubmissionWork() throws Exception {
        LocalDate today = LocalDate.now();
        mockMvc.perform(get("/api/movies/calendar")
                        .param("start", today.toString())
                        .param("end", today.plusDays(6).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[0].movieCount", greaterThanOrEqualTo(5)));

        String payload = """
                {
                  "title": "Dakar Horizon",
                  "originalTitle": "Horizon de Dakar",
                  "overview": "A Senegalese coastal fishing drama.",
                  "originalLanguage": "fr",
                  "genres": "Drama",
                  "runtimeMinutes": 108,
                  "director": "Mati Diop",
                  "releases": [
                    {
                      "countryCode": "SN",
                      "releaseDate": "%s",
                      "releaseType": "THEATRICAL",
                      "certification": "TP",
                      "note": "Dakar nationwide opening"
                    }
                  ]
                }
                """.formatted(today);

        mockMvc.perform(post("/api/movies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title", is("Dakar Horizon")))
                .andExpect(jsonPath("$.releaseBucket", is("RELEASING_TODAY")))
                .andExpect(jsonPath("$.countryReleases[0].countryName", is("Senegal")))
                .andExpect(jsonPath("$.countryReleases[0].continent", is("Africa")));
    }

    @Test
    void watchlistIdsFilterAndPagingShapeWork() throws Exception {
        mockMvc.perform(get("/api/movies")
                        .param("ids", "1", "2")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content[*].id", containsInAnyOrder(1, 2)))
                .andExpect(jsonPath("$.first", is(true)))
                .andExpect(jsonPath("$.last", is(true)));

        mockMvc.perform(get("/api/movies")
                        .param("size", "10")
                        .param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number", is(1)))
                .andExpect(jsonPath("$.size", is(10)))
                .andExpect(jsonPath("$.content", hasSize(10)));
    }

    @Test
    void agendaListsTodaysReleasesFirstDay() throws Exception {
        LocalDate today = LocalDate.now();
        mockMvc.perform(get("/api/movies/agenda")
                        .param("start", today.toString())
                        .param("end", today.plusDays(6).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].date", is(today.toString())))
                .andExpect(jsonPath("$[0].movies", not(empty())))
                .andExpect(jsonPath("$[0].movies[0].countries", not(empty())));

        mockMvc.perform(get("/api/movies/agenda")
                        .param("start", today.toString())
                        .param("end", today.plusDays(6).toString())
                        .param("language", "ja"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].movies[*].movie.title", hasItem("Glass Harbor")));
    }

    @Test
    void membersCanRateLogAndReview() throws Exception {
        MvcResult signup = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"critic1\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username", is("critic1")))
                .andReturn();
        Cookie session = signup.getResponse().getCookie("dc_session");

        // Guests can read but not act
        mockMvc.perform(put("/api/movies/1/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":8}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/movies/1/me")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":8}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.me.rating", is(8)))
                .andExpect(jsonPath("$.me.watched", is(true)))
                .andExpect(jsonPath("$.stats.ratingCount", is(1)));

        String review = """
                {"watchedOn": "%s", "rating": 9, "review": "Great cyclone sequence.", "tags": ["imax"]}
                """.formatted(LocalDate.now());
        mockMvc.perform(post("/api/movies/1/log")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(review))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reviewText", is("Great cyclone sequence.")))
                .andExpect(jsonPath("$.mine", is(true)));

        mockMvc.perform(get("/api/members/critic1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.filmsWatched", is(1)))
                .andExpect(jsonPath("$.stats.reviews", is(1)));

        mockMvc.perform(get("/api/movies/1/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].user.username", is("critic1")));
    }

    @Test
    void invalidRequestsReturnReadableErrors() throws Exception {
        String missingDate = """
                {
                  "title": "No Date Film",
                  "originalLanguage": "en",
                  "releases": [ { "countryCode": "US" } ]
                }
                """;
        mockMvc.perform(post("/api/movies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingDate))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("releaseDate")));

        mockMvc.perform(get("/api/movies").param("bucket", "NOT_A_BUCKET"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("INVALID_PARAMETER")));
    }

    @Test
    void settingsAndSyncStatusRespondCleanly() throws Exception {
        mockMvc.perform(get("/api/sync/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("IDLE")));

        mockMvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxPagesPerWindow", is(25)));
    }

    @Test
    void signInProvidersStayOffUntilConfiguredAndNeverRedirectOffSite() throws Exception {
        mockMvc.perform(get("/api/auth/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains("google", "github", "discord")))
                .andExpect(jsonPath("$[*].enabled", everyItem(is(false))));

        // Without keys the button sends people straight back with a message, and only to in-app pages.
        mockMvc.perform(get("/api/auth/oauth/google").param("returnTo", "https://evil.example"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost:5173/?auth=error&provider=google&reason=disabled#home"));
        mockMvc.perform(get("/api/auth/oauth/github").param("returnTo", "film/12"))
                .andExpect(header().string("Location", endsWith("#film/12")));

        // A callback that wasn't started in this browser is refused and signs nobody in.
        mockMvc.perform(get("/api/auth/oauth/google/callback").param("code", "x").param("state", "made-up"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("reason=expired")))
                .andExpect(cookie().doesNotExist("dc_session"));
    }
}
