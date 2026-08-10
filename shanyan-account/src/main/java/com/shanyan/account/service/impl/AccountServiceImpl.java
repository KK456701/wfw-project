package com.shanyan.account.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.shanyan.account.entity.Account;
import com.shanyan.account.entity.AccountIdempotent;
import com.shanyan.account.mapper.AccountMapper;
import com.shanyan.account.mapper.AccountIdempotentMapper;
import com.shanyan.account.service.AccountService;
import com.shanyan.common.validation.AmountValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Slf4j
@Service
public class AccountServiceImpl extends ServiceImpl<AccountMapper, Account> implements AccountService {

    @Autowired
    private AccountIdempotentMapper accountIdempotentMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deductBalance(Long userId, BigDecimal amount, String bizId) {
        if (userId == null) {
            throw new IllegalArgumentException("用户 ID 不能为空");
        }
        AmountValidator.validate(amount);
        if (bizId == null || bizId.isBlank()) {
            throw new IllegalArgumentException("扣款业务 ID 不能为空");
        }
        log.info("执行扣钱核心业务逻辑...");

        // ==========================================
        // 【核心亮点：基于业务防重ID的接口幂等性控制】
        // ==========================================
        try {
                // 尝试插入当前的业务 ID（比如订单号），利用数据库的防重主键（Primary Key）抛出异常来做并发控制
                AccountIdempotent idempotentRecord = new AccountIdempotent();
                idempotentRecord.setBizId(bizId);
                accountIdempotentMapper.insert(idempotentRecord);
                log.info("业务幂等ID [{}] 记录插入成功，开始处理扣款...", bizId);
        } catch (DuplicateKeyException e) {
                // 如果抛出 DuplicateKeyException，说明这条订单之前已经成功扣过款了
                // （可能是由于 Feign 网络超时导致前端发起了重试），此时直接返回成功即可，阻止重复扣款
                log.warn("检测到重复扣款请求，业务幂等ID: [{}]。触发幂等性保护，直接返回成功！", bizId);
                return true;
        }

        int rows = baseMapper.deductBalance(userId, amount);
        
        if (rows == 0) {
            log.error("账户[{}]余额不足或不存在，扣除金额[{}]拦截失败！", userId, amount);
            throw new IllegalArgumentException("账户不存在或余额不足！");
        }
        
        return true;
    }
}
