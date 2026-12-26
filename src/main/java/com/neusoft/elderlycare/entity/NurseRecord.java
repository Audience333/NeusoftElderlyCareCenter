package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("nurserecord")
public class NurseRecord {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer isDeleted;
    private Integer customerId;
    private Integer itemId;
    private LocalDateTime nursingTime;
    private String nursingContent;
    private Integer nursingCount;
    private Integer userId;

    @TableField(exist = false)
    private String customerName;
    @TableField(exist = false)
    private String itemName;
    @TableField(exist = false)
    private String userName;
}
