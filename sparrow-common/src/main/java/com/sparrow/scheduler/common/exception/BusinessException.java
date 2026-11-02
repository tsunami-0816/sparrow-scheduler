package com.sparrow.scheduler.common.exception;

import com.sparrow.scheduler.common.enums.ErrorCodeEnum;
import com.sparrow.scheduler.common.result.ResultCode;
import lombok.Getter;

/**
 * 业务异常类
 * <p>
 * 继承RuntimeException，用于在业务逻辑中抛出业务异常。
 * 支持错误码和错误信息，便于前端展示和问题定位。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Getter
public class BusinessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 错误码
     */
    private final Integer code;

    /**
     * 错误码枚举
     */
    private final ErrorCodeEnum errorCode;

    // ==================== 构造方法 ====================

    /**
     * 构造方法（仅错误信息）
     *
     * @param message 错误信息
     */
    public BusinessException(String message) {
        super(message);
        this.code = ResultCode.ERROR.getCode();
        this.errorCode = null;
    }

    /**
     * 构造方法（ResultCode）
     *
     * @param resultCode 结果码
     */
    public BusinessException(ResultCode resultCode) {
        super(resultCode.getMsg());
        this.code = resultCode.getCode();
        this.errorCode = null;
    }

    /**
     * 构造方法（ResultCode + 自定义信息）
     *
     * @param resultCode 结果码
     * @param message    自定义错误信息
     */
    public BusinessException(ResultCode resultCode, String message) {
        super(message);
        this.code = resultCode.getCode();
        this.errorCode = null;
    }

    /**
     * 构造方法（错误码 + 错误信息）
     *
     * @param code    错误码
     * @param message 错误信息
     */
    public BusinessException(Integer code, String message) {
        super(message);
        this.code = code;
        this.errorCode = null;
    }

    /**
     * 构造方法（ErrorCodeEnum）
     *
     * @param errorCode 错误码枚举
     */
    public BusinessException(ErrorCodeEnum errorCode) {
        super(errorCode.getMsg());
        this.code = errorCode.getCode();
        this.errorCode = errorCode;
    }

    /**
     * 构造方法（ErrorCodeEnum + 自定义信息）
     *
     * @param errorCode 错误码枚举
     * @param message   自定义错误信息
     */
    public BusinessException(ErrorCodeEnum errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
        this.errorCode = errorCode;
    }

    /**
     * 构造方法（错误信息 + 原因）
     *
     * @param message 错误信息
     * @param cause   原因异常
     */
    public BusinessException(String message, Throwable cause) {
        super(message, cause);
        this.code = ResultCode.ERROR.getCode();
        this.errorCode = null;
    }

    /**
     * 构造方法（ErrorCodeEnum + 原因）
     *
     * @param errorCode 错误码枚举
     * @param cause     原因异常
     */
    public BusinessException(ErrorCodeEnum errorCode, Throwable cause) {
        super(errorCode.getMsg(), cause);
        this.code = errorCode.getCode();
        this.errorCode = errorCode;
    }

    // ==================== 静态工厂方法 ====================

    /**
     * 创建业务异常
     *
     * @param errorCode 错误码枚举
     * @return 业务异常实例
     */
    public static BusinessException of(ErrorCodeEnum errorCode) {
        return new BusinessException(errorCode);
    }

    /**
     * 创建业务异常（带自定义消息）
     *
     * @param errorCode 错误码枚举
     * @param message   自定义消息
     * @return 业务异常实例
     */
    public static BusinessException of(ErrorCodeEnum errorCode, String message) {
        return new BusinessException(errorCode, message);
    }

    /**
     * 创建业务异常（通用错误）
     *
     * @param message 错误信息
     * @return 业务异常实例
     */
    public static BusinessException of(String message) {
        return new BusinessException(ErrorCodeEnum.SYSTEM_ERROR, message);
    }
}
