package com.shanyan.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.account.entity.AccountIdempotent;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AccountIdempotentMapper extends BaseMapper<AccountIdempotent> {
}