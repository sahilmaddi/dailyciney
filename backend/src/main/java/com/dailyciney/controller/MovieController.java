package com.dailyciney.controller;

import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.*;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.ReleaseBucket;
import com.dailyciney.model.ReleaseType;
import com.dailyciney.service.MovieQueryService;
import com.dailyciney.service.ReleaseStatusService;
import com.dailyciney.service.TrailerService;
import com.dailyciney.service.alerts.ChangeHistoryService;
import com.dailyciney.dto.SocialDtos.FilmChangeDto;
import com.dailyciney.dto.SocialDtos.TrailerDto;
import com.dailyciney.model.FilmChange;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/movies")
public class MovieController {

    private final MovieQueryService movieQueryService;
    private final ReleaseStatusService releaseStatusService;
    private final TrailerService trailerService;
    private final ChangeHistoryService history;
    private final com.dailyciney.repository.MovieRepository movieRepository;

    public MovieController(MovieQueryService movieQueryService, ReleaseStatusService releaseStatusService,
                           TrailerService trailerService, ChangeHistoryService history,
                           com.dailyciney.repository.MovieRepository movieRepository) {
        this.movieQueryService = movieQueryService;
        this.releaseStatusService = releaseStatusService;
        this.trailerService = trailerService;
        this.history = history;
        this.movieRepository = movieRepository;
    }

    @GetMapping("/{id}/trailer")
    public TrailerDto trailer(@PathVariable Long id) {
        return trailerService.trailer(id);
    }

    /** Who changed the film's details and when, newest first; canUndo is worked out for the viewer. */
    @GetMapping("/{id}/history")
    public List<FilmChangeDto> history(@PathVariable Long id, @AuthUser(required = false) AppUser viewer) {
        return history.history(id, viewer);
    }

    /** Members can mark a film postponed (or take the mark off) when its date is dropped before the lists update. */
    @PutMapping("/{id}/postponed")
    public MovieDetailDto setPostponed(@PathVariable Long id, @RequestBody PostponeRequest req, @AuthUser AppUser user) {
        return releaseStatusService.setPostponed(id, req.postponed(), user);
    }

    @GetMapping
    public PageResponse<MovieSummaryDto> listMovies(
            @RequestParam(required = false) List<Long> ids,
            @RequestParam(required = false) ReleaseBucket bucket,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) List<String> fallback,
            @RequestParam(required = false) String continent,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) ReleaseType releaseType,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean hasPoster,
            @RequestParam(defaultValue = "popularity") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "24") int size) {
        return PageResponse.from(movieQueryService.searchMovies(
                ids, bucket, date, country, fallback, continent, language, releaseType, q, hasPoster, sort, page,
                size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MovieDetailDto> getMovie(@PathVariable Long id) {
        return movieQueryService.getMovieDetail(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/stats")
    public GlobalStatsDto getStats() {
        return movieQueryService.getGlobalStats();
    }

    /** Languages of films released in one country (two-letter code), biggest first. */
    @GetMapping("/languages")
    public List<GlobalStatsDto.LanguageOptionDto> languages(@RequestParam String country) {
        return movieQueryService.languagesForCountry(country);
    }

    /** Day-by-day release list for the calendar view. */
    @GetMapping("/agenda")
    public List<AgendaDayDto> getAgenda(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) List<Long> ids,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) List<String> fallback,
            @RequestParam(required = false) String continent,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String q) {
        return movieQueryService.getAgenda(start, end, ids, country, fallback, continent, language, q);
    }

    @GetMapping("/calendar")
    public List<CalendarDayDto> getCalendar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return movieQueryService.getCalendar(start, end);
    }

    @PostMapping
    public ResponseEntity<MovieDetailDto> createMovie(@Valid @RequestBody CreateMovieRequest request,
                                                      @AuthUser AppUser user) {
        MovieDetailDto created = movieQueryService.createManualRelease(request);
        movieRepository.findById(created.id()).ifPresent(m ->
                history.record(m, user.getUsername(), FilmChange.ADDED, "Added the film.", null));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
