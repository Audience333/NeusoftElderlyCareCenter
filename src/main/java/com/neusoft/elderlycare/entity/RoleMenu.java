package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("rolemenu")
public class RoleMenu {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer roleId;
    private Integer menu;
}
