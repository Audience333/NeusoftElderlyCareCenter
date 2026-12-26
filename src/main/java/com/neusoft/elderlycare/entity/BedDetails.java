package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("beddetails")
public class BedDetails {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private LocalDate startDate;
    private LocalDate endDate;
    private String bedDetails;
    private Integer customerId;
    private Integer bedId;
    private Integer isDeleted;

    @TableField(exist = false)
    private String customerName;
    @TableField(exist = false)
    private String bedNo;
    @TableField(exist = false)
    private Integer roomNo;
    @TableField(exist = false)
    private String customerPhone;
}
