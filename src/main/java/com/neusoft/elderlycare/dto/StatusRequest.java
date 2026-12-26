package com.neusoft.elderlycare.dto;

import lombok.Data;

@Data
public class StatusRequest {
    private Integer status;
    private Integer levelStatus;
    private Integer auditStatus;
}
