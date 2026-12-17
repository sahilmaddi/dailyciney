package com.dailyciney.repository;

import com.dailyciney.model.ApiCacheEntry;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApiCacheRepository extends JpaRepository<ApiCacheEntry, String> {
}
