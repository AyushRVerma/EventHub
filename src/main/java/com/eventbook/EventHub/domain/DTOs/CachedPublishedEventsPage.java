package com.eventbook.EventHub.domain.DTOs;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.ArrayList;
import java.util.List;

/**
 * Redis-serializable page wrapper for published events.
 * Stores a mutable ArrayList so Jackson default typing can deserialize cached entries cleanly.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CachedPublishedEventsPage {

    private List<ListPublishedEventResponseDto> content = new ArrayList<>();
    private long totalElements;

    public static CachedPublishedEventsPage from(Page<ListPublishedEventResponseDto> page) {
        return new CachedPublishedEventsPage(
                new ArrayList<>(page.getContent()),
                page.getTotalElements()
        );
    }

    public Page<ListPublishedEventResponseDto> toPage(Pageable pageable) {
        return new PageImpl<>(new ArrayList<>(content), pageable, totalElements);
    }
}
