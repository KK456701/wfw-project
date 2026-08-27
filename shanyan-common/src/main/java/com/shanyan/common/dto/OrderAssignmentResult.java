package com.shanyan.common.dto;

public record OrderAssignmentResult(Status status, Long riderId) {

    public enum Status {
        ASSIGNED,
        ALREADY_ASSIGNED,
        CONFLICT,
        NOT_FOUND
    }
}
