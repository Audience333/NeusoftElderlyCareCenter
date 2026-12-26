package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class OutwardApplyRequest {
    private Integer customerId;
    private String outgoingReason;
    private LocalDate outgoingTime;
    private LocalDate expectedReturnTime;
    private String escorted;
    private String relation;
    private String escortedTel;
    private String remarks;
    private String outType;
}
