package com.sparrow.scheduler.admin.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 死信消息重发DTO
 */
@Data
public class DeadMessageResendDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 自定义延时毫秒数（可选，为空则使用原延时）
     */
    private Long delayMs;

    /**
     * 是否重置重试次数（默认true）
     */
    private Boolean resetRetryCount = true;

    /**
     * 自定义回调URL（可选，为空则使用原URL）
     */
    private String callbackUrl;

    /**
     * 自定义请求方式（可选，为空则使用原方式）
     */
    private String httpMethod;
}
