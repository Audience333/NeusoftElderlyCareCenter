package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("backdown")
public class Backdown {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String remarks;
    private Integer isDeleted;
    private Integer customerId;
    @TableField("retreattime")
    private LocalDate retreatTime;
    @TableField("retreattype")
    private Integer retreatType;
    @TableField("retreatreason")
    private String retreatReason;
    @TableField("auditstatus")
    private Integer auditStatus;
    @TableField("auditperson")
    private String auditPerson;
    @TableField("audittime")
    private LocalDate auditTime;
    private Long stayId;
    private LocalDate effectiveDate;
    private java.time.LocalDateTime executedAt;
    private String executedBy;
    private String cancelReason;

    @TableField(exist = false)
    private String customerName;
    @TableField(exist = false)
    private String customerRoomNo;
    @TableField(exist = false)
    private String customerBedNo;
}
