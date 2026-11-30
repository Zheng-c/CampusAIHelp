package com.nangfang.usermodule.service.Impl;

import cn.hutool.json.JSONUtil;
import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.dto.RagRetrieveDTO;
import com.nangfang.commonmodule.mcp.CampusMcpClient; // 【新增 2026-11-26】RAG 检索优先走 MCP
import com.nangfang.commonmodule.service.AiChatService;
import com.nangfang.commonmodule.service.RagRetrieveService;
import com.nangfang.usermodule.dto.*;
import com.nangfang.commonmodule.entity.UserChatMessage;
import com.nangfang.usermodule.entity.UserChatSession;
import com.nangfang.commonmodule.mapper.UserChatMessageMapper;
import com.nangfang.usermodule.mapper.UserChatSessionMapper;
import com.nangfang.usermodule.service.UserChatService;
import com.nangfang.commonmodule.vo.ChatMessageVO;
import com.nangfang.usermodule.vo.ChatSendVO;
import com.nangfang.usermodule.vo.ChatSessionCreateVO;
import com.nangfang.usermodule.vo.ChatStreamEvent;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message; // 【新增·多轮记忆】历史消息统一用 Spring AI 的 Message 承载
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.Collections; // 【新增·多轮记忆】游客无历史时返回空列表
import java.util.List;
import java.util.Map; // 【新增 2026-11-26】MCP 检索结果解析
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

@Slf4j // 【新增】流式接口需要打印中断/落库日志
@Service
public class UserChatServiceImpl implements UserChatService {

    @Resource
    private UserChatSessionMapper userChatSessionMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private RagRetrieveService ragRetrieveService;

    private UserChatMessageMapper userChatMessageMapper;


    private AiChatService aiChatService;

    // 【新增 2026-11-26】MCP 客户端：知识库检索优先通过 MCP 的 rag_search 完成
    private CampusMcpClient campusMcpClient;

    // 【修改 2026-11-26】原构造器（注释保留）：
    // public UserChatServiceImpl(RagRetrieveService ragRetrieveService, UserChatMessageMapper userChatMessageMapper, AiChatService aiChatService) {
    //     this.ragRetrieveService = ragRetrieveService;
    //     this.userChatMessageMapper = userChatMessageMapper;
    //     this.aiChatService = aiChatService;
    // }
    public UserChatServiceImpl(RagRetrieveService ragRetrieveService,
                               UserChatMessageMapper userChatMessageMapper,
                               AiChatService aiChatService,
                               CampusMcpClient campusMcpClient) {
        this.ragRetrieveService = ragRetrieveService;
        this.userChatMessageMapper = userChatMessageMapper;
        this.aiChatService = aiChatService;
        this.campusMcpClient = campusMcpClient;
    }

    /**
     * 【新增 2026-11-26】知识库检索：优先调用 MCP 的 rag_search 工具，
     * 服务不可用/未启用时自动降级为本地 RagRetrieveService（原链路）。
     */
    private List<RagItemDTO> retrieveRagItems(RagRetrieveDTO dto) {
        if (campusMcpClient != null && campusMcpClient.isEnabled()) {
            try {
                Map<String, Object> data = campusMcpClient.searchKnowledge(dto.getQueryText(), dto.getTopN());
                Object items = data.get("items");
                if (items instanceof List<?> itemList) {
                    return JSONUtil.toList(JSONUtil.parseArray(itemList), RagItemDTO.class);
                }
                log.warn("MCP rag_search 返回缺少 items 字段，回退本地检索");
            } catch (CampusMcpClient.McpUnavailableException e) {
                log.warn("MCP 检索不可用，回退本地检索：{}", e.getMessage());
            } catch (Exception e) {
                log.warn("MCP 检索异常，回退本地检索：{}", e.getMessage());
            }
        }
        // 【原链路保留】本地直接检索
        return ragRetrieveService.retrieve(dto);
    }

    // UUID‑V4正则
    private static final Pattern UUID_V4_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$");

    /**
     * 身份、参数统一校验
     */
    private void validateIdentityParam(Long loginUserId, Long sessionId, String visitorSessionId) {
        // 参数互斥
        if (sessionId != null && visitorSessionId != null) {
            throw new RuntimeException("参数冲突，不能同时传入登录会话和游客会话ID");
        }
        if (sessionId == null && visitorSessionId == null) {
            throw new RuntimeException("会话标识不能为空");
        }

        if (loginUserId != null) {
            // 已登录用户：禁止游客id
            if (visitorSessionId != null) {
                throw new RuntimeException("已登录用户不可使用游客会话标识");
            }
            // 校验session是否属于当前登录用户
            UserChatSession session = userChatSessionMapper.selectById(sessionId);
            if(session == null || !session.getUserId().equals(loginUserId)){
                throw new RuntimeException("越权访问");
            }
        } else {
            // 游客：禁止sessionId，校验UUID格式
            if (sessionId != null) {
                throw new RuntimeException("游客不允许使用登录会话ID");
            }
            if(!UUID_V4_PATTERN.matcher(visitorSessionId).matches()){
                throw new RuntimeException("非法的游客会话ID");
            }
        }
    }

    @Override
    public ChatSessionCreateVO createSession(Long loginUserId, ChatSessionCreateDTO chatSessionCreateDTO) {
        ChatSessionCreateVO vo = new ChatSessionCreateVO();
        if(loginUserId != null){
            // 登录用户：数据库新建会话
            UserChatSession session = new UserChatSession();
            session.setUserId(loginUserId);
            session.setSessionType(1);
            session.setStatus(1);
            // mybatis‑plus insert
            userChatSessionMapper.insert(session);
            vo.setSessionId(session.getId());
            vo.setVisitorSessionId(null);
        }else{
            // 游客：只校验前端传入UUID，不写数据库
            String vid = chatSessionCreateDTO.getVisitorSessionId();
            if(!UUID_V4_PATTERN.matcher(vid).matches()){
                throw new RuntimeException("非法游客会话ID");
            }
            vo.setSessionId(null);
            vo.setVisitorSessionId(vid);
            // Redis初始化hash key，设置24h TTL
            String sessionKey = "chat:visitor:session:" + vid;
            stringRedisTemplate.opsForHash().put(sessionKey,"createTime",String.valueOf(System.currentTimeMillis()));
            stringRedisTemplate.expire(sessionKey, java.time.Duration.ofHours(24));
        }
        return vo;
    }

    @Override
    public ChatSendVO sendMessage(Long loginUserId, ChatSendDTO chatSendDTO) {
        // 参数身份校验
        validateIdentityParam(loginUserId, chatSendDTO.getSessionId(), chatSendDTO.getVisitorSessionId());

        // =========1. RAG检索知识库，拿到上下文context、命中的知识库id========
        RagRetrieveDTO ragRetrieveDTO = new RagRetrieveDTO();
        ragRetrieveDTO.setQueryText(chatSendDTO.getQuestion());
        ragRetrieveDTO.setTopN(10);
        // 【修改 2026-11-26】检索改为优先走 MCP（rag_search），失败自动回退本地；原代码（注释保留）：
        // List<RagItemDTO> ragList = ragRetrieveService.retrieve(ragRetrieveDTO);
        List<RagItemDTO> ragList = retrieveRagItems(ragRetrieveDTO);
         String context = ragRetrieveService.buildContext(ragList);
         Long hitKbId = ragList.isEmpty() ? null : ragList.get(0).getKbBaseId();


        // =========2. 调用大模型============
        String aiAnswer = aiChatService.chat(chatSendDTO.getSessionId(), context, chatSendDTO.getQuestion());

        // =========3. 根据登录/游客分支，保存消息，组装返回VO============
        ChatSendVO vo = new ChatSendVO();
        if(loginUserId != null){
            // 登录用户：保存MySQL消息
            UserChatMessage userMsg = new UserChatMessage();
            userMsg.setSessionId(chatSendDTO.getSessionId());
            userMsg.setContent(chatSendDTO.getQuestion());
//          todo 暂时写死为null，后期有反馈功能再加上
            userMsg.setFeedback(null);
            userMsg.setKnowledgeBaseId(hitKbId);
            userMsg.setSenderType(1);
            userChatMessageMapper.insert(userMsg);
            UserChatMessage aiMsg = new UserChatMessage();
//          保存ai信息
            aiMsg.setSessionId(chatSendDTO.getSessionId());
            aiMsg.setContent(aiAnswer);
            aiMsg.setKnowledgeBaseId(hitKbId);
            aiMsg.setSenderType(2);
            int userChatMessageId = userChatMessageMapper.insert(aiMsg);
            vo.setMessageId((long) userChatMessageId);
        }else{
            // 游客：保存到Redis List
            String msgKey = "chat:visitor:msg:" + chatSendDTO.getVisitorSessionId();

            // 1、保存用户提问消息
            VisitorChatMsg visitorUserMsg = new VisitorChatMsg(1, chatSendDTO.getQuestion(), hitKbId);
            String userJson = JSONUtil.toJsonStr(visitorUserMsg);
            Long userIndex = stringRedisTemplate.opsForList().rightPush(msgKey, userJson);

            // 2、保存AI回复消息
            VisitorChatMsg visitorAiMsg = new VisitorChatMsg(2, aiAnswer, hitKbId);
            String aiJson = JSONUtil.toJsonStr(visitorAiMsg);
            Long aiIndex = stringRedisTemplate.opsForList().rightPush(msgKey, aiJson);

            // 设置整个游客会话消息key的过期时间：24小时
            stringRedisTemplate.expire(msgKey, 24, TimeUnit.HOURS);

            vo.setMessageId(null);
            // 返回AI这条消息对应的下标给前端（aiIndex）
            vo.setVisitorMessageIndex(aiIndex);
        }
        vo.setAiAnswer(aiAnswer);
        vo.setKnowledgeBaseId(hitKbId);
        return vo;
    }

    /**
     * 【新增·流式版】发送提问，以 SSE 事件流返回。
     *
     * <p>和上面的 {@link #sendMessage} 相比，业务步骤完全一致（身份校验 → RAG 检索 → 调大模型 → 落库），
     * 唯一区别是把"一次性拿到整段回答"换成"逐 token 推给前端"，因此：
     * <ol>
     *   <li>前端能边生成边显示，首字延迟从"整段生成完"提前到"第一个 token"；</li>
     *   <li>前端点"停止生成"会关闭 HTTP 连接，取消信号沿 Reactor 传回 WebClient，
     *       真正断开到大模型的请求，后续 token 不再产生、不再计费；</li>
     *   <li>因为响应头已经是 {@code text/event-stream}，异常不能再交给
     *       {@code GlobalExceptionHandler}（JSON 错误体写不进 SSE），
     *       所以本方法全程不抛异常，一律用 {@code error} 事件告知前端。</li>
     * </ol>
     *
     * <p>落库策略：正常生成完毕才把"提问 + 完整回答"写库；
     * 用户中途打断则把"提问 + 已生成的部分回答"写库（与主流 AI 工具一致）；
     * 一个 token 都没生成就打断，则整轮不落库，避免历史里出现空回答。</p>
     */
    @Override
    public Flux<ChatStreamEvent> sendMessageStream(Long loginUserId, ChatSendDTO chatSendDTO) {
        // =====1. 参数身份校验（与原同步接口同一套逻辑，只是改为事件返回）=====
        try {
            validateIdentityParam(loginUserId, chatSendDTO.getSessionId(), chatSendDTO.getVisitorSessionId());
        } catch (RuntimeException e) {
            return Flux.just(ChatStreamEvent.error(e.getMessage()));
        }

        // =====2. 【新增·多轮记忆】加载本轮的历史对话=====
        // 【修复说明】游客的 sessionId 恒为 null，原来 AiChatService 里 "sessionId==null 就不带历史"，
        // 导致游客每一轮都是全新的单轮请求：模型看不到自己上一轮问过"需要我帮你创建工单吗？"，
        // 用户回"好的/现在创建吧"就被当成新问题，表现成"答应了建单转头就忘"。
        // 这里统一把历史读出来（登录→MySQL，游客→Redis），后面检索和生成都用它。
        List<Message> historyMessages = loadHistoryForPrompt(loginUserId, chatSendDTO);

        // =====3. RAG 检索知识库，拿到上下文 context、命中的知识库id=====
        // 这一步必须保持同步：上下文要先拼进提示词才能开始生成，且检索本身是毫秒级。
        String context;
        Long hitKbId;
        try {
            if (aiChatService.shouldSkipKnowledge(historyMessages, chatSendDTO.getQuestion())) {
                // 用户只是回了"好的""宿舍维修"这类承接上一轮的话，拿它检索必然捞回不相关片段，
                // 而提示词要求"严格基于知识库上下文回答"，会把模型带偏成"回答这段噪声"
                // 而不是"执行上一轮约定的动作"。所以本轮直接不注入知识库上下文。
                context = "";
                hitKbId = null;
                log.info("本轮判定为承接上一轮的短消息，跳过知识库检索: {}", chatSendDTO.getQuestion());
            } else {
                RagRetrieveDTO ragRetrieveDTO = new RagRetrieveDTO();
                // 【新增·多轮记忆】短追问（如"宿舍维修"）会被拼上上一个用户问题再检索，见 buildRetrievalQuery
                ragRetrieveDTO.setQueryText(aiChatService.buildRetrievalQuery(historyMessages, chatSendDTO.getQuestion()));
                ragRetrieveDTO.setTopN(10);
                // 【修改 2026-11-26】检索改为优先走 MCP（rag_search），失败自动回退本地；原代码（注释保留）：
                // List<RagItemDTO> ragList = ragRetrieveService.retrieve(ragRetrieveDTO);
                List<RagItemDTO> ragList = retrieveRagItems(ragRetrieveDTO);
                context = ragRetrieveService.buildContext(ragList);
                hitKbId = ragList.isEmpty() ? null : ragList.get(0).getKbBaseId();
            }
        } catch (Exception e) {
            log.error("流式对话 RAG 检索失败, question={}", chatSendDTO.getQuestion(), e);
            return Flux.just(ChatStreamEvent.error("知识库检索失败，请稍后重试"));
        }

        // =====4. 逐 token 下发，同时缓存全文用于结束时落库=====
        // StringBuffer 而非 StringBuilder：写（doOnNext，大模型响应线程）和读（doOnCancel，容器线程）不在同一线程。
        StringBuffer answerBuf = new StringBuffer();
        // 保证"完成落库"和"取消落库"只会真正执行其中一个
        AtomicBoolean persisted = new AtomicBoolean(false);

        Flux<ChatStreamEvent> deltaEvents = aiChatService
                // 【修改·多轮记忆】原来传的是 chatSendDTO.getSessionId()（游客恒为 null → 无历史），
                // 现在传上面读好的 historyMessages
                .chatStream(historyMessages, context, chatSendDTO.getQuestion())
                .doOnNext(answerBuf::append)
                .map(ChatStreamEvent::delta);

        return deltaEvents
                // 落库是 JDBC / Redis 阻塞操作，切到 boundedElastic 线程池，避免占用大模型响应的 IO 线程
                .publishOn(Schedulers.boundedElastic())
                .concatWith(Flux.defer(() -> {
                    if (!persisted.compareAndSet(false, true)) {
                        return Flux.empty();
                    }
                    // 【落库必须兜底】SSE 已经在往外写了，这里再抛异常既进不了全局异常处理器，
                    // 也会把异常甩到 Reactor 的 onError 上，最后由 Tomcat 走 /error 派发（而 /error 未放行，
                    // 会额外冒出一个 403 的 AccessDeniedException 噪声）。所以自己吞掉并转成 error 事件。
                    try {
                        ChatSendVO vo = persistStreamExchange(loginUserId, chatSendDTO, answerBuf.toString(), hitKbId, false);
                        return Flux.just(ChatStreamEvent.done(JSONUtil.toJsonStr(vo)));
                    } catch (Exception e) {
                        log.error("流式对话落库失败, sessionId={}, visitorSessionId={}",
                                chatSendDTO.getSessionId(), chatSendDTO.getVisitorSessionId(), e);
                        return Flux.just(ChatStreamEvent.error("回答已生成，但保存聊天记录失败，请稍后重试"));
                    }
                }))
                // 客户端断开（点"停止生成"、关页面）时触发：Spring MVC 会取消订阅，这里补存已生成的部分
                .doOnCancel(() -> {
                    if (!persisted.compareAndSet(false, true)) {
                        return;
                    }
                    String partial = answerBuf.toString();
                    if (partial.isBlank()) {
                        log.info("流式对话被打断且无输出，本轮不落库, sessionId={}", chatSendDTO.getSessionId());
                        return;
                    }
                    log.info("流式对话被用户打断，保存部分回答 {} 字", partial.length());
                    // 同上：取消信号之后已经没有下游可以接收事件了，这里只记录日志，绝不把异常抛出去
                    try {
                        persistStreamExchange(loginUserId, chatSendDTO, partial, hitKbId, true);
                    } catch (Exception e) {
                        log.error("流式对话中断后保存部分回答失败, sessionId={}, visitorSessionId={}",
                                chatSendDTO.getSessionId(), chatSendDTO.getVisitorSessionId(), e);
                    }
                });
    }

    /**
     * 【新增·多轮记忆】读取本轮之前的历史对话（旧→新），登录用户查 MySQL，游客读 Redis。
     *
     * <p>为什么写在这里而不是 AiChatService 里：游客消息的 Redis 键格式（{@code chat:visitor:msg:<vid>}）
     * 和 {@link VisitorChatMsg} 这个结构都属于 user-module 的存储细节，common-module 的
     * {@code AiChatService} 不应该知道它们；这里读好之后统一交给
     * {@code aiChatService.toHistoryMessage/buildHistoryMessages} 做映射和截断。</p>
     *
     * <p>读历史失败不影响本轮对话，降级成"无历史"继续回答，避免因为一次 Redis 抖动整个聊天不可用。</p>
     */
    private List<Message> loadHistoryForPrompt(Long loginUserId, ChatSendDTO chatSendDTO) {
        try {
            if (loginUserId != null) {
                List<UserChatMessage> rows = userChatMessageMapper.selectRecentBySessionId(
                        chatSendDTO.getSessionId(), AiChatService.HISTORY_WINDOW_SIZE);
                return aiChatService.buildHistoryMessages(rows);
            }
            String redisKey = "chat:visitor:msg:" + chatSendDTO.getVisitorSessionId();
            // Redis List 本身就是按时间 rightPush 的，取末尾 N 条即为最近历史，顺序已经是旧→新
            List<String> jsonList = stringRedisTemplate.opsForList()
                    .range(redisKey, -AiChatService.HISTORY_WINDOW_SIZE, -1);
            if (jsonList == null || jsonList.isEmpty()) {
                return Collections.emptyList();
            }
            List<Message> messages = new ArrayList<>();
            for (String json : jsonList) {
                VisitorChatMsg visitorMsg = JSONUtil.toBean(json, VisitorChatMsg.class);
                Message historyMessage = aiChatService.toHistoryMessage(
                        visitorMsg.getSenderType(), visitorMsg.getContent());
                if (historyMessage != null) {
                    messages.add(historyMessage);
                }
            }
            return messages;
        } catch (Exception e) {
            log.error("加载历史对话失败，本轮按无历史继续, sessionId={}, visitorSessionId={}",
                    chatSendDTO.getSessionId(), chatSendDTO.getVisitorSessionId(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 【新增】流式对话的落库逻辑。
     *
     * <p>刻意没有复用 {@link #sendMessage} 里的落库代码，也不去改动那段已验证的同步逻辑，
     * 而是单独实现一份，差别只有一处：登录用户的 messageId 取 {@code aiMsg.getId()}。
     * 原同步方法里写的是 {@code vo.setMessageId((long) userChatMessageMapper.insert(aiMsg))}，
     * 而 MyBatis-Plus 的 insert 返回的是<b>影响行数</b>（恒为 1），不是主键，
     * 所以老接口的 messageId 一直返回 1；这里按正确写法取实体回填的主键。</p>
     *
     * @param interrupted 是否为用户中断产生的部分回答（仅用于日志）
     * @return 与同步接口同构的 ChatSendVO，放进 SSE 的 done 事件
     */
    private ChatSendVO persistStreamExchange(Long loginUserId, ChatSendDTO chatSendDTO,
                                             String aiAnswer, Long hitKbId, boolean interrupted) {
        ChatSendVO vo = new ChatSendVO();
        if (loginUserId != null) {
            UserChatMessage userMsg = new UserChatMessage();
            userMsg.setSessionId(chatSendDTO.getSessionId());
            userMsg.setContent(chatSendDTO.getQuestion());
            userMsg.setFeedback(null);
            userMsg.setKnowledgeBaseId(hitKbId);
            userMsg.setSenderType(1);
            userChatMessageMapper.insert(userMsg);

            UserChatMessage aiMsg = new UserChatMessage();
            aiMsg.setSessionId(chatSendDTO.getSessionId());
            aiMsg.setContent(aiAnswer);
            aiMsg.setKnowledgeBaseId(hitKbId);
            aiMsg.setSenderType(2);
            userChatMessageMapper.insert(aiMsg);
            vo.setMessageId(aiMsg.getId());
        } else {
            String msgKey = "chat:visitor:msg:" + chatSendDTO.getVisitorSessionId();
            Long userIndex = stringRedisTemplate.opsForList().rightPush(msgKey,
                    JSONUtil.toJsonStr(new VisitorChatMsg(1, chatSendDTO.getQuestion(), hitKbId)));
            Long aiIndex = stringRedisTemplate.opsForList().rightPush(msgKey,
                    JSONUtil.toJsonStr(new VisitorChatMsg(2, aiAnswer, hitKbId)));
            stringRedisTemplate.expire(msgKey, 24, TimeUnit.HOURS);
            vo.setMessageId(null);
            vo.setVisitorMessageIndex(aiIndex);
        }
        vo.setAiAnswer(aiAnswer);
        vo.setKnowledgeBaseId(hitKbId);
        log.info("流式对话落库完成，中断={} , hitKbId={}", interrupted, hitKbId);
        return vo;
    }

    @Override
    public List<ChatMessageVO> getMessageList(Long loginUserId, ChatMessageListDTO chatMessageListDTO) {        validateIdentityParam(loginUserId, chatMessageListDTO.getSessionId(), chatMessageListDTO.getVisitorSessionId());
//          游客模式：查询redis，反序列化json
        if(loginUserId == null){
            //游客：读取redis
            String visitorSessionId = chatMessageListDTO.getVisitorSessionId();
            String redisKey = "chat:visitor:msg:" + visitorSessionId;
            List<String> jsonStrList = stringRedisTemplate.opsForList().range(redisKey,0,-1);
            List<ChatMessageVO> resultList = new ArrayList<>();
            if(jsonStrList != null && !jsonStrList.isEmpty()){
                for(String jsonItem : jsonStrList){
                    VisitorChatMsg visitorMsg = JSONUtil.toBean(jsonItem, VisitorChatMsg.class);
                    ChatMessageVO vo = new ChatMessageVO();
                    vo.setSenderType(visitorMsg.getSenderType());
                    vo.setContent(visitorMsg.getContent());
                    vo.setId(null);
                    resultList.add(vo);
                }
            }
            return resultList;
        }
        // 登录：查MySQL消息表；游客：读取Redis List，解析json转为VO返回
        List<ChatMessageVO> userChatMessageList = userChatMessageMapper.selectBySessionId(chatMessageListDTO.getSessionId());
        return userChatMessageList;
    }

    @Override
    public void feedback(UserFeedBackDTO dto) {
        UserChatMessage userChatMessage = userChatMessageMapper.selectByMessageId(dto.getMessageId());
        if(userChatMessage == null){
            new RuntimeException("该会话不存在");
            return;
        }

        userChatMessageMapper.updateFeedback(dto.getFeedback(),dto.getMessageId());
    }
}
