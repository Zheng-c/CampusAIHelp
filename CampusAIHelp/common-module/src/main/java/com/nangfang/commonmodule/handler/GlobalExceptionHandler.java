package com.nangfang.commonmodule.handler;

import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 捕获自定义业务异常
     */
    @ExceptionHandler(ServiceException.class)
    public Result<?> handleServiceException(ServiceException e) {
        log.error("业务异常：{}", e.getMessage(), e);
        return Result.fail(e.getCode(), e.getMessage());
    }

    /**
     * 处理 @Valid 参数校验异常（JSON请求体校验）
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<?> handleValidException(MethodArgumentNotValidException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null ? fieldError.getDefaultMessage() : "参数非法";
        log.error("参数校验失败：{}", message);
        return Result.fail(400, message);
    }

    /**
     * 处理 form / url参数绑定校验异常
     */
    @ExceptionHandler(BindException.class)
    public Result<?> handleBindException(BindException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null ? fieldError.getDefaultMessage() : "参数非法";
        log.error("参数绑定校验失败：{}", message);
        return Result.fail(400, message);
    }

    /**
     * 捕获大模型调用异常（AI推理超时/连接失败）
     */
    @ExceptionHandler(RuntimeException.class)
    public Result<?> handleRuntimeException(RuntimeException e) {
        log.error("运行时异常：{}", e.getMessage(), e);
        String msg = e.getMessage();
        // 识别AI相关报错，返回友好提示
        if(msg.contains("Qwen") || msg.contains("模型") || msg.contains("timeout")){
            return Result.fail(500, "AI服务繁忙，请稍后重试");
        }
        return Result.fail(500, "服务器内部错误");
    }

    /**
     * 兜底捕获所有未知异常
     */
    @ExceptionHandler(Exception.class)
    public Result<?> handleException(Exception e) {
        log.error("系统未知异常：{}", e.getMessage(), e);
        return Result.fail(500, "系统异常，请联系管理员");
    }
}
