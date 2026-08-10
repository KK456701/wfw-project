package com.shanyan.account.controller;

import com.shanyan.account.entity.Account;
import com.shanyan.account.service.AccountService;
import com.shanyan.common.result.Result;
import com.shanyan.common.utils.JwtUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/account/api")
public class AccountController {

    @Autowired
    private AccountService accountService;

    /**
     * 【新增强化】真实的数据库查库登录并签发 JWT
     */
    @PostMapping("/login")
    public Result<String> login(@RequestParam("username") String username, @RequestParam("password") String password) {
        log.info("发起真实数据库验证登录，尝试账号: {}", username);
        
        // 1. 根据前端传过来的账号和密码，去数据库进行严格比对
        Account account = accountService.lambdaQuery()
                .eq(Account::getUsername, username)
                .eq(Account::getPassword, password)
                .one();

        if (account == null) {
            log.warn("登录失败：账号不存在或密码错误！尝试的账号: {}", username);
            return Result.error(401, "账号不存在或密码错误！");
        }

        // 2. 账号密码完全正确！从账号实体中抽取出它的 user_id，签发网关通行证(JWT)
        Long userId = account.getUserId();
        String realJwtToken = JwtUtil.createToken(userId);
        
        log.info("登录成功并签发 JWT！账号: {}, 对应的底座 userId: {}", username, userId);
        return Result.success(realJwtToken);
    }

    /**
     * 供订单服务(shanyan-order)通过 OpenFeign 远程调用的扣款接口
     * Seata 会通过 XID 自动把这里的本地事务接入到全局事务中
     */
    @PostMapping("/deduct")
    public Result<String> deductBalance(@RequestParam("userId") Long userId, @RequestParam("amount") BigDecimal amount, @RequestParam(value = "bizId", required = false) String bizId) {
        log.info("账户微服务 -> 收到扣款请求, userId: {}, 扣减金额: {}, bizId: {}", userId, amount, bizId);
        
        // 核心扣款逻辑已被抽离到标准 Service 层
        accountService.deductBalance(userId, amount, bizId);
        
        log.info("账户微服务 -> 扣款成功！");
        return Result.success("成功扣款：" + amount);
    }

    /**
     * [规范CRUD接口] 批量获取账户列表
     */
    @GetMapping("/list")
    public Result<List<Account>> listAccounts() {
        try {
            // 💀 故意让当前线程睡 600 毫秒，模拟遇到没加索引的千万级大表慢查询、或者外部网络极其拥堵的情况
            Thread.sleep(600);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        return Result.success(accountService.list());
    }

    /**
     * [规范CRUD接口] 新增或修改账户信息
     */
    @PostMapping("/saveOrUpdate")
    public Result<Boolean> saveOrUpdateAccount(@RequestBody Account account) {
        return Result.success(accountService.saveOrUpdate(account));
    }

    /**
     * [规范CRUD接口] 根据用户ID查询账户详情
     */
    @GetMapping("/{userId}")
    public Result<Account> getAccountByUserId(@PathVariable("userId") Long userId) {
        return Result.success(accountService.lambdaQuery().eq(Account::getUserId, userId).one());
    }
}
