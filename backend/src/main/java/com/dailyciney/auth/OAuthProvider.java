package com.dailyciney.auth;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The sign-in providers DailyCiney knows how to talk to (OAuth 2.0 authorization code flow).
 * A provider only shows up as a button once its client id and secret are configured.
 */
public enum OAuthProvider {

    GOOGLE("google", "Google",
            "https://accounts.google.com/o/oauth2/v2/auth",
            "https://oauth2.googleapis.com/token",
            "https://openidconnect.googleapis.com/v1/userinfo",
            "openid email profile", true) {
        @Override
        Profile profile(JsonNode j) {
            // Google says whether it has checked the address; an unchecked one is never shown or trusted.
            JsonNode verified = j == null ? null : j.get("email_verified");
            String email = verified != null && (verified.asBoolean(false) || "true".equals(verified.asText()))
                    ? text(j, "email") : null;
            String name = text(j, "name");
            return new Profile(text(j, "sub"), email, name, localPart(email), text(j, "picture"));
        }
    },

    FACEBOOK("facebook", "Facebook",
            "https://www.facebook.com/dialog/oauth",
            "https://graph.facebook.com/oauth/access_token",
            "https://graph.facebook.com/me?fields=id,name,email,picture.width(128).height(128)",
            "public_profile email", false) {
        @Override
        Profile profile(JsonNode j) {
            String email = text(j, "email");
            String name = text(j, "name");
            JsonNode data = j == null ? null : j.path("picture").path("data");
            String picture = data == null || data.path("is_silhouette").asBoolean(false) ? null : text(data, "url");
            return new Profile(text(j, "id"), email == null ? name : email, name,
                    email != null ? localPart(email) : name, picture);
        }
    },

    GITHUB("github", "GitHub",
            "https://github.com/login/oauth/authorize",
            "https://github.com/login/oauth/access_token",
            "https://api.github.com/user",
            "read:user", false) {
        @Override
        Profile profile(JsonNode j) {
            String login = text(j, "login");
            String name = text(j, "name");
            return new Profile(text(j, "id"), login == null ? null : "@" + login, name == null ? login : name, login,
                    text(j, "avatar_url"));
        }
    },

    DISCORD("discord", "Discord",
            "https://discord.com/oauth2/authorize",
            "https://discord.com/api/oauth2/token",
            "https://discord.com/api/users/@me",
            "identify", false) {
        @Override
        Profile profile(JsonNode j) {
            String id = text(j, "id");
            String username = text(j, "username");
            String global = text(j, "global_name");
            String avatar = text(j, "avatar");
            String avatarUrl = id != null && avatar != null && avatar.matches("[A-Za-z0-9_]+")
                    ? "https://cdn.discordapp.com/avatars/" + id + "/" + avatar + ".png?size=128" : null;
            return new Profile(id, username == null ? null : "@" + username, global == null ? username : global,
                    username, avatarUrl);
        }
    };

    /** What a provider tells us about the person. Any field except subject may be null. */
    public record Profile(String subject, String accountName, String displayName, String usernameHint, String avatarUrl) {}

    private final String id;
    private final String label;
    private final String authorizationUri;
    private final String tokenUri;
    private final String userInfoUri;
    private final String scope;
    private final boolean pkce;

    OAuthProvider(String id, String label, String authorizationUri, String tokenUri, String userInfoUri,
                  String scope, boolean pkce) {
        this.id = id;
        this.label = label;
        this.authorizationUri = authorizationUri;
        this.tokenUri = tokenUri;
        this.userInfoUri = userInfoUri;
        this.scope = scope;
        this.pkce = pkce;
    }

    abstract Profile profile(JsonNode userInfo);

    public String id() { return id; }
    public String label() { return label; }
    public String defaultAuthorizationUri() { return authorizationUri; }
    public String defaultTokenUri() { return tokenUri; }
    public String defaultUserInfoUri() { return userInfoUri; }
    public String scope() { return scope; }
    public boolean pkce() { return pkce; }

    public static Optional<OAuthProvider> byId(String id) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(p -> p.id.equals(key)).findFirst();
    }

    private static String text(JsonNode j, String field) {
        JsonNode v = j == null ? null : j.get(field);
        if (v == null || v.isNull()) return null;
        String s = v.asText().strip();
        return s.isEmpty() ? null : s;
    }

    private static String localPart(String email) {
        if (email == null) return null;
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : null;
    }
}
