package com.qtz.airporteast2.data.mapper;

import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface PileConstructionLogMapper {

    int insert(PileConstructionLogRecord record);

    int batchUpsertPileDetails(@Param("records") List<PileConstructionLogRecord> records);

    int batchUpsertSchedule(@Param("records") List<PileConstructionLogRecord> records);

    List<PileConstructionLogRecord> findAll();

    PileConstructionLogRecord findById(@Param("id") Integer id);

    PileConstructionLogRecord findByPileNumber(@Param("pileNumber") String pileNumber);

    int updateById(PileConstructionLogRecord record);

    int deleteById(@Param("id") Integer id);
}
