package com.dailyciney.controller;

import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.PageResponse;
import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.social.ActivityService;
import com.dailyciney.service.social.FilmSocialService;
import com.dailyciney.service.social.ListService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Film-level social actions, reviews and comments, lists, and the activity feed. */
@RestController
@RequestMapping("/api")
public class SocialController {

    private final FilmSocialService filmSocialService;
    private final ListService listService;
    private final ActivityService activityService;

    public SocialController(FilmSocialService filmSocialService, ListService listService, ActivityService activityService) {
        this.filmSocialService = filmSocialService;
        this.listService = listService;
        this.activityService = activityService;
    }

    /* ---------- films ---------- */

    @GetMapping("/movies/{id}/social")
    public FilmSocialDto filmSocial(@PathVariable Long id, @AuthUser(required = false) AppUser viewer) {
        return filmSocialService.filmSocial(id, viewer);
    }

    @PutMapping("/movies/{id}/me")
    public FilmSocialDto updateFilm(@PathVariable Long id, @AuthUser AppUser user, @RequestBody FilmActionRequest req) {
        return filmSocialService.updateFilmState(id, user, req);
    }

    @PostMapping("/movies/{id}/log")
    public ResponseEntity<EntryDto> log(@PathVariable Long id, @AuthUser AppUser user, @Valid @RequestBody LogRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(filmSocialService.log(id, user, req));
    }

    @GetMapping("/movies/{id}/reviews")
    public PageResponse<EntryDto> movieReviews(@PathVariable Long id,
                                               @RequestParam(defaultValue = "popular") String sort,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "10") int size,
                                               @AuthUser(required = false) AppUser viewer) {
        return filmSocialService.reviewsForMovie(id, sort, page, size, viewer);
    }

    @GetMapping("/movies/{id}/lists")
    public List<ListSummaryDto> movieLists(@PathVariable Long id) {
        return listService.containing(id);
    }

    /* ---------- reviews & comments ---------- */

    @GetMapping("/reviews/popular")
    public PageResponse<EntryDto> popularReviews(@RequestParam(defaultValue = "7") int days,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "12") int size,
                                                 @AuthUser(required = false) AppUser viewer) {
        return filmSocialService.popularReviews(days, page, size, viewer);
    }

    @GetMapping("/reviews/recent")
    public PageResponse<EntryDto> recentReviews(@RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "12") int size,
                                                @AuthUser(required = false) AppUser viewer) {
        return filmSocialService.recentReviews(page, size, viewer);
    }

    @GetMapping("/reviews/{id}")
    public EntryDto entry(@PathVariable Long id, @AuthUser(required = false) AppUser viewer) {
        return filmSocialService.getEntry(id, viewer);
    }

    @PutMapping("/reviews/{id}")
    public EntryDto updateEntry(@PathVariable Long id, @AuthUser AppUser user, @Valid @RequestBody LogRequest req) {
        return filmSocialService.updateEntry(id, user, req);
    }

    @DeleteMapping("/reviews/{id}")
    public ResponseEntity<Void> deleteEntry(@PathVariable Long id, @AuthUser AppUser user) {
        filmSocialService.deleteEntry(id, user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reviews/{id}/like")
    public EntryDto likeEntry(@PathVariable Long id, @AuthUser AppUser user) {
        return filmSocialService.likeEntry(id, user, true);
    }

    @DeleteMapping("/reviews/{id}/like")
    public EntryDto unlikeEntry(@PathVariable Long id, @AuthUser AppUser user) {
        return filmSocialService.likeEntry(id, user, false);
    }

    @GetMapping("/reviews/{id}/comments")
    public List<CommentDto> comments(@PathVariable Long id, @AuthUser(required = false) AppUser viewer) {
        return filmSocialService.comments(id, viewer);
    }

    @PostMapping("/reviews/{id}/comments")
    public ResponseEntity<CommentDto> addComment(@PathVariable Long id, @AuthUser AppUser user,
                                                 @Valid @RequestBody CommentRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(filmSocialService.addComment(id, user, req.text()));
    }

    @DeleteMapping("/comments/{id}")
    public ResponseEntity<Void> deleteComment(@PathVariable Long id, @AuthUser AppUser user) {
        filmSocialService.deleteComment(id, user);
        return ResponseEntity.noContent().build();
    }

    /* ---------- lists ---------- */

    @GetMapping("/lists")
    public PageResponse<ListSummaryDto> lists(@RequestParam(defaultValue = "popular") String sort,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "24") int size) {
        return listService.browse(sort, page, size);
    }

    @PostMapping("/lists")
    public ResponseEntity<ListDetailDto> createList(@AuthUser AppUser user, @Valid @RequestBody ListRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(listService.create(user, req));
    }

    @GetMapping("/lists/{id}")
    public ListDetailDto list(@PathVariable Long id, @AuthUser(required = false) AppUser viewer) {
        return listService.get(id, viewer);
    }

    @PutMapping("/lists/{id}")
    public ListDetailDto updateList(@PathVariable Long id, @AuthUser AppUser user, @Valid @RequestBody ListRequest req) {
        return listService.update(id, user, req);
    }

    @DeleteMapping("/lists/{id}")
    public ResponseEntity<Void> deleteList(@PathVariable Long id, @AuthUser AppUser user) {
        listService.delete(id, user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/lists/{id}/films")
    public ListDetailDto addToList(@PathVariable Long id, @AuthUser AppUser user, @Valid @RequestBody ListItemInput req) {
        return listService.addFilm(id, user, req.movieId(), req.note());
    }

    @DeleteMapping("/lists/{id}/films/{movieId}")
    public ListDetailDto removeFromList(@PathVariable Long id, @PathVariable Long movieId, @AuthUser AppUser user) {
        return listService.removeFilm(id, user, movieId);
    }

    @PostMapping("/lists/{id}/like")
    public ListDetailDto likeList(@PathVariable Long id, @AuthUser AppUser user) {
        return listService.like(id, user, true);
    }

    @DeleteMapping("/lists/{id}/like")
    public ListDetailDto unlikeList(@PathVariable Long id, @AuthUser AppUser user) {
        return listService.like(id, user, false);
    }

    /* ---------- activity ---------- */

    @GetMapping("/activity")
    public PageResponse<ActivityDto> activity(@RequestParam(defaultValue = "following") String scope,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "30") int size,
                                              @AuthUser(required = false) AppUser viewer) {
        return activityService.feed(viewer, scope, page, size);
    }
}
