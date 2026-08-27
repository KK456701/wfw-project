package com.shanyan.order.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shanyan.order.entity.LocalMessage;
import com.shanyan.order.mapper.LocalMessageMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 事务发件箱中继任务：仅在 Broker confirm 且消息成功路由后标记已发布。
 */
@Slf4j
@Component
public class LocalMessageRelayJob {

    @Autowired
    private LocalMessageMapper localMessageMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private OutboxRetryBackoff retryBackoff;

    @Value("${shanyan.outbox.max-attempts:10}")
    private int maxAttempts;

    @Value("${shanyan.outbox.batch-size:100}")
    private int batchSize;

    @Value("${shanyan.outbox.confirm-timeout:5s}")
    private java.time.Duration confirmTimeout;

    @Value("${shanyan.outbox.claim-timeout:60s}")
    private java.time.Duration claimTimeout;

    @Scheduled(
            fixedDelayString = "${shanyan.outbox.poll-interval:3000}",
            initialDelayString = "${shanyan.outbox.poll-interval:3000}")
    public void relayMessages() {
        Date now = new Date();
        Date staleBefore = new Date(now.getTime() - claimTimeout.toMillis());
        LambdaQueryWrapper<LocalMessage> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.and(wrapper -> wrapper
                        .nested(ready -> ready.in(LocalMessage::getStatus, 0, 2)
                                .le(LocalMessage::getNextRetryTime, now)
                                .lt(LocalMessage::getRetryCount, maxAttempts))
                        .or(stale -> stale.eq(LocalMessage::getStatus, 3)
                                .lt(LocalMessage::getUpdateTime, staleBefore)
                                .lt(LocalMessage::getRetryCount, maxAttempts)))
                .orderByAsc(LocalMessage::getCreateTime)
                .last("LIMIT " + batchSize);

        List<LocalMessage> messages = localMessageMapper.selectList(queryWrapper);
        if (messages != null && !messages.isEmpty()) {
            log.info("【事务发件箱模式】后台轮询：查找到 {} 条待发送 MQ 消息准备安全投递...", messages.size());

            for (LocalMessage msg : messages) {
                if (localMessageMapper.claim(msg.getId(), maxAttempts, now, staleBefore) == 0) {
                    continue;
                }
                try {
                    CorrelationData correlationData = new CorrelationData(String.valueOf(msg.getId()));
                    rabbitTemplate.convertAndSend(
                            msg.getExchange(), msg.getRoutingKey(), msg.getMessageContent(), correlationData);
                    CorrelationData.Confirm confirm = correlationData.getFuture().get(
                            confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
                    if (!confirm.isAck()) {
                        throw new IllegalStateException("RabbitMQ NACK: " + confirm.getReason());
                    }
                    if (correlationData.getReturned() != null) {
                        throw new IllegalStateException("RabbitMQ 消息未路由到队列");
                    }

                    // 3. 发送成功，更新库内状态为 1(已发布)
                    localMessageMapper.markSent(msg.getId());
                    log.info("本地消息表记录 ID: {} 已成功中继投递至 MQ，消息一致性达标！", msg.getId());

                } catch (Exception e) {
                    log.error("本地消息表记录 ID: {} 投递至 MQ 失败, 异常原因: {}", msg.getId(), e.getMessage());
                    int retryCount = msg.getRetryCount() + 1;
                    boolean exhausted = retryCount >= maxAttempts;
                    Date nextRetryTime = exhausted
                            ? new Date()
                            : new Date(System.currentTimeMillis()
                            + retryBackoff.delayMillis(msg.getId(), retryCount));
                    localMessageMapper.markFailed(msg.getId(), exhausted ? 4 : 2,
                            retryCount, nextRetryTime, abbreviate(e.getMessage()));
                }
            }
        }
    }

    private String abbreviate(String message) {
        if (message == null) {
            return "unknown error";
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }
}
