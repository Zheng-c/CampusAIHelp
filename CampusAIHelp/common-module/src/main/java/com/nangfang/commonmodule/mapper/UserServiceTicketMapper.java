package com.nangfang.commonmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.vo.TicketVO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserServiceTicketMapper extends BaseMapper<UserServiceTicket> {
    IPage<TicketVO> selectUserTicketPage(Page<TicketVO> page, Long userId);
}
