package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.util.List;

@Data
public class PurchaseRequest {
    private List<PurchaseItem> items;
}
