package com.dailyciney.controller;

import com.dailyciney.auth.AdminAccess;
import com.dailyciney.auth.ApiException;
import com.dailyciney.auth.AuthService;
import com.dailyciney.auth.AuthUser;
import com.dailyciney.model.AppUser;
import com.dailyciney.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Who may change Data sources, and the list of admins. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    /**
     * canManage: this visitor may change Data sources. local: they're on the computer DailyCiney runs on.
     * admins: usernames that may change Data sources from anywhere (only shown to those who can manage).
     */
    public record AccessDto(boolean canManage, boolean local, boolean admin, List<String> admins) {}

    public record AdminsRequest(List<String> usernames) {}

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AdminController.class);

    private final AdminAccess adminAccess;
    private final AppUserRepository userRepository;

    public AdminController(AdminAccess adminAccess, AppUserRepository userRepository) {
        this.adminAccess = adminAccess;
        this.userRepository = userRepository;
    }

    @GetMapping("/access")
    public AccessDto access(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        return dto(request, user);
    }

    /** Replaces the list of admins. Allowed from this computer, or for an admin. */
    @PutMapping("/admins")
    @Transactional
    public AccessDto setAdmins(HttpServletRequest request, @AuthUser(required = false) AppUser user,
                               @RequestBody AdminsRequest req) {
        adminAccess.require(request, user);
        Set<String> wanted = new LinkedHashSet<>();
        if (req != null && req.usernames() != null) {
            for (String raw : req.usernames()) {
                if (raw == null || raw.isBlank()) continue;
                String name = AuthService.normalizeUsername(raw);
                if (userRepository.findByUsername(name).isEmpty()) {
                    throw ApiException.badRequest("There's no member called " + raw.strip() + ".");
                }
                wanted.add(name);
            }
        }
        if (wanted.size() > 20) throw ApiException.badRequest("At most 20 admins.");
        for (AppUser u : userRepository.findBySiteAdminTrueOrderByUsernameAsc()) {
            if (!wanted.contains(u.getUsername())) {
                u.setSiteAdmin(false);
                userRepository.save(u);
            }
        }
        for (String name : wanted) {
            userRepository.findByUsername(name).ifPresent(u -> {
                u.setSiteAdmin(true);
                userRepository.save(u);
            });
        }
        log.info("Admin log: admins set to {} by {}", wanted, user == null ? "this computer" : "@" + user.getUsername());
        AppUser fresh = user == null ? null : userRepository.findById(user.getId()).orElse(null);
        return dto(request, fresh);
    }

    private AccessDto dto(HttpServletRequest request, AppUser user) {
        boolean canManage = adminAccess.canManage(request, user);
        List<String> admins = canManage
                ? userRepository.findBySiteAdminTrueOrderByUsernameAsc().stream().map(AppUser::getUsername).toList()
                : List.of();
        boolean admin = user != null && (user.isSiteAdmin() || adminAccess.isOwnerNow(request, user));
        return new AccessDto(canManage, adminAccess.isLocal(request), admin, admins);
    }
}
