package com.nangfang.usermodule.service;

import com.nangfang.usermodule.dto.ChatMessageListDTO;
import com.nangfang.usermodule.dto.ChatSendDTO;
import com.nangfang.usermodule.dto.ChatSessionCreateDTO;
import com.nangfang.usermodule.dto.UserFeedBackDTO;
import com.nangfang.commonmodule.vo.ChatMessageVO;
import com.nangfang.usermodule.vo.ChatSendVO;
import com.nangfang.usermodule.vo.ChatSessionCreateVO;
import com.nangfang.usermodule.vo.ChatStreamEvent;
import reactor.core.publisher.Flux;

import java.util.List;

public interface UserChatService {
    ChatSessionCreateVO createSession(Long loginUserId, ChatSessionCreateDTO dto);

    ChatSendVO sendMessage(Long loginUserId, ChatSendDTO dto);

    /**
     * 【新增】流式发送提问：边生成边把 token 推给前端，前端断开即真实中断大模型请求。
     * 原同步方法 {@link #sendMessage} 保持不变，两条链路并存，方便回退和答辩演示对比。
     */
    Flux<ChatStreamEvent> sendMessageStream(Long loginUserId, ChatSendDTO dto);

    List<ChatMessageVO> getMessageList(Long loginUserId, ChatMessageListDTO dto);

    void feedback(UserFeedBackDTO dto);
}
