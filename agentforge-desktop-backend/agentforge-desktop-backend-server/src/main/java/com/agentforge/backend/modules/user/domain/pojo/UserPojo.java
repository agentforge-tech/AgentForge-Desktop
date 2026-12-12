package com.agentforge.backend.modules.user.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UserPojo")
public class UserPojo {
 private Long id;
 private String role;
 private Integer tokenVersion;
 private String username;
 private String passwordHash;
 private String displayName;
 private String status;
 private String remark;
 private Date createTime;
 private Date updateTime;
 private Integer isDeleted;

}
