package com.neusoft.elderlycare.service;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * 演示用支付网关：不产生真实资金流，仅生成可追踪的第三方交易号（幂等键重复时返回同一交易号）。
 */
@Component
public class MockPaymentGateway implements PaymentGateway {

    @Override
    public PayResult pay(String scene, Long stayId, Long billId, BigDecimal amount, String requestKey) {
        String key = StringUtils.hasText(requestKey) ? requestKey.trim() : UUID.randomUUID().toString().replace("-", "");
        String ref = "MOCKPAY-" + scene + "-" + key;
        if (ref.length() > 72) ref = ref.substring(0, 72);
        return new PayResult(true, "MOCK", ref, "模拟支付成功");
    }

    @Override
    public PayResult refund(String channel, String originalRefNo, BigDecimal amount, String requestKey) {
        String key = StringUtils.hasText(requestKey) ? requestKey.trim() : UUID.randomUUID().toString().replace("-", "");
        return new PayResult(true, "MOCK", "MOCKREF-" + key, "模拟退款受理成功");
    }

    @Override
    public String name() {
        return "MOCK";
    }
}
