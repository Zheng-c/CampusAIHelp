package com.nangfang.adminmodule.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.AddCustomerDTO;
import com.nangfang.adminmodule.dto.UpdateUserDTO;
import com.nangfang.adminmodule.dto.UserListPageDTO;
import com.nangfang.adminmodule.vo.UserVO;




public interface AdminService {
    IPage<UserVO> page(UserListPageDTO userListPageDTO);

    void addUser(AddCustomerDTO addCustomerDTO);

    void update(UpdateUserDTO updateUserDTO);

    void resetPwd(Integer userId);

    void updateStatus(Integer userId, Integer status);
}
