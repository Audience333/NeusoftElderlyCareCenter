package com.neusoft.elderlycare.service;

import java.math.BigDecimal;

/**
 * 支付渠道抽象：演示环境使用 MockPaymentGateway，接入微信/支付宝时新增实现即可。
 */
public interface PaymentGateway {

    record PayResult(boolean success, String channel, String refNo, String message) {
    }

    PayResult pay(String scene, Long stayId, Long billId, BigDecimal amount, String requestKey);

    PayResult refund(String channel, String originalRefNo, BigDecimal amount, String requestKey);

    String name();
}
