package com.neusoft.elderlycare.dto;

import lombok.Data;

@Data
public class BedSwapRequest {
    private Integer customerId;
    private Integer newBedId;
}
