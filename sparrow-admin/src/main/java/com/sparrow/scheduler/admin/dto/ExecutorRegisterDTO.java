package com.sparrow.scheduler.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 执行器注册请求DTO
 */
@Data
public class ExecutorRegisterDTO {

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

    /**
     * 权重（用于负载均衡）
     */
    @NotNull(message = "权重不能为空")
    private Integer weight;

    /**
     * 应用描述（可选）
     */
    private String appDesc;
}