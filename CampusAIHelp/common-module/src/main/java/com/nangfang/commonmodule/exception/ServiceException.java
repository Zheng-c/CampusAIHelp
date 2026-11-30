package com.nangfang.commonmodule.exception;

/**
 * 业务自定义异常
 */
public class ServiceException extends RuntimeException{

    private Integer code;

    public ServiceException(Integer code, String msg) {
        super(msg);
        this.code = code;
    }

    public Integer getCode() {
        return code;
    }
}

