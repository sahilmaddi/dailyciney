package com.dailyciney.controller;

import com.dailyciney.auth.PhoneAuthService;
import com.dailyciney.auth.PhoneAuthService.VerifyResult;
import com.dailyciney.dto.SocialDtos.MeDto;
import com.dailyciney.service.social.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;

/** Sign-in with a mobile number and a texted code: start, then verify, then (for someone new) finish with a name. */
@RestController
@RequestMapping("/api/auth/phone")
public class PhoneAuthController {

    public record PhoneConfigDto(boolean enabled, String countryCode, int codeLength) {}

    public record StartRequest(String phone) {}

    public record StartDto(String sentTo, int resendAfterSeconds) {}

    public record VerifyRequest(String phone, String code) {}

    /** status is "signed-in" (with me) or "needs-name" (with ticket). */
    public record VerifyDto(String status, MeDto me, String ticket) {}

    public record FinishRequest(String ticket, String name) {}

    private final PhoneAuthService phoneAuth;
    private final MemberService members;

    public PhoneAuthController(PhoneAuthService phoneAuth, MemberService members) {
        this.phoneAuth = phoneAuth;
        this.members = members;
    }

    @GetMapping
    public PhoneConfigDto config() {
        return new PhoneConfigDto(phoneAuth.enabled(), "+91", 6);
    }

    @PostMapping("/start")
    public StartDto start(@RequestBody StartRequest req, HttpServletRequest request) {
        return new StartDto(phoneAuth.start(req.phone(), clientAddress(request)), 60);
    }

    @PostMapping("/verify")
    public VerifyDto verify(@RequestBody VerifyRequest req, HttpServletResponse response) {
        VerifyResult result = phoneAuth.verify(req.phone(), req.code(), response);
        return result.user() != null
                ? new VerifyDto("signed-in", members.me(result.user()), null)
                : new VerifyDto("needs-name", null, result.ticket());
    }

    @PostMapping("/finish")
    public MeDto finish(@RequestBody FinishRequest req, HttpServletResponse response) {
        return members.me(phoneAuth.finish(req.ticket(), req.name(), response));
    }

    /**
     * The visitor's internet address. Behind a host's proxy (Render) the connection comes from a private address and
     * the proxy adds the real one as the last X-Forwarded-For entry; anything earlier could be made up by the visitor.
     */
    public static String clientAddress(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank() && isPrivate(remote)) {
            String[] parts = forwarded.split(",");
            String last = parts[parts.length - 1].strip();
            if (!last.isEmpty() && last.length() <= 45) return last;
        }
        return remote == null ? "unknown" : remote;
    }

    private static boolean isPrivate(String address) {
        if (address == null) return false;
        if (!address.matches("[0-9a-fA-F:.%]+")) return false; // only an address, never a name to look up
        try {
            InetAddress a = InetAddress.getByName(address);
            return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                    || address.toLowerCase().startsWith("fc") || address.toLowerCase().startsWith("fd")
                    || isCgnat(address);
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }

    /** 100.64.0.0/10, used inside some hosting networks. */
    private static boolean isCgnat(String address) {
        String[] p = address.split("\\.");
        if (p.length != 4) return false;
        try {
            int a = Integer.parseInt(p[0]);
            int b = Integer.parseInt(p[1]);
            return a == 100 && b >= 64 && b <= 127;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
