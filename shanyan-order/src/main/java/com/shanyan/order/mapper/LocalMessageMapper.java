package com.shanyan.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.order.entity.LocalMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface LocalMessageMapper extends BaseMapper<LocalMessage> {

    @Update("UPDATE tb_local_message SET status = 3, update_time = NOW() " +
            "WHERE id = #{id} AND retry_count < 3 AND " +
            "(status IN (0, 2) OR (status = 3 AND update_time < DATE_SUB(NOW(), INTERVAL 1 MINUTE)))")
    int claim(@Param("id") Long id);

    @Update("UPDATE tb_local_message SET status = 1, update_time = NOW() WHERE id = #{id} AND status = 3")
    int markSent(@Param("id") Long id);

    @Update("UPDATE tb_local_message SET status = 2, retry_count = retry_count + 1, " +
            "update_time = NOW() WHERE id = #{id} AND status = 3")
    int markFailed(@Param("id") Long id);
}
