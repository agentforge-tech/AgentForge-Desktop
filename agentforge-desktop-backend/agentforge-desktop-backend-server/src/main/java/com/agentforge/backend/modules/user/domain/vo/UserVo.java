package com.agentforge.backend.modules.user.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UserVo")
public class UserVo {
 private Long id;
 private String role;
 private String username;
 private String displayName;
 private String status;
 private String remark;
 private Date createTime;
 private Date updateTime;
 private BigDecimal creditsBalance;
 private Boolean unlimited;

}
