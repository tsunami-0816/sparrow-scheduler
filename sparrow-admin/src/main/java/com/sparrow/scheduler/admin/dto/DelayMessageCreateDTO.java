package com.sparrow.scheduler.admin.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 延时消息创建DTO
 */
@Data
public class DelayMessageCreateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息Topic（必填）
     */
    private String topic;

    /**
     * 业务ID（必填，用于幂等校验）
     */
    private String bizId;

    /**
     * 消息体（必填）
     */
    private String body;

    /**
     * 延时毫秒数（必填，最小1000ms）
     */
    private Long delayMs;

    /**
     * 回调地址（可选，HTTP回调URL）
     */
    private String callbackUrl;

    /**
     * 最大重试次数（可选，默认3次）
     */
    private Integer maxRetry;
}
