package com.neusoft.elderlycare.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

@Data
public class CustomerSaveRequest {
    @NotBlank(message = "客户姓名不能为空")
    private String customerName;
    private Integer customerAge;
    private Integer customerSex;
    @NotBlank(message = "身份证号不能为空")
    private String idcard;
    private LocalDate birthday;
    @NotBlank(message = "血型不能为空")
    private String bloodType;
    private String familyMember;
    @NotBlank(message = "联系电话不能为空")
    private String contactTel;
    private String buildingNo;
    @NotNull(message = "房间号不能为空")
    private String roomNo;
    @NotNull(message = "床位号不能为空")
    private Integer bedId;
    @NotNull(message = "入住时间不能为空")
    private LocalDate checkinDate;
    @NotNull(message = "合同到期时间不能为空")
    private LocalDate expirationDate;
    private String psychosomaticState;
    private String attention;
    private String height;
    private String weight;
    private String filepath;
    private String stayType;
    private String admissionSource;
}
