package com.qtz.airporteast2.alert.mapper;

import com.qtz.airporteast2.alert.model.AlertPointStateRecord;
import com.qtz.airporteast2.alert.model.AlertPointStatusView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AlertPointStateMapper {

    AlertPointStateRecord findByMpsId(@Param("mpsId") String mpsId);

    int upsert(AlertPointStateRecord record);

    long countAll();

    List<AlertPointStatusView> selectPage(@Param("offset") int offset, @Param("limit") int limit);
}
