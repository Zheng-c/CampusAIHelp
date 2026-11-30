package com.nangfang.usermodule.service.Impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.commonmodule.contants.MessageConstant;
import com.nangfang.commonmodule.mapper.UserServiceTicketMapper;
import com.nangfang.commonmodule.security.JwtUtil;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.utils.CurrentUserUtil;
import com.nangfang.commonmodule.utils.RedisUtil;
import com.nangfang.usermodule.dto.LoginDTO;
import com.nangfang.usermodule.dto.TicketDTO;
import com.nangfang.usermodule.mapper.UserMapper;
import com.nangfang.usermodule.service.UserService;
import com.nangfang.usermodule.dto.RegisterDTO;
import com.nangfang.commonmodule.entity.User;
import com.nangfang.usermodule.vo.LoginVO;
import com.nangfang.commonmodule.vo.TicketVO;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static com.nangfang.commonmodule.contants.MessageConstant.ALREADY_EXISTS;

@Service
public class UserServiceImpl implements UserService {


    private final AuthenticationManager authenticationManager;

    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private UserServiceTicketMapper userServiceTicketMapper;

    public UserServiceImpl(AuthenticationManager authenticationManager, UserMapper userMapper, RedisUtil redisUtil) {
        this.authenticationManager = authenticationManager;
        this.userMapper = userMapper;
        this.redisUtil = redisUtil;
    }
    private RedisUtil redisUtil;

    @Override
    public IPage<TicketVO> TicketList(TicketDTO ticketDTO) {
        Page<TicketVO> page = new Page<>(ticketDTO.getPageNum(), ticketDTO.getPageSize());
        final Long userId = CurrentUserUtil.getUserId();
        return userServiceTicketMapper.selectUserTicketPage(page,userId);
    }

    //  用户注册
    @Override
    public void register(RegisterDTO registerDTO) {
        User user = userMapper.selectByUsername(registerDTO.getUsername());
        if(user != null){
            throw new RuntimeException(ALREADY_EXISTS);
        }
        User realUser = new User();
        BeanUtils.copyProperties(registerDTO,realUser);
        realUser.setRoleId(1);
        realUser.setStatus(1);
        realUser.setCreateTime(LocalDateTime.now());
        realUser.setUpdateTime(LocalDateTime.now());

//      加密用户密码
        final String encode = passwordEncoder.encode(registerDTO.getPassword());
        realUser.setPassword(encode);
        userMapper.insert(realUser);
    }



    //   用户登录
    @Override
    public LoginVO login(LoginDTO loginDTO) {

        // 1. 交给 AuthenticationManager 校验
        // 这一步会去调 UserDetailsServiceImpl 查用户，自动比对密码
        // 如果用户名不存在或密码错误，会直接抛出 AuthenticationException
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginDTO.getUsername(), loginDTO.getPassword())
        );

        // 2. 从 principal 拿到 LoginUser
        LoginUser loginUser = (LoginUser) auth.getPrincipal();

        // 3. 生成 JWT
        String token = JwtUtil.generateToken(
                loginUser.getUserId(),
                loginUser.getUsername(),
                loginUser.getRoleCode()
        );

        // 4. 封装 LoginVO（可以补充昵称等额外信息，可能还得查一次表）
        LoginVO loginVO = new LoginVO();
        loginVO.setUserId(loginUser.getUserId());
        loginVO.setUsername(loginUser.getUsername());
        loginVO.setRoleCode(loginUser.getRoleCode());
        loginVO.setToken(token);

//         如果 LoginUser 里没有昵称，这里再用 userId 去 userMapper 查一下
         User user = userMapper.selectById(loginUser.getUserId());
         loginVO.setNickname(user.getNickname());

        // 5. 存入 Redis (保留你原来的逻辑)
        redisUtil.set("campus:user:token:" + loginUser.getUserId(), token, 2, TimeUnit.HOURS);

        return loginVO;
    }

    @Override
    public void logout(Long userId) {
        final Object token = redisUtil.get("campus:user:token:" + userId);
        if (token == null){
            throw new RuntimeException(MessageConstant.USER_NOT_LOGIN);
        }

        redisUtil.delete("campus:user:token:" + userId);
    }


}
