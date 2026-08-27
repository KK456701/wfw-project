package com.shanyan.rider.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.rider.entity.RiderIdempotent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface RiderIdempotentMapper extends BaseMapper<RiderIdempotent> {

    @Update("UPDATE tb_rider_idempotent SET status = 0, update_time = NOW() " +
            "WHERE msg_id = #{msgId} AND status = 2 AND next_retry_time <= NOW()")
    int claimRetry(@Param("msgId") String msgId);

    @Update("UPDATE tb_rider_idempotent SET status = 1, rider_id = #{riderId}, " +
            "last_error = NULL, update_time = NOW() WHERE msg_id = #{msgId} AND status = 0")
    int markCompleted(@Param("msgId") String msgId, @Param("riderId") Long riderId);

    @Update("UPDATE tb_rider_idempotent SET status = #{status}, retry_count = #{retryCount}, " +
            "next_retry_time = #{nextRetryTime}, last_error = #{lastError}, update_time = NOW() " +
            "WHERE msg_id = #{msgId} AND status = 0")
    int markPending(@Param("msgId") String msgId, @Param("status") int status,
                    @Param("retryCount") int retryCount,
                    @Param("nextRetryTime") Date nextRetryTime,
                    @Param("lastError") String lastError);
}
