package com.nangfang.adminmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nangfang.adminmodule.vo.ServiceTicketVO;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 【新增】客服端专用工单查询。
 *
 * 为什么不用现成的 IPage 分页：全项目没有注册 MyBatis-Plus 的 PaginationInnerInterceptor，
 * 用 IPage 拿到的 total 恒为 0。这里直接手写 LIMIT/OFFSET + 单独 count，
 * 返回真实的记录数和总数，前端分页条才能正常工作（不依赖任何全局配置）。
 */
@Mapper
public interface ServiceTicketMapper extends BaseMapper<UserServiceTicket> {

    /**
     * 客服看到的工单：排除草稿（-1，用户还没确认提交的不该被客服处理），按创建时间倒序。
     * status 传 null 表示全部。
     */
    List<ServiceTicketVO> selectServiceTicketPage(@Param("status") Integer status,
                                                  @Param("offset") Integer offset,
                                                  @Param("size") Integer size);

    long countServiceTicket(@Param("status") Integer status);
}
