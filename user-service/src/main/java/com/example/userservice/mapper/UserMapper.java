package com.example.userservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.userservice.entity.User;

import org.apache.ibatis.annotations.Mapper;

/**
 * 继承 BaseMapper 即获得 selectById / selectList / insert 等单表 CRUD，
 * 无需写 XML。
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}