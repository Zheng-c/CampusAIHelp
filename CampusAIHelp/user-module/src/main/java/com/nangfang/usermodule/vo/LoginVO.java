package com.nangfang.usermodule.vo;

public class LoginVO {
    private String token;
    private Long userId;
    private String username;
    private String nickname;
    private String roleCode;

    public LoginVO() {
    }

    public LoginVO(String token, Long userId, String username, String nickname, String roleCode) {
        this.token = token;
        this.userId = userId;
        this.username = username;
        this.nickname = nickname;
        this.roleCode = roleCode;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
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

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }
}
