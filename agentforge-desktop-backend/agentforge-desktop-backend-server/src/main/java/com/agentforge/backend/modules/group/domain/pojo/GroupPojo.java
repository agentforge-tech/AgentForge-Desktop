package com.agentforge.backend.modules.group.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="GroupPojo")
public class GroupPojo {
 private Long id;
 private String name;
 private Integer strategy;
 private String status;
 private String remark;
 private Date createTime;
 private Date updateTime;
 private Integer isDeleted;

}
