package com.agentforge.backend.modules.group.domain.req;

import com.fasterxml.jackson.annotation.JsonAlias;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "GroupPageQueryReq")
public class GroupPageQueryReq {
    @JsonAlias("current_page")
    private Integer currentPage;

    @JsonAlias("page_size")
    private Integer pageSize;

    private String keyword;
    private String status;

    public void setPage(Integer page) {
        this.currentPage = page;
    }
}
