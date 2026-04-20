package com.qtz.airporteast2.alert.mapper;

import com.qtz.airporteast2.alert.model.AlertMonitorConfigRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AlertMonitorConfigMapper {

    AlertMonitorConfigRecord findLatest();

    int insert(AlertMonitorConfigRecord record);

    int updateById(@Param("id") Long id,
                   @Param("enabled") boolean enabled,
                   @Param("projectId") Integer projectId,
                   @Param("projectName") String projectName,
                   @Param("recipientsJson") String recipientsJson);
}
