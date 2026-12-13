package com.agentforge.backend.config;

import static com.agentforge.backend.common.platform.Values.row;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.gateway.service.GatewayUpstreamException;

import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.servlet.http.HttpServletRequest;

@RestControllerAdvice(basePackages = "com.agentforge.backend.modules")
@Order(-100)
public class PlatformErrors {
    private static final Logger LOGGER = LoggerFactory.getLogger(PlatformErrors.class);

    @ExceptionHandler(PlatformException.class)
    public ResponseEntity<?> business(PlatformException e, HttpServletRequest r) {
        return ResponseEntity.status(e.status)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(
                        r.getRequestURI().startsWith("/v1/")
                                ? row(
                                        "error",
                                        e instanceof GatewayUpstreamException
                                                ? ((GatewayUpstreamException) e).error()
                                                : row(
                                                "message",
                                                e.getMessage(),
                                                "code",
                                                e.code,
                                                "type",
                                                e.code))
                                : ResponseResult.error(e.status, e.getMessage()));
    }

    @ExceptionHandler({
        IllegalArgumentException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class
    })
    public ResponseEntity<?> invalid(Exception e, HttpServletRequest r) {
        return business(PlatformException.bad("请求参数无效"), r);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<?> conflict(Exception e, HttpServletRequest r) {
        return business(new PlatformException(409, "CONFLICT", "记录已存在或数据不符合约束"), r);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> error(Exception e, HttpServletRequest r) {
        LOGGER.error("未处理异常 uri={} method={}", r.getRequestURI(), r.getMethod(), e);
        return business(new PlatformException(500, "INTERNAL_ERROR", "操作失败，请联系管理员"), r);
    }
}
