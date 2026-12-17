package com.dailyciney.controller;

import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.PageResponse;
import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.social.ActivityService;
import com.dailyciney.service.social.ListService;
import com.dailyciney.service.social.MemberService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/members")
public class MemberController {

    private final MemberService memberService;
    private final ListService listService;
    private final ActivityService activityService;

    public MemberController(MemberService memberService, ListService listService, ActivityService activityService) {
        this.memberService = memberService;
        this.listService = listService;
        this.activityService = activityService;
    }

    @GetMapping
    public PageResponse<MemberDto> members(@RequestParam(required = false) String q,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "30") int size,
                                           @AuthUser(required = false) AppUser viewer) {
        return memberService.members(q, page, size, viewer);
    }

    @GetMapping("/{username}")
    public ProfileDto profile(@PathVariable String username, @AuthUser(required = false) AppUser viewer) {
        return memberService.profile(username, viewer);
    }

    @PostMapping("/{username}/follow")
    public ProfileDto follow(@PathVariable String username, @AuthUser AppUser viewer) {
        return memberService.follow(username, viewer, true);
    }

    @DeleteMapping("/{username}/follow")
    public ProfileDto unfollow(@PathVariable String username, @AuthUser AppUser viewer) {
        return memberService.follow(username, viewer, false);
    }

    @GetMapping("/{username}/following")
    public List<UserRef> following(@PathVariable String username) {
        return memberService.following(username);
    }

    @GetMapping("/{username}/followers")
    public List<UserRef> followers(@PathVariable String username) {
        return memberService.followers(username);
    }

    @GetMapping("/{username}/diary")
    public PageResponse<EntryDto> diary(@PathVariable String username,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "50") int size,
                                        @AuthUser(required = false) AppUser viewer) {
        return memberService.diary(username, page, size, viewer);
    }

    @GetMapping("/{username}/reviews")
    public PageResponse<EntryDto> reviews(@PathVariable String username,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size,
                                          @AuthUser(required = false) AppUser viewer) {
        return memberService.reviews(username, page, size, viewer);
    }

    @GetMapping("/{username}/films")
    public PageResponse<UserFilmDto> films(@PathVariable String username,
                                           @RequestParam(defaultValue = "watched") String filter,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "60") int size) {
        return memberService.films(username, filter, page, size);
    }

    @GetMapping("/{username}/lists")
    public List<ListSummaryDto> lists(@PathVariable String username) {
        return listService.byUser(memberService.byUsername(username));
    }

    @GetMapping("/{username}/activity")
    public PageResponse<ActivityDto> activity(@PathVariable String username,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "30") int size) {
        return activityService.forUser(memberService.byUsername(username), page, size);
    }
}
