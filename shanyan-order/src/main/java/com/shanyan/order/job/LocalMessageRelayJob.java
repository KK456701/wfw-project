package com.shanyan.order.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shanyan.order.entity.LocalMessage;
import com.shanyan.order.mapper.LocalMessageMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/**
 * 简历亮点七：本地消息表模式（事务发件箱） MQ 定时中继投递任务
 * 解决分布式体系下 MySQL 事务提交与 MQ 消息发送的双写一致性痛点
 */
@Slf4j
@Component
public class LocalMessageRelayJob {

    @Autowired
    private LocalMessageMapper localMessageMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    // 每隔 3 秒执行一次轮询（大厂通常使用专门的异步调度如 XXL-Job，此处为了展示思路用 Spring Task 测试验证即可）
    @Scheduled(fixedDelay = 3000)
    public void relayMessages() {
        // 1. 查询所有 未发送(0) 或 发送失败(2) 且 【重试次数小于3次】的消息
        LambdaQueryWrapper<LocalMessage> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.in(LocalMessage::getStatus, 0, 2)
                .lt(LocalMessage::getRetryCount, 3);

        List<LocalMessage> messages = localMessageMapper.selectList(queryWrapper);
        if (messages != null && !messages.isEmpty()) {
            log.info("【事务发件箱模式】后台轮询：查找到 {} 条待发送 MQ 消息准备安全投递...", messages.size());

            for (LocalMessage msg : messages) {
                try {
                    // 2. 尝试向 MQ 服务器发送，为了实现消费端幂等，我们将本地消息表的 ID 作为 msgId 带入投递内容
                    String payload = msg.getId() + "|" + msg.getMessageContent();
                    rabbitTemplate.convertAndSend(msg.getExchange(), msg.getRoutingKey(), payload);

                    // 3. 发送成功，更新库内状态为 1(已发布)
                    msg.setStatus(1);
                    msg.setUpdateTime(new Date());
                    localMessageMapper.updateById(msg);
                    log.info("本地消息表记录 ID: {} 已成功中继投递至 MQ，消息一致性达标！", msg.getId());

                } catch (Exception e) {
                    // 4. 若网络波动发送失败，累加重试次数并修改状态为 2(失败)
                    log.error("本地消息表记录 ID: {} 投递至 MQ 失败, 异常原因: {}", msg.getId(), e.getMessage());
                    msg.setRetryCount(msg.getRetryCount() + 1);
                    msg.setStatus(2);
                    msg.setUpdateTime(new Date());
                    localMessageMapper.updateById(msg);
                }
            }
        }
    }
}
