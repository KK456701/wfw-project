package com.shanyan.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.order.entity.LocalMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface LocalMessageMapper extends BaseMapper<LocalMessage> {

    @Update("UPDATE tb_local_message SET status = 3, update_time = #{now} " +
            "WHERE id = #{id} AND retry_count < #{maxAttempts} AND " +
            "((status IN (0, 2) AND next_retry_time <= #{now}) " +
            "OR (status = 3 AND update_time < #{staleBefore}))")
    int claim(@Param("id") Long id, @Param("maxAttempts") int maxAttempts,
              @Param("now") Date now, @Param("staleBefore") Date staleBefore);

    @Update("UPDATE tb_local_message SET status = 1, published_at = NOW(), last_error = NULL, " +
            "update_time = NOW() WHERE id = #{id} AND status = 3")
    int markSent(@Param("id") Long id);

    @Update("UPDATE tb_local_message SET status = #{status}, retry_count = #{retryCount}, " +
            "next_retry_time = #{nextRetryTime}, last_error = #{lastError}, update_time = NOW() " +
            "WHERE id = #{id} AND status = 3")
    int markFailed(@Param("id") Long id, @Param("status") int status,
                   @Param("retryCount") int retryCount,
                   @Param("nextRetryTime") Date nextRetryTime,
                   @Param("lastError") String lastError);

    @Update("UPDATE tb_local_message SET status = 0, retry_count = 0, next_retry_time = #{now}, " +
            "last_error = NULL, published_at = NULL, update_time = #{now} " +
            "WHERE id = #{id} AND status = 4")
    int replay(@Param("id") Long id, @Param("now") Date now);
}
