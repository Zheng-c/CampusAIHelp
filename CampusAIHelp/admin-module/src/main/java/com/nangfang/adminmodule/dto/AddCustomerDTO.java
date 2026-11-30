package com.nangfang.adminmodule.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

public record AddCustomerDTO(
        @NotBlank(message = "用户名不能为空")
        String username,
        String password,
        String nickname,
        String phone

){
}
