package com.shanyan.rider.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.rider.entity.RiderIdempotent;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RiderIdempotentMapper extends BaseMapper<RiderIdempotent> {}