package com.nangfang.commonmodule.exception;

import com.nangfang.commonmodule.result.ResultCode;
import lombok.Data;
import lombok.Getter;


public class BusinessException extends RuntimeException{
    private Integer code;

    public BusinessException(ResultCode resultCode,String msg){
        super(msg);
        this.code = resultCode.getCode();
    }

    public BusinessException(ResultCode resultCode){
        super(resultCode.getMsg());
        this.code = resultCode.getCode();
    }

    public Integer getCode() {
        return code;
    }
}
