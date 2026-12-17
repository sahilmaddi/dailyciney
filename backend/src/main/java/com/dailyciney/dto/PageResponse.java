package com.dailyciney.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Stable JSON shape for paged results. Serializing Spring Data's PageImpl directly is
 * unsupported (it logs a warning on every request and its JSON can change between versions).
 */
public record PageResponse<T>(
        List<T> content,
        long totalElements,
        int totalPages,
        int number,
        int size,
        boolean first,
        boolean last
) {
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.getNumber(),
                page.getSize(),
                page.isFirst(),
                page.isLast()
        );
    }
}
