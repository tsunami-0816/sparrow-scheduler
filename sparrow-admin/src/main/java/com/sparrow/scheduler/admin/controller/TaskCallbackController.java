package com.sparrow.scheduler.admin.controller;

import com.sparrow.scheduler.admin.core.scheduler.TaskExecutorRouter;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskLogMapper;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.constraints.NotNull;

/**
 * 任务回调控制器
 * <p>
 * 接收执行器执行完成后的回调通知，更新执行日志状态
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@RestController
@RequestMapping("/api/callback")
@RequiredArgsConstructor
@Tag(name = "任务回调", description = "执行器任务执行结果回调接口")
public class TaskCallbackController {

    private final TaskExecutorRouter executorRouter;
    private final SchedulerTaskLogMapper logMapper;

    /**
     * 任务执行结果回调
     * <p>
     * 执行器执行完成后，回调此接口上报执行结果
     *
     * @param request 回调请求
     * @return 处理结果
     */
    @PostMapping("/result")
    @Operation(summary = "执行结果回调", description = "执行器执行完成后上报执行结果")
    public Result<Void> callback(@Validated @RequestBody CallbackRequest request) {
        log.info("Task callback received: logId={}, taskId={}, status={}",
                request.getLogId(), request.getTaskId(), request.getStatus());

        try {
            // 1. 查询日志记录
            SchedulerTaskLog taskLog = logMapper.selectById(request.getLogId());
            if (taskLog == null) {
                log.warn("Log not found: logId={}", request.getLogId());
                return Result.error("日志记录不存在");
            }

            // 2. 校验日志状态（防止重复回调）
            if (taskLog.getStatus() != null && taskLog.getStatus() != 0) {
                log.debug("Log already processed: logId={}, currentStatus={}", request.getLogId(), taskLog.getStatus());
                return Result.success();
            }

            // 3. 更新日志状态
            Integer status = request.getStatus() != null && request.getStatus() == 1 ? 1 : 2; // 1=成功, 2=失败
            executorRouter.updateLogByCallback(
                    request.getLogId(),
                    status,
                    request.getCostMs(),
                    request.getResult(),
                    request.getErrorMsg()
            );

            // 4. 记录指标
            if (status == 1) {
                MetricsManager.recordTaskTrigger(String.valueOf(taskLog.getTaskId()), "success");
            } else {
                MetricsManager.recordTaskTrigger(String.valueOf(taskLog.getTaskId()), "fail");
            }

            // 5. 记录执行耗时
            if (request.getCostMs() != null && request.getCostMs() > 0) {
                MetricsManager.recordTaskExecution(
                        String.valueOf(taskLog.getTaskId()),
                        taskLog.getExecutorAddress() != null ? taskLog.getExecutorAddress() : "unknown",
                        request.getCostMs()
                );
            }

            log.info("Task callback processed: logId={}, status={}", request.getLogId(), status);
            return Result.success();

        } catch (Exception e) {
            log.error("Failed to process task callback: logId={}", request.getLogId(), e);
            return Result.error("回调处理失败: " + e.getMessage());
        }
    }

    /**
     * 执行器心跳回调
     * <p>
     * 执行器定期上报心跳，更新节点在线状态
     *
     * @param request 心跳请求
     * @return 处理结果
     */
    @PostMapping("/heartbeat")
    @Operation(summary = "执行器心跳", description = "执行器定期上报心跳")
    public Result<HeartbeatResponse> heartbeat(@Validated @RequestBody HeartbeatRequest request) {
        log.debug("Heartbeat received: nodeId={}, address={}", request.getNodeId(), request.getAddress());

        try {
            // TODO: 实现心跳更新逻辑
            // 1. 根据nodeId查询节点
            // 2. 更新lastHeartbeat时间
            // 3. 更新status为ONLINE

            HeartbeatResponse response = new HeartbeatResponse();
            response.setSuccess(true);
            response.setMessage("心跳更新成功");

            return Result.success(response);

        } catch (Exception e) {
            log.error("Failed to process heartbeat: nodeId={}", request.getNodeId(), e);
            HeartbeatResponse response = new HeartbeatResponse();
            response.setSuccess(false);
            response.setMessage("心跳处理失败");
            return Result.success(response);
        }
    }

    /**
     * 执行器注册回调
     * <p>
     * 执行器启动时注册到调度中心
     *
     * @param request 注册请求
     * @return 处理结果
     */
    @PostMapping("/register")
    @Operation(summary = "执行器注册", description = "执行器启动时注册到调度中心")
    public Result<RegisterResponse> register(@Validated @RequestBody RegisterRequest request) {
        log.info("Executor register: appId={}, address={}", request.getAppId(), request.getAddress());

        try {
            // TODO: 实现执行器注册逻辑
            // 1. 校验appId是否存在
            // 2. 检查address是否已注册
            // 3. 创建或更新节点记录
            // 4. 返回分配的nodeId

            RegisterResponse response = new RegisterResponse();
            response.setSuccess(true);
            response.setNodeId(System.currentTimeMillis()); // TODO: 使用雪花ID
            response.setMessage("注册成功");

            return Result.success(response);

        } catch (Exception e) {
            log.error("Failed to register executor: appId={}", request.getAppId(), e);
            RegisterResponse response = new RegisterResponse();
            response.setSuccess(false);
            response.setMessage("注册失败: " + e.getMessage());
            return Result.success(response);
        }
    }

    // ==================== 请求/响应DTO ====================

    /**
     * 回调请求
     */
    @lombok.Data
    public static class CallbackRequest {

        /**
         * 执行日志ID
         */
        @NotNull(message = "日志ID不能为空")
        private Long logId;

        /**
         * 任务ID
         */
        @NotNull(message = "任务ID不能为空")
        private Long taskId;

        /**
         * 执行状态：1=成功, 2=失败
         */
        private Integer status;

        /**
         * 执行耗时（毫秒）
         */
        private Long costMs;

        /**
         * 执行结果
         */
        private String result;

        /**
         * 错误信息
         */
        private String errorMsg;
    }

    /**
     * 心跳请求
     */
    @lombok.Data
    public static class HeartbeatRequest {

        /**
         * 节点ID
         */
        private Long nodeId;

        /**
         * 节点地址
         */
        private String address;
    }

    /**
     * 心跳响应
     */
    @lombok.Data
    public static class HeartbeatResponse {

        private Boolean success;
        private String message;
    }

    /**
     * 注册请求
     */
    @lombok.Data
    public static class RegisterRequest {

        /**
         * 应用ID
         */
        @NotNull(message = "应用ID不能为空")
        private Long appId;

        /**
         * 节点地址
         */
        @NotNull(message = "节点地址不能为空")
        private String address;

        /**
         * 节点名称
         */
        private String nodeName;
    }

    /**
     * 注册响应
     */
    @lombok.Data
    public static class RegisterResponse {

        private Boolean success;
        private Long nodeId;
        private String message;
    }
}