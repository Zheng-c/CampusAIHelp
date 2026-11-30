package com.nangfang.adminmodule.dto;

public record UpdateUserDTO(
        Integer id,
        Integer roleId,
        Integer status,
        String nickname,
        String phone
) {
}
