package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Data
@TableName("customernurseitem")
public class CustomerNurseItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer itemId;
    /** 数据库列名本身存在拼写：custormer_id */
    @TableField("custormer_id")
    private Integer customerId;
    private Integer levelId;
    private Integer nurseNumber;
    private Integer isDeleted;
    private LocalDate buyTime;
    private LocalDate maturityTime;

    @TableField(exist = false)
    private String itemName;
    @TableField(exist = false)
    private String serialNumber;
    @TableField(exist = false)
    private String servicePrice;
    @TableField(exist = false)
    private String executionCycle;
    @TableField(exist = false)
    private String executionTimes;
    @TableField(exist = false)
    private String itemMessage;
    @TableField(exist = false)
    private Integer itemStatus;
    @TableField(exist = false)
    private Integer totalQty;
    @TableField(exist = false)
    private Integer usedQty;
    @TableField(exist = false)
    private java.time.LocalDate validFrom;
    @TableField(exist = false)
    private java.time.LocalDate validTo;
    @TableField(exist = false)
    private String entStatus;
    @TableField(exist = false)
    private String source;
    @TableField(exist = false)
    private Boolean expired;
    @TableField(exist = false)
    private Boolean arrears;
    @TableField(exist = false)
    private Boolean quantityNormal;
    @TableField(exist = false)
    private Boolean notExpired;
    @TableField(exist = false)
    private List<String> statusList = new ArrayList<>();
}
