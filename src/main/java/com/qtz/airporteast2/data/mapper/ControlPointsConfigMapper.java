package com.qtz.airporteast2.data.mapper;

import com.qtz.airporteast2.data.model.ControlPointsConfigRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ControlPointsConfigMapper {

    ControlPointsConfigRecord findLatest();

    int insert(ControlPointsConfigRecord record);

    int updateById(@Param("id") Long id, @Param("dataJson") String dataJson);
}
