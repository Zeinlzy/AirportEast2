package com.qtz.airporteast2.alert.mapper;

import com.qtz.airporteast2.alert.model.AlertSmsLogRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AlertSmsLogMapper {

    int insert(AlertSmsLogRecord record);

    List<AlertSmsLogRecord> selectRecent(@Param("limit") int limit);
}
