package com.shanyan.order.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.shanyan.common.result.Result;
import com.shanyan.order.entity.LocalMessage;
import com.shanyan.order.entity.Order;
import com.shanyan.order.feign.AccountFeignClient;
import com.shanyan.order.mapper.LocalMessageMapper;
import com.shanyan.order.mapper.OrderMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceImplTest {

    @Test
    void rejectsNegativeAmountBeforeStartingOrderFlow() {
        OrderServiceImpl service = new OrderServiceImpl();

        assertThrows(IllegalArgumentException.class,
                () -> service.createOrderAndPay(1001L, new BigDecimal("-1.00"),
                        new BigDecimal("116.397"), new BigDecimal("39.908")));
    }

    @Test
    void writesCoordinatesAndStructuredEventIntoSameFlow() throws Exception {
        AccountFeignClient accountClient = mock(AccountFeignClient.class);
        OrderMapper orderMapper = mock(OrderMapper.class);
        LocalMessageMapper messageMapper = mock(LocalMessageMapper.class);
        ObjectMapper objectMapper = new ObjectMapper();
        OrderServiceImpl service = new OrderServiceImpl();
        ReflectionTestUtils.setField(service, "accountFeignClient", accountClient);
        ReflectionTestUtils.setField(service, "orderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "localMessageMapper", messageMapper);
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);

        doAnswer(invocation -> {
            invocation.<Order>getArgument(0).setId(2001L);
            return 1;
        }).when(orderMapper).insert(any(Order.class));
        when(accountClient.deductBalance(eq(1001L), eq(new BigDecimal("36.80")), eq("2001")))
                .thenReturn(Result.success("ok"));

        service.createOrderAndPay(1001L, new BigDecimal("36.80"),
                new BigDecimal("116.397000"), new BigDecimal("39.908000"));

        org.mockito.ArgumentCaptor<LocalMessage> captor =
                org.mockito.ArgumentCaptor.forClass(LocalMessage.class);
        verify(messageMapper).insert(captor.capture());
        LocalMessage message = captor.getValue();
        OrderCreatedEvent event = objectMapper.readValue(
                message.getMessageContent(), OrderCreatedEvent.class);
        assertNotNull(message.getId());
        assertEquals(message.getId(), event.msgId());
        assertEquals(2001L, event.orderId());
        assertEquals(new BigDecimal("116.397000"), event.pickupLongitude());
        assertEquals(0, message.getStatus());
        assertNotNull(message.getNextRetryTime());
    }

    @Test
    void reportsAssignmentConflictWithoutOverwritingExistingRider() {
        OrderMapper orderMapper = mock(OrderMapper.class);
        OrderServiceImpl service = new OrderServiceImpl();
        ReflectionTestUtils.setField(service, "orderMapper", orderMapper);
        Order existing = new Order();
        existing.setId(2001L);
        existing.setRiderId(9002L);
        existing.setStatus(1);
        when(orderMapper.assignRider(2001L, 9001L)).thenReturn(0);
        when(orderMapper.selectById(2001L)).thenReturn(existing);

        OrderAssignmentResult result = service.assignRider(2001L, 9001L);

        assertEquals(OrderAssignmentResult.Status.CONFLICT, result.status());
        assertEquals(9002L, result.riderId());
    }
}
