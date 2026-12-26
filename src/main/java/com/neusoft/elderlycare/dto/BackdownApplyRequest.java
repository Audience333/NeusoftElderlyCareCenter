package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class BackdownApplyRequest {
    private Integer customerId;
    private Integer retreatType;
    private String retreatReason;
    private LocalDate retreatTime;
    private String remarks;
}
