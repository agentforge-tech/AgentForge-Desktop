package com.agentforge.backend.modules.credit.domain.req;

import com.fasterxml.jackson.annotation.JsonAlias;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "CreditRecordPageQueryReq")
public class CreditRecordPageQueryReq {
    @JsonAlias("user_id")
    private Long userId;

    @JsonAlias("current_page")
    private Integer currentPage;

    @JsonAlias("page_size")
    private Integer pageSize;

    private String start;
    private String end;
    private String source;

    public void setPage(Integer page) {
        this.currentPage = page;
    }
}
