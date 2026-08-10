package com.shanyan.account.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.shanyan.account.entity.Account;

import java.math.BigDecimal;

public interface AccountService extends IService<Account> {

    /**
     * 扣减账户余额
     * @param userId 用户 ID
     * @param amount 扣减金额
     * @param bizId 业务幂等防重ID（例如订单号）
     * @return 成功返回 true，余额不足或其他情况失败返回 false
     */
    boolean deductBalance(Long userId, BigDecimal amount, String bizId);

}
