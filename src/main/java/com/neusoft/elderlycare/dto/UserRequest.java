package com.neusoft.elderlycare.dto;

import lombok.Data;

@Data
public class UserRequest {
    private String nickname;
    private String username;
    private String password;
    private Integer sex;
    private String email;
    private String phoneNumber;
    private Integer roleId;
}
