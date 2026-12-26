package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class NurseRecordRequest {
    private Integer customerId;
    private Integer itemId;
    private Integer customerNurseItemId;
    private LocalDateTime nursingTime;
    private String nursingContent;
    private Integer nursingCount;
}
