package com.dailyciney.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/** A Google, GitHub or Discord account connected to a member, used to sign in without a password. */
@Entity
@Table(name = "oauth_identities",
        uniqueConstraints = @UniqueConstraint(name = "uk_oauth_provider_subject", columnNames = {"provider", "subject"}),
        indexes = @Index(name = "idx_oauth_user", columnList = "user_id"))
public class OAuthIdentity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private AppUser user;

    /** Provider id, e.g. "google". */
    @Column(nullable = false, length = 20)
    private String provider;

    /** The provider's stable account id (never the email, which can change). */
    @Column(nullable = false, length = 100)
    private String subject;

    /** What to show in Settings: the provider username or email. */
    @Column(length = 200)
    private String accountName;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column
    private Instant lastUsedAt;

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getAccountName() { return accountName; }
    public void setAccountName(String accountName) { this.accountName = accountName; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
}
