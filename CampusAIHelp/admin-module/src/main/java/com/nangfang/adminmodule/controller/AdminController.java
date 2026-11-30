package com.nangfang.adminmodule.controller;



import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.AddCustomerDTO;
import com.nangfang.adminmodule.dto.UpdateUserDTO;
import com.nangfang.adminmodule.dto.UserListPageDTO;
import com.nangfang.adminmodule.service.AdminService;
import com.nangfang.commonmodule.result.Result;
import com.nangfang.adminmodule.vo.UserVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * @author zzs
 */
@RestController
@RequestMapping("/api/system")
public class AdminController {

    @Autowired
    private AdminService adminService;

//  分页展示用户数据
    @GetMapping("/admin/list")
    @PreAuthorize("hasRole('ADMIN')")
    public Result page(UserListPageDTO userListPageDTO){
        IPage<UserVO> page = adminService.page(userListPageDTO);
        return Result.success(page);
    }

//  新增客服
    @PostMapping("/admin/add")
    @PreAuthorize("hasRole('ADMIN')")
    public Result addUser(@Valid @RequestBody AddCustomerDTO addCustomerDTO){
        adminService.addUser(addCustomerDTO);
        return Result.success();
    }

//  管理员编辑用户信息
    @PutMapping("/admin/update")
    @PreAuthorize("hasRole('ADMIN')")
    public Result updateUser(@RequestBody UpdateUserDTO updateUserDTO){
        adminService.update(updateUserDTO);
        return Result.success();
    }

    @PutMapping("/admin/resetPwd/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result resetPwd(@PathVariable Integer userId){
        adminService.resetPwd(userId);
        return Result.success();
    }

    @PutMapping("/admin/status/{userId}/{status}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result updateStatus(Integer userId,Integer status){
        adminService.updateStatus(userId,status);
        return Result.success();
    }
}
