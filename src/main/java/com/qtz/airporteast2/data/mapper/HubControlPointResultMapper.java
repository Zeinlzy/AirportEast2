package com.qtz.airporteast2.data.mapper;

import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface HubControlPointResultMapper {

    int insert(HubControlPointResultRecord record);

    List<HubControlPointResultRecord> findAll();

    HubControlPointResultRecord findById(@Param("id") Integer id);

    HubControlPointResultRecord findByPointCode(@Param("pointCode") String pointCode);

    int updateById(HubControlPointResultRecord record);

    int deleteById(@Param("id") Integer id);
}
