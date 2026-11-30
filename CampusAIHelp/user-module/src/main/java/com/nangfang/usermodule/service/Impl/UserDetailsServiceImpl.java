package com.nangfang.usermodule.service.Impl;

import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.entity.User;
import com.nangfang.usermodule.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserMapper userMapper;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userMapper.selectByUsername(username);

        if (user == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        return new LoginUser(
                user.getId(),
                user.getUsername(),
                user.getPassword(),   // 数据库里的 BCrypt 密文
                userMapper.selectRoleCode(user.getRoleId())
        );
    }
}