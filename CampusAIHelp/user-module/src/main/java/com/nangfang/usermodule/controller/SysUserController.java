package com.nangfang.usermodule.controller;

import com.nangfang.commonmodule.annotation.NoAuth;
import com.nangfang.commonmodule.contants.MessageConstant;
import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.usermodule.service.UserService;
import com.nangfang.usermodule.dto.LoginDTO;
import com.nangfang.usermodule.dto.RegisterDTO;
import com.nangfang.usermodule.vo.LoginVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system")
public class SysUserController {

    @Autowired
    private UserService userService;

    @NoAuth
    @PostMapping("/register")
    public Result register(@RequestBody RegisterDTO registerDTO){
        userService.register(registerDTO);
        return Result.success(MessageConstant.REGISTER_SUCCESS);
    }

    @NoAuth
    @PostMapping("/login")
    public Result login(@RequestBody LoginDTO loginDTO){
        LoginVO loginVO = userService.login(loginDTO);

        return Result.success(loginVO);
    }

    @PostMapping("/logout")
    public Result logout(@AuthenticationPrincipal LoginUser loginUser){
        userService.logout(loginUser.getUserId());
        return Result.success();
    }
}
