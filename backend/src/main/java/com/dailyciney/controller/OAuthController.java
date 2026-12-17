package com.dailyciney.controller;

import com.dailyciney.auth.AdminAccess;
import com.dailyciney.auth.AuthUser;
import com.dailyciney.auth.OAuthAccountService;
import com.dailyciney.auth.OAuthService;
import com.dailyciney.auth.OAuthService.ProviderInfo;
import com.dailyciney.dto.SocialDtos.MeDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.social.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

/** Sign in with Google, GitHub or Discord, and manage connected accounts. */
@RestController
@RequestMapping("/api")
public class OAuthController {

    private final OAuthService oauthService;
    private final OAuthAccountService accountService;
    private final MemberService memberService;
    private final AdminAccess adminAccess;

    public OAuthController(OAuthService oauthService, OAuthAccountService accountService, MemberService memberService,
                           AdminAccess adminAccess) {
        this.oauthService = oauthService;
        this.accountService = accountService;
        this.memberService = memberService;
        this.adminAccess = adminAccess;
    }

    /** Every provider, with enabled=false when its client id/secret are not configured. */
    @GetMapping("/auth/providers")
    public List<ProviderInfo> providers() {
        return oauthService.providers();
    }

    /** Opened as a page (not fetched): redirects to the provider. mode=link connects it to the signed-in member. */
    @GetMapping("/auth/oauth/{provider}")
    public ResponseEntity<Void> start(@PathVariable String provider,
                                      @RequestParam(defaultValue = "login") String mode,
                                      @RequestParam(required = false) String returnTo,
                                      @AuthUser(required = false) AppUser user,
                                      HttpServletRequest request,
                                      HttpServletResponse response) {
        // The provider sends people back to the public address, and the check cookie set here has to be there
        // too, so a sign-in begun on this PC at http://localhost:8080 while DailyCiney is online moves there first.
        // Only direct visits move: one through a proxy that rewrites the address would come straight back.
        String elsewhere = adminAccess.isLocal(request) ? oauthService.publicAddressFor(request) : null;
        if (elsewhere != null) return redirect(elsewhere);
        return redirect(oauthService.start(provider, mode, returnTo, user, response));
    }

    /** The provider sends the browser back here. Register this address with the provider. */
    @GetMapping("/auth/oauth/{provider}/callback")
    public ResponseEntity<Void> callback(@PathVariable String provider,
                                         @RequestParam(required = false) String code,
                                         @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String error,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        return redirect(oauthService.callback(provider, code, state, error, request, response));
    }

    @DeleteMapping("/me/connections/{provider}")
    public MeDto disconnect(@AuthUser AppUser user, @PathVariable String provider) {
        accountService.unlink(user, provider);
        return memberService.me(user);
    }

    private static ResponseEntity<Void> redirect(String location) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(location))
                .cacheControl(CacheControl.noStore())
                .build();
    }
}
