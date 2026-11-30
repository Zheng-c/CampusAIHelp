package com.nangfang.usermodule.controller;

import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.utils.CurrentUserUtil;
import com.nangfang.usermodule.dto.ChatMessageListDTO;
import com.nangfang.usermodule.dto.ChatSendDTO;
import com.nangfang.usermodule.dto.ChatSessionCreateDTO;
import com.nangfang.usermodule.dto.UserFeedBackDTO;
import com.nangfang.usermodule.service.UserChatService;
import com.nangfang.commonmodule.vo.ChatMessageVO;
import com.nangfang.usermodule.vo.ChatSendVO;
import com.nangfang.usermodule.vo.ChatSessionCreateVO;
import jakarta.annotation.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/user/chat")
public class UserChatController {

    @Resource
    private UserChatService userChatService;

    /**
     * U1：新建聊天会话【游客/登录均可】
     * POST /api/user/chat/session/create
     */
    @PostMapping("/session/create")
    public Result<ChatSessionCreateVO> createSession(@RequestBody ChatSessionCreateDTO dto) {
        Long loginUserId = CurrentUserUtil.getUserId();
        ChatSessionCreateVO vo = userChatService.createSession(loginUserId, dto);
        return Result.success(vo);
    }

    /**
     * U2：发送提问，获取AI回答【游客/登录均可】
     * POST /api/user/chat/send
     *
     * <p>【保留说明】这是原来的"一次性返回整段回答"的同步接口，逻辑未做任何改动。
     * 新增的流式接口 U2S 是它的替代版本，前端目前走 U2S；
     * U2 仍然可用，便于回退、Postman 调试以及和流式效果做对比。</p>
     */
    @PostMapping("/send")
    public Result<ChatSendVO> sendMessage(@RequestBody ChatSendDTO dto) {
        Long loginUserId = CurrentUserUtil.getUserId();
        ChatSendVO vo = userChatService.sendMessage(loginUserId, dto);
        return Result.success(vo);
    }

    /**
     * U2S：【新增·流式】发送提问，以 SSE（text/event-stream）逐 token 返回 AI 回答。
     * POST /api/user/chat/send/stream
     *
     * <p>解决的问题：U2 要等整段回答生成完才响应，期间前端只能转圈；
     * 且用户点"停止生成"时后端无法提前结束，token 照样消耗。
     * 本接口把回答拆成事件流下发，客户端一断开连接，取消信号就会传回 WebClient，
     * 直接掐断到大模型的 HTTP 请求。</p>
     *
     * <p>事件约定（data 一律为 JSON 字符串，避免回答里的换行符破坏 SSE 的 data: 分帧）：
     * <ul>
     *   <li>{@code delta} — {@code {"text":"增量文本"}}</li>
     *   <li>{@code done}  — {@link ChatSendVO} 的 JSON，含落库后的 messageId / 游客下标</li>
     *   <li>{@code error} — {@code {"msg":"错误提示"}}，出现该事件表示本轮失败，不会有 done</li>
     * </ul>
     *
     * <p>游客与登录用户都可用：SecurityConfig 已对 {@code /api/user/chat/**} 放行，
     * 由 JwtAuthenticationFilter 按是否携带 Bearer token 区分身份，因此 SSE 无需额外配置。
     * 注意前端必须用 {@code fetch + ReadableStream} 读取（EventSource 不支持 POST）。</p>
     */
    @PostMapping(value = "/send/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
    public Flux<ServerSentEvent<String>> sendMessageStream(@RequestBody ChatSendDTO dto) {
        Long loginUserId = CurrentUserUtil.getUserId();
        return userChatService.sendMessageStream(loginUserId, dto)
                .map(evt -> ServerSentEvent.<String>builder(evt.data())
                        .event(evt.event())
                        .build());
    }

    /**
     * U3：获取会话历史消息【游客/登录均可】
     * GET /api/user/chat/message/list
     */
    @GetMapping("/message/list")
    public Result<List<ChatMessageVO>> getMessageList(ChatMessageListDTO dto) {
        Long loginUserId = CurrentUserUtil.getUserId();
        List<ChatMessageVO> voList = userChatService.getMessageList(loginUserId, dto);
        return Result.success(voList);
    }

    @PutMapping("/message/feedback")
    public Result feedback(@Valid @RequestBody UserFeedBackDTO dto) {
        userChatService.feedback(dto);
        return Result.successMsg("反馈提交成功");
    }


}
