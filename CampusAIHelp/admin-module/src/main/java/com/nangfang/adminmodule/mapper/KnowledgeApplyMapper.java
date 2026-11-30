package com.nangfang.adminmodule.mapper;

import com.nangfang.adminmodule.vo.KnowledgeApplyVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 【新增】知识入库申请的查询。
 *
 * 申请本体就是 sys_knowledge_base 里一条 status=2（待审核）的记录，
 * 申请人/来源工单/驳回理由这些「审批痕迹」记在 sys_knowledge_log 里，
 * 所以这里只做一个把两张表拼起来的只读视图，不需要新建任何表。
 *
 * 分页仍然手写 LIMIT/OFFSET + 单独 count：全项目没有注册
 * PaginationInnerInterceptor，用 IPage 拿到的 total 恒为 0。
 */
@Mapper
public interface KnowledgeApplyMapper {

    /**
     * @param state       申请状态：0 待审核 / 1 已入库 / 2 已驳回，null = 全部
     * @param keyword     按标准问题模糊搜索，可空
     * @param applyUserId 只看某个客服提交的，可空（管理员看全部）
     */
    List<KnowledgeApplyVO> selectApplyPage(@Param("state") Integer state,
                                          @Param("keyword") String keyword,
                                          @Param("applyUserId") Long applyUserId,
                                          @Param("offset") Integer offset,
                                          @Param("size") Integer size);

    long countApply(@Param("state") Integer state,
                    @Param("keyword") String keyword,
                    @Param("applyUserId") Long applyUserId);

    /** 提交前查重：同一个标准问题是否已经在待审核队列里（返回条数） */
    long countPendingByQuestion(@Param("question") String question);

    /**
     * 【新增 2026-11-08 防臃肿方案A】找「同问题、最后一步是驳回」的停用行，
     * 重新提交时复用它的 id 而不是新建行；管理员主动停用的知识不算（返回 null）。
     */
    Long selectRejectedByQuestion(@Param("question") String question);
}
