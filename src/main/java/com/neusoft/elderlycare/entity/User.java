package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("user")
public class User {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private LocalDate createTime;
    private Integer createBy;
    private LocalDate updateTime;
    private Integer updateBy;
    private Integer isDeleted;
    private String nickname;
    private String username;
    @JsonIgnore
    private String password;
    private Integer sex;
    private String email;
    private String phoneNumber;
    private Integer roleId;
    private String scopeType;
    private String scopeValue;
    private LocalDateTime expireTime;
    private String portalFlags;

    @TableField(exist = false)
    private String roleName;
    @TableField(exist = false)
    private Integer customerCount;
}
