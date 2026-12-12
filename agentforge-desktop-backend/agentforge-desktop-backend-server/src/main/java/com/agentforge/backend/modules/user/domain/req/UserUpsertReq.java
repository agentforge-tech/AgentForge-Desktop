package com.agentforge.backend.modules.user.domain.req;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UserUpsertReq")
public class UserUpsertReq {
 private Long id;
 private String username;
 @JsonAlias("display_name")
 private String displayName;
 private String status;
 private String remark;
 private String password;
 @JsonAlias("initial_credits")
 private BigDecimal initialCredits;
 private Integer unlimited;

}
