package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class ReturnRequest {
    private LocalDate actualReturnTime;
}
