package com.sparrow.scheduler.sdk.executor;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 任务执行结果
 * <p>
 * 包含执行状态、耗时、异常类型等信息，便于调度中心进行重试决策。
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecutionResult {

    /**
     * 是否成功
     */
    private boolean success;

    /**
     * 是否超时
     */
    private boolean timeout;

    /**
     * 是否被阻塞策略拦截
     */
    private boolean blocked;

    /**
     * 执行结果（返回值）
     */
    private String result;

    /**
     * 错误信息
     */
    private String errorMsg;

    /**
     * 耗时（毫秒）
     */
    private Long costMs;

    /**
     * 异常类型
     */
    private ErrorType errorType;

    /**
     * 异常堆栈
     */
    private Throwable exception;

    /**
     * 异常类型枚举
     */
    public enum ErrorType {
        /** 业务异常 */
        BUSINESS("业务异常"),
        /** 系统异常 */
        SYSTEM("系统异常"),
        /** 未知异常 */
        UNKNOWN("未知异常");

        private final String desc;

        ErrorType(String desc) {
            this.desc = desc;
        }

        public String getDesc() {
            return desc;
        }
    }

    /**
     * 创建成功结果
     */
    public static ExecutionResult success(String result, Long costMs) {
        return ExecutionResult.builder()
                .success(true)
                .result(result)
                .costMs(costMs)
                .build();
    }

    /**
     * 创建失败结果
     */
    public static ExecutionResult fail(String errorMsg, Throwable exception, ErrorType errorType) {
        return ExecutionResult.builder()
                .success(false)
                .errorMsg(errorMsg)
                .exception(exception)
                .errorType(errorType)
                .build();
    }

    /**
     * 创建超时结果
     */
    public static ExecutionResult timeout(String errorMsg, int timeoutSec) {
        return ExecutionResult.builder()
                .success(false)
                .timeout(true)
                .errorMsg(errorMsg)
                .errorType(ErrorType.SYSTEM)
                .build();
    }

    /**
     * 创建被阻塞结果
     */
    public static ExecutionResult blocked(String reason) {
        return ExecutionResult.builder()
                .success(false)
                .blocked(true)
                .errorMsg(reason)
                .errorType(ErrorType.SYSTEM)
                .build();
    }
}
