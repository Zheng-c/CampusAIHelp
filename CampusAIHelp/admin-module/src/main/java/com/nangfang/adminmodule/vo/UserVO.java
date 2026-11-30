package com.nangfang.adminmodule.vo;

import java.time.LocalDateTime;

public class UserVO {
    private Long id;
    private String username;
    private String nickname;
    private Integer roleId;
    private String roleCode;   // ★ 数据库表里没有，通过联表查出来
    private Integer status;
    private LocalDateTime createTime;

    public UserVO() {
    }

    public UserVO(Long id, String username, String nickname, Integer roleId, String roleCode, Integer status, LocalDateTime createTime) {
        this.id = id;
        this.username = username;
        this.nickname = nickname;
        this.roleId = roleId;
        this.roleCode = roleCode;
        this.status = status;
        this.createTime = createTime;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public Integer getRoleId() {
        return roleId;
    }

    public void setRoleId(Integer roleId) {
        this.roleId = roleId;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }
}