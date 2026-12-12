package com.agentforge.backend.modules.dashboard.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UserDashboardVo")
public class UserDashboardVo {
 private com.agentforge.backend.modules.credit.domain.vo.CreditVo credit;
 private List<UsageAggregateVo> trend;
 private List<UsageAggregateVo> byModel;

}
