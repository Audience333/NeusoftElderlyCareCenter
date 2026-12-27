package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("outward")
public class Outward {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String remarks;
    private Integer isDeleted;
    private Integer customerId;
    @TableField("outgoingreason")
    private String outgoingReason;
    @TableField("outgoingtime")
    private LocalDate outgoingTime;
    @TableField("expectedreturntime")
    private LocalDate expectedReturnTime;
    @TableField("actualreturntime")
    private LocalDate actualReturnTime;
    private String escorted;
    private String relation;
    @TableField("escortedtel")
    private String escortedTel;
    @TableField("auditstatus")
    private Integer auditStatus;
    @TableField("auditperson")
    private String auditPerson;
    @TableField("audittime")
    private LocalDate auditTime;
    private String outType;
    private Integer overdueHandled;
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
