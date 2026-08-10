package com.shanyan.rider.listener;

import com.shanyan.rider.entity.RiderIdempotent;
import com.shanyan.rider.mapper.RiderIdempotentMapper;
import com.shanyan.rider.service.RiderLocationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * 核心技术亮点五：基于 RabbitMQ 的微服务事件驱动架构 (EDA) 解耦
 * 这里的监听器不通过 Feign 同步阻塞调用，而是默默监听 MQ 里有没有新订单冒出来
 */
@Slf4j
@Component
public class OrderDispatchListener {

    @Autowired
    private RiderLocationService riderLocationService;

    @Autowired
    private RiderIdempotentMapper riderIdempotentMapper;

    /**
     * 只要有一笔订单支付并且 Seata 事务提交完毕，订单微服务把消息丢进 MQ，
     * 这个方法立刻就被 RabbitMQ 唤醒执行！
     */
    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(value = "rider.dispatch.queue", durable = "true"),
            exchange = @Exchange(value = "order.event.exchange", type = "topic"),
            key = "order.#"
    ))
    public void onOrderCreatedEvent(String rawPayload) {
        log.info("====== 骑手微服务 (MQ 消费者) 收到新订单事件 ======");
        
        // 我们在发送端重构了载荷，使其成为 "msgId|真实业务内容" 的格式
        String[] parts = rawPayload.split("\\|");
        if (parts.length < 2) {
            log.warn("无法解析的畸形派单消息：{}", rawPayload);
            return;
        }

        String msgId = parts[0];
        String orderMsg = parts[1];

        // ==========================================
        // 【核心亮点补充：消费者端的绝对幂等防御机制】
        // ==========================================
        try {
            RiderIdempotent record = new RiderIdempotent();
            record.setMsgId(msgId);
            record.setCreateTime(new Date());
            riderIdempotentMapper.insert(record);
            log.info("成功插入防重消费记录，msgId: {}，开始真正执行派单逻辑...", msgId);
        } catch (DuplicateKeyException e) {
            // 如果抛出 DuplicateKeyException，说明这条 MQ 消息已经被消费成功过了
            // RabbitMQ 可能会由于网络抖动发生“至少一次投递 (At least once)”的幽灵复发，触发重试
            log.warn("触发骑手微服务 MQ 幂等防刷机制！检测到幽灵复发消息 msgId: {}，直接丢弃该次消费并应答 ACK！", msgId);
            return;
        }

        log.info("订单消息内容: {}", orderMsg);
        
        // 假设从 orderMsg 中解析出客户下单时的经纬度（这里写死模拟，比如天安门广场附近）
        double userLng = 116.397;
        double userLat = 39.908;
        
        log.info("触发异步非阻塞调度引擎...");
        // 去 Redis GEO 里瞬间找出 3 公里内的空闲骑手列表
        riderLocationService.getNearbyRiders(userLng, userLat, 3.0);
        
        // 找到骑手后，即可通过 WebSocket 推送到骑手的手机 APP 上提示抢单！
        log.info("====== 调度完成，派单推送准备发送！ ======");
    }
}
