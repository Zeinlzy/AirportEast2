package com.qtz.airporteast2.alert.mapper;

import com.qtz.airporteast2.alert.model.AlertPollLogRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AlertPollLogMapper {

    int insert(AlertPollLogRecord record);

    List<AlertPollLogRecord> selectRecent(@Param("limit") int limit);
}
