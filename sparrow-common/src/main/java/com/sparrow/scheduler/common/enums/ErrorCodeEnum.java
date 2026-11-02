package com.sparrow.scheduler.common.enums;

import lombok.Getter;

/**
 * 错误码枚举
 * <p>
 * 错误码规范：
 * <ul>
 *   <li>通用错误码：1000-1999</li>
 *   <li>用户模块：2000-2999</li>
 *   <li>任务模块：3000-3999</li>
 *   <li>消息模块：4000-4999</li>
 *   <li>执行器模块：5000-5999</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Getter
public enum ErrorCodeEnum {

    // ==================== 通用错误码 (1000-1999) ====================
    SUCCESS(200, "操作成功"),
    SYSTEM_ERROR(1000, "系统内部错误"),
    PARAM_ERROR(1001, "参数错误"),
    PARAM_NULL(1002, "参数不能为空"),
    PARAM_INVALID(1003, "参数格式不正确"),
    DATA_NOT_FOUND(1004, "数据不存在"),
    DATA_ALREADY_EXISTS(1005, "数据已存在"),
    OPERATION_FAILED(1006, "操作失败"),
    UNAUTHORIZED(1007, "未授权访问"),
    FORBIDDEN(1008, "无权限访问"),
    TOKEN_EXPIRED(1009, "Token已过期"),
    TOKEN_INVALID(1010, "Token无效"),
    CACHE_ERROR(1011, "缓存操作异常"),
    LOCK_ERROR(1012, "分布式锁获取失败"),
    LOCK_TIMEOUT(1013, "分布式锁获取超时"),
    LOCK_RELEASE_ERROR(1014, "分布式锁释放失败"),

    // ==================== 用户模块 (2000-2999) ====================
    USER_NOT_FOUND(2000, "用户不存在"),
    USERNAME_ALREADY_EXISTS(2001, "用户名已存在"),
    PASSWORD_ERROR(2002, "密码错误"),
    USER_DISABLED(2003, "用户已禁用"),
    USER_LOCKED(2004, "用户已锁定"),
    ROLE_NOT_FOUND(2005, "角色不存在"),

    // ==================== 任务模块 (3000-3999) ====================
    TASK_NOT_FOUND(3000, "任务不存在"),
    TASK_ALREADY_EXISTS(3001, "任务已存在"),
    TASK_NAME_EMPTY(3002, "任务名称不能为空"),
    TASK_TYPE_INVALID(3003, "任务类型无效"),
    TASK_CRON_EXPRESSION_INVALID(3004, "Cron表达式无效"),
    TASK_START_FAILED(3005, "任务启动失败"),
    TASK_STOP_FAILED(3006, "任务停止失败"),
    TASK_ALREADY_RUNNING(3007, "任务已在运行中"),
    TASK_ALREADY_STOPPED(3008, "任务已停止"),
    TASK_TRIGGER_FAILED(3009, "任务触发失败"),
    TASK_TIMEOUT(3010, "任务执行超时"),
    TASK_BLOCKED(3011, "任务被阻塞"),
    TASK_ROUTE_STRATEGY_INVALID(3012, "路由策略无效"),
    TASK_BLOCK_STRATEGY_INVALID(3013, "阻塞策略无效"),
    TASK_LOG_NOT_FOUND(3014, "任务日志不存在"),

    // ==================== 消息模块 (4000-4999) ====================
    MESSAGE_NOT_FOUND(4000, "消息不存在"),
    MESSAGE_ALREADY_EXISTS(4001, "消息已存在"),
    MESSAGE_TOPIC_EMPTY(4002, "消息Topic不能为空"),
    MESSAGE_BODY_EMPTY(4003, "消息体不能为空"),
    MESSAGE_DELAY_INVALID(4004, "延时时间无效"),
    MESSAGE_STATUS_ERROR(4005, "消息状态不正确"),
    MESSAGE_TRIGGER_FAILED(4006, "消息触发失败"),
    MESSAGE_CALLBACK_FAILED(4007, "回调通知失败"),
    MESSAGE_DEAD_NOT_FOUND(4008, "死信消息不存在"),
    MESSAGE_RETRY_EXCEEDED(4009, "重试次数已超限"),

    // ==================== 执行器模块 (5000-5999) ====================
    EXECUTOR_APP_NOT_FOUND(5000, "执行器应用不存在"),
    EXECUTOR_APP_ALREADY_EXISTS(5001, "执行器应用已存在"),
    EXECUTOR_APP_NAME_EMPTY(5002, "执行器应用名称不能为空"),
    EXECUTOR_APP_DISABLED(5003, "执行器应用已禁用"),
    EXECUTOR_NODE_NOT_FOUND(5004, "执行器节点不存在"),
    EXECUTOR_NODE_ALREADY_EXISTS(5005, "执行器节点已存在"),
    EXECUTOR_NODE_ADDRESS_EMPTY(5006, "执行器节点地址不能为空"),
    EXECUTOR_NODE_OFFLINE(5007, "执行器节点已离线"),
    EXECUTOR_NODE_HEARTBEAT_FAILED(5008, "执行器节点心跳失败"),
    EXECUTOR_NODE_WEIGHT_INVALID(5009, "执行器节点权重无效"),
    EXECUTOR_ROUTE_STRATEGY_INVALID(5010, "路由策略无效"),
    EXECUTOR_NO_AVAILABLE_NODE(5011, "无可用执行器节点");

    /**
     * 错误码
     */
    private final Integer code;

    /**
     * 错误信息
     */
    private final String msg;

    ErrorCodeEnum(Integer code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    /**
     * 根据code获取枚举
     *
     * @param code 错误码
     * @return 枚举值
     */
    public static ErrorCodeEnum getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (ErrorCodeEnum errorCode : values()) {
            if (errorCode.getCode().equals(code)) {
                return errorCode;
            }
        }
        return null;
    }

    /**
     * 判断错误码是否存在
     *
     * @param code 错误码
     * @return 是否存在
     */
    public static boolean exists(Integer code) {
        return getByCode(code) != null;
    }
}
