package com.shanyan.rider.listener;

import com.shanyan.rider.config.RabbitTopologyConfig;
import com.shanyan.rider.service.DispatchEventProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class OrderDispatchListener {

    @Autowired
    private DispatchEventProcessor eventProcessor;

    @RabbitListener(queues = RabbitTopologyConfig.DISPATCH_QUEUE)
    public void onOrderCreatedEvent(String rawPayload) {
        log.info("收到订单创建事件，准备执行幂等派单");
        eventProcessor.accept(rawPayload);
    }
}
