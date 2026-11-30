package com.nangfang.commonmodule.result;

/**
 * 统一响应状态码枚举
 *
 * 码段分配规范（便于扩展和排查）：
 *   200        成功
 *   400 ~ 499  HTTP 标准客户端错误
 *   500 ~ 599  HTTP 标准服务端错误
 *   1000 ~ 1999  用户模块业务错误
 *   2000 ~ 2999  知识库模块业务错误
 *   3000 ~ 3999  工单模块业务错误
 *   4000 ~ 4999  AI 模块业务错误
 *   9000+      通用业务错误
 */
public enum ResultCode {

    // ==================== 通用 ====================
    SUCCESS(200, "操作成功"),
    FAIL(500, "操作失败"),

    // ==================== HTTP 标准客户端错误 4xx ====================
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限访问"),
    NOT_FOUND(404, "资源不存在"),
    METHOD_NOT_ALLOWED(405, "请求方法不支持"),
    REQUEST_TIMEOUT(408, "请求超时"),
    TOO_MANY_REQUESTS(429, "请求过于频繁，请稍后重试"),

    // ==================== HTTP 标准服务端错误 5xx ====================
    INTERNAL_SERVER_ERROR(500, "服务器内部错误"),
    SERVICE_UNAVAILABLE(503, "服务暂时不可用"),
    GATEWAY_TIMEOUT(504, "网关超时"),

    // ==================== 用户模块 1xxx ====================
    USER_NOT_FOUND(1001, "用户不存在"),
    USER_PASSWORD_ERROR(1002, "用户名或密码错误"),
    USER_ALREADY_EXISTS(1003, "用户已存在"),
    USER_DISABLED(1004, "账号已被禁用"),
    USER_TOKEN_INVALID(1005, "登录令牌无效或已过期"),
    USER_TOKEN_MISSING(1006, "未携带登录令牌，请先登录"),
    USER_PERMISSION_DENIED(1007, "当前用户无操作权限"),
    USER_OLD_PASSWORD_ERROR(1008, "原密码错误"),
    USER_PHONE_EXISTS(1009, "手机号已被注册"),
    USER_EMAIL_EXISTS(1010, "邮箱已被注册"),

    // ==================== 知识库模块 2xxx ====================
    KNOWLEDGE_NOT_FOUND(2001, "知识条目不存在"),
    KNOWLEDGE_EMBEDDING_FAILED(2002, "知识向量化失败"),
    KNOWLEDGE_CATEGORY_NOT_FOUND(2003, "知识分类不存在"),
    KNOWLEDGE_CATEGORY_HAS_CHILDREN(2004, "该分类下存在子分类，无法删除"),
    KNOWLEDGE_CATEGORY_HAS_KNOWLEDGE(2005, "该分类下存在知识条目，无法删除"),
    KNOWLEDGE_DUPLICATE(2006, "知识条目已存在"),
    KNOWLEDGE_IMPORT_FAILED(2007, "知识批量导入失败"),

    // ==================== 工单模块 3xxx ====================
    TICKET_NOT_FOUND(3001, "工单不存在"),
    TICKET_STATUS_ERROR(3002, "工单状态异常，无法执行当前操作"),
    TICKET_NO_PERMISSION(3003, "无权操作该工单"),
    TICKET_ALREADY_CONFIRMED(3004, "该工单已提交，无法重复提交"),
    TICKET_ALREADY_CANCELLED(3005, "该工单已取消"),
    TICKET_CANNOT_CANCEL(3006, "该工单已提交，无法取消"),
    TICKET_GUEST_FORBIDDEN(3007, "游客暂不支持提交人工工单，请登录后重试"),
    TICKET_CREATE_FAILED(3008, "工单创建失败"),

    // ==================== AI 模块 4xxx ====================
    AI_SERVICE_ERROR(4001, "AI 服务调用异常，请稍后重试"),
    AI_EMBEDDING_ERROR(4002, "向量生成失败"),
    AI_CHAT_ERROR(4003, "对话服务异常"),
    AI_MODEL_UNAVAILABLE(4004, "AI 模型服务不可用"),
    AI_CONTEXT_TOO_LONG(4005, "上下文过长，请简化问题后重试"),
    AI_RATE_LIMIT(4006, "AI 服务调用过于频繁，请稍后重试"),

    // ==================== 通用业务错误 9xxx ====================
    PARAM_ERROR(9001, "参数校验失败"),
    OPERATION_FAILED(9002, "操作失败，请稍后重试"),
    DATA_NOT_EXIST(9003, "数据不存在"),
    DATA_ALREADY_EXIST(9004, "数据已存在"),
    REQUEST_ILLEGAL(9005, "非法请求"),
    REPEAT_SUBMIT(9006, "请勿重复提交"),
    FILE_UPLOAD_FAILED(9007, "文件上传失败"),
    FILE_TYPE_NOT_SUPPORTED(9008, "文件类型不支持"),
    FILE_SIZE_EXCEEDED(9009, "文件大小超出限制"),
    ;

    private final Integer code;
    private final String msg;

    ResultCode(Integer code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    public Integer getCode() {
        return code;
    }

    public String getMsg() {
        return msg;
    }

    /**
     * 根据 code 反查枚举
     */
    public static ResultCode fromCode(Integer code) {
        if (code == null) return null;
        for (ResultCode rc : values()) {
            if (rc.code.equals(code)) {
                return rc;
            }
        }
        return null;
    }
}