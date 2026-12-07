package com.eventbook.EventHub.exceptions;

public class WaitingRoomPassRequiredException extends RuntimeException {
    public WaitingRoomPassRequiredException(String message) {
        super(message);
    }
}
