package com.dailyciney.repository;

import com.dailyciney.model.OAuthIdentity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface OAuthIdentityRepository extends JpaRepository<OAuthIdentity, Long> {

    @Query("select i from OAuthIdentity i join fetch i.user where i.provider = :provider and i.subject = :subject")
    Optional<OAuthIdentity> findByProviderAndSubject(String provider, String subject);

    @Query("select i from OAuthIdentity i where i.user.id = :userId order by i.createdAt")
    List<OAuthIdentity> findByUserId(Long userId);

    @Query("select i from OAuthIdentity i where i.user.id = :userId and i.provider = :provider")
    Optional<OAuthIdentity> findByUserIdAndProvider(Long userId, String provider);

    @Query("select count(i) from OAuthIdentity i where i.user.id = :userId")
    long countByUserId(Long userId);
}
