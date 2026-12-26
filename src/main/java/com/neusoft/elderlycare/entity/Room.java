package com.neusoft.elderlycare.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("room")
public class Room {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String roomFloor;
    private Integer roomNo;
    private String roomType;
    private Integer capacity;
    private String isolationLevel;
    private Integer hasNegativePressure;
    private String genderPolicy;
    private String careZone;
    private String priceLevel;
    private String roomStatus;
    private String remark;
}
