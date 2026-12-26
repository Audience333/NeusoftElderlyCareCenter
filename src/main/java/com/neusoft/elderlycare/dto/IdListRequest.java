package com.neusoft.elderlycare.dto;

import lombok.Data;

import java.util.List;

@Data
public class IdListRequest {
    private List<Integer> ids;
    private List<Integer> itemIds;
    private List<Integer> customerIds;
}
