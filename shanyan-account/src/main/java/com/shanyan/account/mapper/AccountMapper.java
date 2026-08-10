package com.shanyan.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.account.entity.Account;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

@Mapper
public interface AccountMapper extends BaseMapper<Account> {

    @Update("UPDATE tb_account SET balance = balance - #{amount} " +
            "WHERE user_id = #{userId} AND #{amount} > 0 AND balance >= #{amount}")
    int deductBalance(@Param("userId") Long userId, @Param("amount") BigDecimal amount);
}
