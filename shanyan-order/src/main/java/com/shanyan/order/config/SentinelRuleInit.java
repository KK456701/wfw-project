package com.shanyan.order.config;

import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class SentinelRuleInit implements CommandLineRunner {

    @Override
    public void run(String... args) throws Exception {
        // --- 1. 配置限流规则（压测时设高一点，摸探极限） ---
        List<FlowRule> rules = new ArrayList<>();
        FlowRule flowRule = new FlowRule();
        flowRule.setResource("createOrderResource");
        flowRule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        // 压测时，我们将单机 QPS 限流容忍度调低到 150（强行逼迫它触发限流）
        flowRule.setCount(150);
        rules.add(flowRule);
        FlowRuleManager.loadRules(rules);

        // --- 2. 配置熔断降级规则（慢调用比例） ---
        List<DegradeRule> degradeRules = new ArrayList<>();
        DegradeRule degradeRule = new DegradeRule("createOrderResource");
        // 采用慢调用比例熔断策略
        degradeRule.setGrade(RuleConstant.DEGRADE_GRADE_RT);
        // 最大容忍 RT：设定为 500ms（超过这个时间算作慢调用）
        degradeRule.setCount(500);
        // 慢调用比例阈值：0.5 (即同一时间窗口内，超过一半的请求都很慢，就熔断)
        degradeRule.setSlowRatioThreshold(0.5d);
        // 触发熔断的最小请求数
        degradeRule.setMinRequestAmount(10);
        // 熔断时长：10秒 (断路器打开10秒，全部让兜底函数快速接管，10秒后进入半开状态试探)
        degradeRule.setTimeWindow(10);
        degradeRules.add(degradeRule);
        com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager.loadRules(degradeRules);
    }
}