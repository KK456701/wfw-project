package com.shanyan.rider.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.shanyan.rider.entity.RiderIdempotent;
import com.shanyan.rider.mapper.RiderIdempotentMapper;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

@Service
public class DispatchEventProcessor {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RiderIdempotentMapper idempotentMapper;

    @Autowired
    private RiderDispatchService dispatchService;

    @Autowired
    private DispatchRetryBackoff retryBackoff;

    @Value("${shanyan.dispatch.max-attempts:10}")
    private int maxAttempts;

    @Transactional(rollbackFor = Exception.class)
    public void accept(String rawPayload) {
        OrderCreatedEvent event = parse(rawPayload);
        String msgId = String.valueOf(event.msgId());
        if (idempotentMapper.selectById(msgId) != null) {
            return;
        }
        RiderIdempotent record = new RiderIdempotent();
        record.setMsgId(msgId);
        record.setStatus(0);
        record.setOrderId(event.orderId());
        record.setEventPayload(rawPayload);
        record.setRetryCount(0);
        Date now = new Date();
        record.setNextRetryTime(now);
        record.setCreateTime(now);
        record.setUpdateTime(now);
        try {
            idempotentMapper.insert(record);
        } catch (DuplicateKeyException exception) {
            return;
        }
        attempt(record, event);
    }

    @Transactional(rollbackFor = Exception.class)
    public void retry(String msgId) {
        if (idempotentMapper.claimRetry(msgId) == 0) {
            return;
        }
        RiderIdempotent record = idempotentMapper.selectById(msgId);
        if (record == null) {
            return;
        }
        attempt(record, parse(record.getEventPayload()));
    }

    private void attempt(RiderIdempotent record, OrderCreatedEvent event) {
        try {
            Long riderId = dispatchService.dispatch(event);
            if (riderId != null) {
                if (idempotentMapper.markCompleted(record.getMsgId(), riderId) != 1) {
                    throw new IllegalStateException("派单幂等状态更新失败");
                }
                return;
            }
            scheduleRetry(record, "3 公里内暂无可用骑手");
        } catch (RuntimeException exception) {
            scheduleRetry(record, exception.getMessage());
        }
    }

    private void scheduleRetry(RiderIdempotent record, String error) {
        int retryCount = record.getRetryCount() + 1;
        boolean exhausted = retryCount >= maxAttempts;
        Date nextRetryTime = exhausted
                ? new Date()
                : new Date(System.currentTimeMillis()
                + retryBackoff.delayMillis(record.getMsgId(), retryCount));
        if (idempotentMapper.markPending(record.getMsgId(), exhausted ? 3 : 2,
                retryCount, nextRetryTime, abbreviate(error)) != 1) {
            throw new IllegalStateException("派单补偿状态更新失败");
        }
    }

    private OrderCreatedEvent parse(String payload) {
        try {
            OrderCreatedEvent event = objectMapper.readValue(payload, OrderCreatedEvent.class);
            if (event.msgId() == null || event.orderId() == null
                    || event.pickupLongitude() == null || event.pickupLatitude() == null) {
                throw new IllegalArgumentException("订单事件缺少必填字段");
            }
            return event;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new AmqpRejectAndDontRequeueException("无法解析订单派单事件", exception);
        }
    }

    private String abbreviate(String message) {
        if (message == null) {
            return "unknown error";
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }
}
