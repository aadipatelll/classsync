package com.classsync.common;

import java.util.List;
import org.springframework.data.domain.Page;

/** A stable paging format, so the API does not depend on how Spring Data serializes its own Page class. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
