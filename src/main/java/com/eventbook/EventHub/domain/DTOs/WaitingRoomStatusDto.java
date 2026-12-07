package com.eventbook.EventHub.domain.DTOs;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WaitingRoomStatusDto {
    private UUID eventId;
    private String status;
    private Long position;
    private Long totalWaiting;
    private Long passRemainingSeconds;
    private String message;
}
