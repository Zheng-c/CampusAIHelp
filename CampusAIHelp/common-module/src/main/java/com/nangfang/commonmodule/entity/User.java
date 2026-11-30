package com.nangfang.commonmodule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName("sys_user")
public class User {

//  用户id
    @TableId(value="id", type = IdType.AUTO)
    private Long id;
//  登录账号
    private String username;
    private String password;
//  昵称
    private String nickname;
    private String phone;
//  权限标识
    private int roleId;
    private int status;
//  头像
    private String avatar;

//    public User() {
//    }
//
//    public User(Long id, String username, String password, String nickname, String phone, int roleId, int status, String avatar, LocalDateTime createTime, LocalDateTime updateTime) {
//        this.id = id;
//        this.username = username;
//        this.password = password;
//        this.nickname = nickname;
//        this.phone = phone;
//        this.roleId = roleId;
//        this.status = status;
//        this.avatar = avatar;
//        this.createTime = createTime;
//        this.updateTime = updateTime;
//    }
//
    private LocalDateTime createTime;
//
//    public String getUsername() {
//        return username;
//    }
//
//    public void setUsername(String username) {
//        this.username = username;
//    }
//
//    public String getPassword() {
//        return password;
//    }
//
//    public void setPassword(String password) {
//        this.password = password;
//    }
//
//    public String getNickname() {
//        return nickname;
//    }
//
//    public void setNickname(String nickname) {
//        this.nickname = nickname;
//    }
//
//    public String getPhone() {
//        return phone;
//    }
//
//    public void setPhone(String phone) {
//        this.phone = phone;
//    }
//
//    public int getRoleId() {
//        return roleId;
//    }
//
//    public void setRoleId(int roleId) {
//        this.roleId = roleId;
//    }
//
//    public int getStatus() {
//        return status;
//    }
//
//    public void setStatus(int status) {
//        this.status = status;
//    }
//
//    public String getAvatar() {
//        return avatar;
//    }
//
//    public void setAvatar(String avatar) {
//        this.avatar = avatar;
//    }
//
//    public LocalDateTime getCreateTime() {
//        return createTime;
//    }
//
//    public void setCreateTime(LocalDateTime createTime) {
//        this.createTime = createTime;
//    }
//
//    public LocalDateTime getUpdateTime() {
//        return updateTime;
//    }
//
//    public void setUpdateTime(LocalDateTime updateTime) {
//        this.updateTime = updateTime;
//    }

    private LocalDateTime updateTime;
}
