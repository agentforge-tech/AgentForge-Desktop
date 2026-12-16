package com.agentforge.backend.modules.gateway.domain.pojo;

import lombok.Data;

import java.util.Date;

/** af_route_affinity：会话亲和绑定。 */
@Data
public class RouteAffinityPojo {
    private Long id;
    private String affinityKey;
    private Long channelId;
    private Date expireAt;
    private Date updateTime;
}
