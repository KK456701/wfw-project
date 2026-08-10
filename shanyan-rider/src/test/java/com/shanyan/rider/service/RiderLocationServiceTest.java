package com.shanyan.rider.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class RiderLocationServiceTest {

    @Test
    void rejectsCoordinatesOutsideEarthBoundsBeforeRedisAccess() {
        RiderLocationService service = new RiderLocationService();

        assertThrows(IllegalArgumentException.class,
                () -> service.uploadLocation(9001L, 181, 39.9));
        assertThrows(IllegalArgumentException.class,
                () -> service.uploadLocation(9001L, 116.3, -91));
    }
}
