package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("nurselevelitem")
public class NurseLevelItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer levelId;
    private Integer itemId;
}
