package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class RenewRequest {
    private Integer addNumber;
    private LocalDate maturityTime;
}
