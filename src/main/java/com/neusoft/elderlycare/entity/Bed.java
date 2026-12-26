package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("bed")
public class Bed {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer roomNo;
    private Integer bedStatus;
    private String remarks;
    private String bedNo;
    private Integer bedTypeId;
    private String serviceStatus;
    private Integer currentFaultId;
    private java.time.LocalDateTime lastDisinfectionTime;
    private Integer isActive;

    @TableField(exist = false)
    private String customerName;
    @TableField(exist = false)
    private Integer customerId;
    @TableField(exist = false)
    private String bedTypeName;
    @TableField(exist = false)
    private String roomType;
    @TableField(exist = false)
    private String roomIsolationLevel;
    @TableField(exist = false)
    private Integer roomHasNegativePressure;
    @TableField(exist = false)
    private String roomFloor;
    @TableField(exist = false)
    private String roomStatus;
}
