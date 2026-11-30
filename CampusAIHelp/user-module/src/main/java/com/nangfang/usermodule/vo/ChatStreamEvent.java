package com.nangfang.usermodule.vo;

import cn.hutool.json.JSONUtil;

/**
 * 【新增】流式对话（SSE）的事件载体。
 *
 * <p>只负责"事件名 + 数据"这一层抽象，让 Service 层不用依赖 WebFlux 的
 * {@code org.springframework.http.codec.ServerSentEvent}；
 * 由 Controller 在出口处统一转成 SSE 帧写给前端。</p>
 *
 * <p>事件约定：
 * <ul>
 *   <li>{@code delta} —— 大模型增量文本，data 形如 {@code {"text":"宿舍"}}；JSON 封装是为了
 *       避免回答里的换行符破坏 SSE 的 {@code data:} 分帧规则。</li>
 *   <li>{@code done}  —— 正常结束，data 是一个 {@link ChatSendVO} 的 JSON（含落库后的 messageId 等）。</li>
 *   <li>{@code error} —— 异常，data 形如 {@code {"msg":"..."}}；SSE 已经开始输出后不能再抛异常
 *       走全局异常处理器（那时响应头已是 text/event-stream，JSON 错误体写不出去），所以错误也必须用事件表达。</li>
 * </ul>
 *
 * @param event 事件名
 * @param data  事件数据（JSON 字符串）
 */
public record ChatStreamEvent(String event, String data) {

    public static ChatStreamEvent delta(String text) {
        return new ChatStreamEvent("delta", "{\"text\":" + JSONUtil.quote(text) + "}");
    }

    public static ChatStreamEvent done(String chatSendVOJson) {
        return new ChatStreamEvent("done", chatSendVOJson);
    }

    public static ChatStreamEvent error(String msg) {
        return new ChatStreamEvent("error",
                "{\"msg\":" + JSONUtil.quote(msg == null ? "服务异常" : msg) + "}");
    }
}
