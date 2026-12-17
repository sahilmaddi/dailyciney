package com.dailyciney.repository;

import com.dailyciney.model.Activity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;

public interface ActivityRepository extends JpaRepository<Activity, Long> {

    @Query(value = "SELECT a FROM Activity a JOIN FETCH a.user WHERE a.user.id IN :userIds ORDER BY a.createdAt DESC, a.id DESC",
           countQuery = "SELECT COUNT(a) FROM Activity a WHERE a.user.id IN :userIds")
    Page<Activity> findForUsers(@Param("userIds") Collection<Long> userIds, Pageable pageable);

    @Query(value = "SELECT a FROM Activity a JOIN FETCH a.user ORDER BY a.createdAt DESC, a.id DESC",
           countQuery = "SELECT COUNT(a) FROM Activity a")
    Page<Activity> findEveryone(Pageable pageable);
}
