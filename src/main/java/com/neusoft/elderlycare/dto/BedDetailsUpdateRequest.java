package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class BedDetailsUpdateRequest {
    private LocalDate endDate;
}
