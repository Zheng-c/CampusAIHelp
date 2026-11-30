package com.nangfang.adminmodule.dto;

public record UserListPageDTO(
        Integer pageNum,
        Integer pageSize,
        String username) {
}
