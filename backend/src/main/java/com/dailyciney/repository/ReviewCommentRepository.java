package com.dailyciney.repository;

import com.dailyciney.model.ReviewComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ReviewCommentRepository extends JpaRepository<ReviewComment, Long> {

    @Query("SELECT c FROM ReviewComment c JOIN FETCH c.user WHERE c.entry.id = :entryId ORDER BY c.createdAt ASC")
    List<ReviewComment> findForEntry(@Param("entryId") Long entryId);
}
