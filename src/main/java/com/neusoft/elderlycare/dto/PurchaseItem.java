package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class PurchaseItem {
    private Integer itemId;
    private Integer nurseNumber;
    private LocalDate buyTime;
    private LocalDate maturityTime;
    /** 可选：日常护理时指定要扣减的客户护理项目记录 */
    private Integer customerNurseItemId;
}
