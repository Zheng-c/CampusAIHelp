package com.nangfang.commonmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nangfang.commonmodule.entity.UserChatMessage;
import com.nangfang.commonmodule.vo.ChatMessageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.springframework.data.repository.query.Param;

import java.util.List;

@Mapper
public interface UserChatMessageMapper extends BaseMapper<UserChatMessage> {

    @Select("select id,sender_type,content,feedback,knowledge_base_id,create_time " +
            "from user_chat_message where session_id = #{sessionId}")
    List<ChatMessageVO> selectBySessionId(Long sessionId);

    @Select("select * from user_chat_message where id = #{messageId}")
    UserChatMessage selectByMessageId(Long messageId);

    @Update("update user_chat_message set feedback = #{feedback} where id = #{messageId}")
    void updateFeedback(Integer feedback, Long messageId);

    @Select("SELECT id, session_id, sender_type, content, feedback, knowledge_base_id, create_time " +
            "FROM user_chat_message " +
            "WHERE session_id = #{sessionId} " +
            "ORDER BY create_time DESC " +
            "LIMIT #{limit}")
    List<UserChatMessage> selectRecentBySessionId(@Param("sessionId") Long sessionId,
                                                  @Param("limit") int limit);
}
