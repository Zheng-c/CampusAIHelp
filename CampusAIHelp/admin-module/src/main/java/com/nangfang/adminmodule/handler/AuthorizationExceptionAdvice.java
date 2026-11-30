package com.nangfang.adminmodule.handler;

import com.nangfang.commonmodule.result.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 【新增】@PreAuthorize 角色拦截的异常出口。
 *
 * 为什么单独建一个 advice 而不改 GlobalExceptionHandler：
 * GlobalExceptionHandler 里没有 AccessDeniedException 的处理器，被拦的人会落到
 * RuntimeException 分支，看到的是 500「服务器内部错误」而不是 403 无权限。
 * Spring 选择处理器时按异常类型精确匹配，本类的 AccessDeniedException 处理器
 * 比 GlobalExceptionHandler 的 RuntimeException 更具体，会自动优先命中，互不冲突。
 */
@RestControllerAdvice
public class AuthorizationExceptionAdvice {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationExceptionAdvice.class);

    @ExceptionHandler(AccessDeniedException.class)
    public Result<?> handleAccessDenied(AccessDeniedException e) {
        log.warn("无权限访问被拦截：{}", e.getMessage());
        return Result.fail(403, "无权限访问该接口");
    }
}
