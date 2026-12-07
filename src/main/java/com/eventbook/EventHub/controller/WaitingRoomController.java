package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.domain.DTOs.WaitingRoomStatusDto;
import com.eventbook.EventHub.services.impl.WaitingRoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static com.eventbook.EventHub.util.JwtUtil.parseUserId;

@RestController
@RequestMapping("/api/v1/events/{eventId}/waiting-room")
@RequiredArgsConstructor
public class WaitingRoomController {

    private final WaitingRoomService waitingRoomService;

    @PostMapping("/join")
    public ResponseEntity<WaitingRoomStatusDto> joinWaitingRoom(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID eventId) {
        return ResponseEntity.ok(waitingRoomService.joinQueue(eventId, parseUserId(jwt)));
    }

    @GetMapping("/status")
    public ResponseEntity<WaitingRoomStatusDto> getWaitingRoomStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID eventId) {
        return ResponseEntity.ok(waitingRoomService.getStatus(eventId, parseUserId(jwt)));
    }
}
