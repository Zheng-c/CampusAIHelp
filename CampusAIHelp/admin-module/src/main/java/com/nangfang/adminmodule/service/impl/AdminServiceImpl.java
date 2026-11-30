package com.nangfang.adminmodule.service.impl;


import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.adminmodule.dto.AddCustomerDTO;
import com.nangfang.adminmodule.dto.UpdateUserDTO;
import com.nangfang.adminmodule.dto.UserListPageDTO;
import com.nangfang.adminmodule.mapper.AdminUserMapper;
import com.nangfang.adminmodule.service.AdminService;
import com.nangfang.commonmodule.contants.MessageConstant;
import com.nangfang.commonmodule.entity.User;
import com.nangfang.adminmodule.vo.UserVO;
import com.nangfang.commonmodule.properties.SystemUserProperties;
import org.springframework.beans.BeanUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminServiceImpl implements AdminService {

    private AdminUserMapper adminUserMapper;

    private SystemUserProperties systemUserProperties;

    private PasswordEncoder passwordEncoder;

    public AdminServiceImpl(AdminUserMapper adminUserMapper, SystemUserProperties systemUserProperties, PasswordEncoder passwordEncoder) {
        this.adminUserMapper = adminUserMapper;
        this.systemUserProperties = systemUserProperties;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public IPage<UserVO> page(UserListPageDTO userListPageDTO) {
        // 1. 构造分页对象
        Page<UserVO> page = new Page<>(userListPageDTO.pageNum(), userListPageDTO.pageSize());

        return adminUserMapper.selectAdminPage(page,userListPageDTO.username());
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void addUser(AddCustomerDTO addCustomerDTO) {
        User user = adminUserMapper.getByUsername(addCustomerDTO.username());
        if(user != null){
            throw new RuntimeException(MessageConstant.ALREADY_EXISTS);
        }

        user = new User();
        BeanUtils.copyProperties(addCustomerDTO,user);
        user.setStatus(1);
        user.setRoleId(2);
        final String encode = passwordEncoder.encode(addCustomerDTO.password());
        user.setPassword(encode);
        adminUserMapper.insert(user);
    }

    @Override
    public void update(UpdateUserDTO updateUserDTO) {
        User user = adminUserMapper.getById(updateUserDTO.id());
        if(user == null){
            throw new RuntimeException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
        adminUserMapper.AdminUpdateById(updateUserDTO);
    }

    @Override
    public void resetPwd(Integer userId) {
        User user = adminUserMapper.getById(userId);
        if(user == null){
            throw new RuntimeException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
        adminUserMapper.updatePwdById(userId,systemUserProperties.getResetDefaultPwd());
    }

    @Override
    public void updateStatus(Integer userId, Integer status) {
        User user = adminUserMapper.getById(userId);
        if(user == null){
            throw new RuntimeException(MessageConstant.ACCOUNT_NOT_FOUND);
        }

        adminUserMapper.adminUpdateStatusById(userId,status);
    }
}
