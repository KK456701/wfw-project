package com.shanyan.rider.service;

import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.shanyan.common.result.Result;
import com.shanyan.rider.feign.OrderFeignClient;
import com.shanyan.rider.mapper.RiderMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RiderDispatchServiceTest {

    private RiderLocationService locationService;
    private RiderMapper riderMapper;
    private OrderFeignClient orderFeignClient;
    private RiderDispatchService service;

    @BeforeEach
    void setUp() {
        locationService = mock(RiderLocationService.class);
        riderMapper = mock(RiderMapper.class);
        orderFeignClient = mock(OrderFeignClient.class);
        service = new RiderDispatchService();
        ReflectionTestUtils.setField(service, "riderLocationService", locationService);
        ReflectionTestUtils.setField(service, "riderMapper", riderMapper);
        ReflectionTestUtils.setField(service, "orderFeignClient", orderFeignClient);
    }

    @Test
    void concurrentDispatchClaimsOnlyOneRider() throws Exception {
        OrderCreatedEvent event = event();
        when(locationService.getNearbyRiders(anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of("9001"));
        AtomicBoolean claimed = new AtomicBoolean();
        when(riderMapper.claimForDispatch(9001L))
                .thenAnswer(invocation -> claimed.compareAndSet(false, true) ? 1 : 0);
        when(orderFeignClient.assignRider(2001L, 9001L)).thenReturn(Result.success(
                new OrderAssignmentResult(OrderAssignmentResult.Status.ASSIGNED, 9001L)));

        ExecutorService executor = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> futures = new ArrayList<>();
        for (int index = 0; index < 32; index++) {
            futures.add(executor.submit(() -> {
                start.await();
                return service.dispatch(event);
            }));
        }
        start.countDown();
        int assigned = 0;
        for (Future<Long> future : futures) {
            if (future.get() != null) {
                assigned++;
            }
        }
        executor.shutdownNow();

        assertEquals(1, assigned);
        verify(orderFeignClient).assignRider(2001L, 9001L);
    }

    @Test
    void releasesRiderWhenOrderBindingFails() {
        when(locationService.getNearbyRiders(anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of("9001"));
        when(riderMapper.claimForDispatch(9001L)).thenReturn(1);
        when(orderFeignClient.assignRider(2001L, 9001L))
                .thenThrow(new IllegalStateException("network timeout"));

        assertThrows(IllegalStateException.class, () -> service.dispatch(event()));
        verify(riderMapper).releaseDispatch(9001L);
    }

    private OrderCreatedEvent event() {
        return new OrderCreatedEvent(1001L, 2001L, 3001L,
                new BigDecimal("116.397"), new BigDecimal("39.908"), 1L);
    }
}
