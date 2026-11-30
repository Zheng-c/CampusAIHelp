package com.nangfang.commonmodule.result;

import lombok.Data;

import java.io.Serializable;

/**
 * 后端统一返回结果
 * @param <T>
 */
@Data
public class Result<T> implements Serializable {

    private Integer code; //编码：1成功，0和其它数字为失败
    private String msg; //错误信息
    private T data; //数据

    //成功，无返回数据 code=200
    public static <T> Result<T> success() {
        Result<T> result = new Result<T>();
        result.code = 200;
        result.msg = "操作成功";
        return result;
    }

    //成功，携带返回信息 code=200
    public static <T> Result<T> successMsg(String msg) {
        Result<T> result = new Result<T>();
        result.code = 200;
        result.msg = msg;
        return result;
    }

    //成功，携带返回数据 code=200
    public static <T> Result<T> success(T object) {
        Result<T> result = new Result<T>();
        result.data = object;
        result.code = 200;
        result.msg = "操作成功";
        return result;
    }

    //通用失败，code=500
    public static <T> Result<T> error(String msg) {
        Result result = new Result();
        result.msg = msg;
        result.code = 500;
        return result;
    }

    /**
     * 自定义错误码+消息，用于401、403这类业务状态码
     */
    public static <T> Result<T> build(Integer code, String msg, T data) {
        Result<T> result = new Result<>();
        result.code = code;
        result.msg = msg;
        result.data = data;
        return result;
    }

    public static <T> Result<T> fail(Integer code, String msg) {
        Result<T> result = new Result<>();
        result.setCode(code);
        result.setMsg(msg);
        return result;
    }

    public static <T> Result<T> build(Integer code, String msg) {
        return build(code, msg, null);
    }
}
