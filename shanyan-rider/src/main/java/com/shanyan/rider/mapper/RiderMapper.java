package com.shanyan.rider.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.rider.entity.Rider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface RiderMapper extends BaseMapper<Rider> {

    @Update("UPDATE tb_rider SET status = 2 WHERE id = #{riderId} AND status = 1")
    int claimForDispatch(@Param("riderId") Long riderId);

    @Update("UPDATE tb_rider SET status = 1 WHERE id = #{riderId} AND status = 2")
    int releaseDispatch(@Param("riderId") Long riderId);
}
