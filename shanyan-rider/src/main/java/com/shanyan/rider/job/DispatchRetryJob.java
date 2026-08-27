package com.shanyan.rider.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shanyan.rider.entity.RiderIdempotent;
import com.shanyan.rider.mapper.RiderIdempotentMapper;
import com.shanyan.rider.service.DispatchEventProcessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

@Component
public class DispatchRetryJob {

    @Autowired
    private RiderIdempotentMapper idempotentMapper;

    @Autowired
    private DispatchEventProcessor eventProcessor;

    @Scheduled(fixedDelayString = "${shanyan.dispatch.poll-interval:3000}")
    public void retryPendingDispatches() {
        LambdaQueryWrapper<RiderIdempotent> query = new LambdaQueryWrapper<>();
        query.eq(RiderIdempotent::getStatus, 2)
                .le(RiderIdempotent::getNextRetryTime, new Date())
                .orderByAsc(RiderIdempotent::getNextRetryTime)
                .last("LIMIT 100");
        for (RiderIdempotent record : idempotentMapper.selectList(query)) {
            eventProcessor.retry(record.getMsgId());
        }
    }
}
