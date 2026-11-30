package com.nangfang.usermodule.mapper;


import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nangfang.commonmodule.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    @Select("select * from sys_user where username = #{username}")
    User selectByUsername(String username);

    @Select("select role_code from sys_role where id = #{roleId}")
    String selectRoleCode(int roleId);
}
