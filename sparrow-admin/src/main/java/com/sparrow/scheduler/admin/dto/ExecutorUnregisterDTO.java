package com.sparrow.scheduler.admin.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 执行器注销请求DTO
 */
@Data
public class ExecutorUnregisterDTO {

    /**
     * 应用名称
     */
    @NotBlank(message = "应用名称不能为空")
    private String appName;

    /**
     * 节点地址（IP:Port）
     */
    @NotBlank(message = "节点地址不能为空")
    private String address;
}