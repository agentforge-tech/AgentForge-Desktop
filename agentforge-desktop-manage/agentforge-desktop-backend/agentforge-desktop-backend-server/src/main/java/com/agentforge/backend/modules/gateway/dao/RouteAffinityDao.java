package com.agentforge.backend.modules.gateway.dao;

import com.agentforge.backend.modules.gateway.domain.pojo.RouteAffinityPojo;

import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface RouteAffinityDao {

    List<RouteAffinityPojo> selectAlive(@Param("limit") int limit);

    RouteAffinityPojo selectByKey(@Param("affinityKey") String affinityKey);

    int upsert(RouteAffinityPojo pojo);

    int touch(
            @Param("affinityKey") String affinityKey,
            @Param("channelId") Long channelId,
            @Param("expireAt") Date expireAt);

    int deleteIfBound(
            @Param("affinityKey") String affinityKey, @Param("channelId") Long channelId);

    int deleteByKey(@Param("affinityKey") String affinityKey);

    int deleteExpired(@Param("batchSize") int batchSize);
}
