package com.nangfang.usermodule.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.usermodule.dto.LoginDTO;
import com.nangfang.usermodule.dto.RegisterDTO;
import com.nangfang.usermodule.dto.TicketDTO;
import com.nangfang.usermodule.vo.LoginVO;
import com.nangfang.commonmodule.vo.TicketVO;
import org.springframework.stereotype.Service;

@Service
public interface UserService {

    IPage<TicketVO> TicketList(TicketDTO ticketDTO);

    void register(RegisterDTO registerDTO);

    LoginVO login(LoginDTO loginDTO);

    void logout(Long userId);
}
