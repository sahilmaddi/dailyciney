package com.dailyciney.controller;

import com.dailyciney.auth.AuthService;
import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.social.FilmSocialService;
import com.dailyciney.service.social.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AuthController {

    private final AuthService authService;
    private final MemberService memberService;
    private final FilmSocialService filmSocialService;
    private final com.dailyciney.auth.VerifyNowClient phoneCodes;

    public AuthController(AuthService authService, MemberService memberService, FilmSocialService filmSocialService,
                          com.dailyciney.auth.VerifyNowClient phoneCodes) {
        this.phoneCodes = phoneCodes;
        this.authService = authService;
        this.memberService = memberService;
        this.filmSocialService = filmSocialService;
    }

    @PostMapping("/auth/signup")
    public MeDto signUp(@Valid @RequestBody SignUpRequest req, HttpServletResponse response) {
        // With sign-in by texted code switched on, every new account verifies a mobile number; passwords stay for
        // members who already have one.
        if (phoneCodes.enabled()) {
            throw new com.dailyciney.auth.ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "USE_PHONE",
                    "New accounts are made with a mobile number. Use \"Sign in\" and enter your number.");
        }
        return memberService.me(authService.signUp(req.username(), req.displayName(), req.password(), response));
    }

    @PostMapping("/auth/login")
    public MeDto signIn(@Valid @RequestBody SignInRequest req, HttpServletResponse response) {
        return memberService.me(authService.signIn(req.username(), req.password(), response));
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<Void> signOut(HttpServletRequest request, HttpServletResponse response) {
        authService.signOut(request, response);
        return ResponseEntity.noContent().build();
    }

    /** The signed-in member, or 204 No Content for guests. */
    @GetMapping("/auth/me")
    public ResponseEntity<MeDto> me(@AuthUser(required = false) AppUser user) {
        return user == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(memberService.me(user));
    }

    @PutMapping("/me/profile")
    public MeDto updateProfile(@AuthUser AppUser user, @Valid @RequestBody UpdateProfileRequest req) {
        return memberService.updateProfile(user, req);
    }

    /** Body for deleting your account: your username to confirm, and your password if you have one. */
    public record DeleteAccountRequest(String username, String password) {}

    @DeleteMapping("/me")
    public ResponseEntity<Void> deleteAccount(@AuthUser AppUser user, @RequestBody DeleteAccountRequest req,
                                              HttpServletResponse response) {
        authService.deleteAccount(user, req.username(), req.password(), response);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(@AuthUser AppUser user, @Valid @RequestBody ChangePasswordRequest req,
                                               HttpServletRequest request) {
        authService.changePassword(user, req.currentPassword(), req.newPassword(), request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me/library")
    public LibraryDto library(@AuthUser AppUser user) {
        return filmSocialService.library(user);
    }

    @PostMapping("/me/library/import-watchlist")
    public LibraryDto importWatchlist(@AuthUser AppUser user, @Valid @RequestBody ImportWatchlistRequest req) {
        return filmSocialService.importWatchlist(user, req.movieIds());
    }
}
