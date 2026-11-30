package com.nangfang.adminmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.UpdateUserDTO;
import com.nangfang.commonmodule.entity.User;
import com.nangfang.adminmodule.vo.UserVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.springframework.data.repository.query.Param;

@Mapper
public interface AdminUserMapper extends BaseMapper<User> {
    IPage<UserVO> selectAdminPage(IPage<UserVO> page, @Param("username") String username);

    @Select("select * from sys_user where username = #{username}")
    User getByUsername(String username);

    @Select("select * from sys_user where id = #{id}")
    User getById(Integer id);

    void AdminUpdateById(UpdateUserDTO updateUserDTO);

    @Update("update sys_user set password = #{resetDefaultPwd} where id = #{userId}")
    void updatePwdById(Integer userId, String resetDefaultPwd);

    @Update("update sys_user set status = #{status} where id = #{userId}")
    void adminUpdateStatusById(Integer userId, Integer status);
}
