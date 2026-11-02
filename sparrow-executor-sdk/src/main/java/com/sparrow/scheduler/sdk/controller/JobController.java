package com.sparrow.scheduler.sdk.controller;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONUtil;
import com.sparrow.scheduler.sdk.config.SchedulerExecutorProperties;
import com.sparrow.scheduler.sdk.executor.ExecutionResult;
import com.sparrow.scheduler.sdk.executor.JobExecutor;
import com.sparrow.scheduler.sdk.registry.JobRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 任务执行HTTP接口
 * <p>
 * 接收调度中心的执行请求，调用对应的业务方法，返回执行结果。
 * 支持阻塞策略、超时控制、异常分类。
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class JobController {

    private final JobExecutor jobExecutor;
    private final JobRegistry jobRegistry;
    private final SchedulerExecutorProperties properties;

    /**
     * 执行任务接口
     *
     * @param request 执行请求
     * @return 执行结果
     */
    @PostMapping("/run")
    public Map<String, Object> run(@RequestBody RunRequest request) {
        // [调试] 打印收到的原始请求每一个字段，便于排查调度中心和执行器之间的字段传递问题
        log.info("[执行器收到请求原始字段] rawJobName='{}', rawTaskId='{}', logId={}, taskParam='{}', " +
                        "shardIndex={}, shardTotal={}, timeout={}, blockStrategy='{}'",
                request.getJobName(), request.getTaskId(), request.getLogId(),
                request.getTaskParam(),
                request.getShardIndex(), request.getShardTotal(),
                request.getTimeout(), request.getBlockStrategy());

        // 解析执行器任务标识：优先用 jobName（@SparrowJob 的 name），兼容旧版仅传 taskId 的调度中心
        String jobName = (request.getJobName() != null && !request.getJobName().isEmpty())
                ? request.getJobName() : request.getTaskId();

        log.info("[任务执行] 收到执行请求: 最终jobName={}, taskId={}, logId={}, shard={}/{}, timeout={}s, blockStrategy={}",
                jobName, request.getTaskId(), request.getLogId(),
                request.getShardIndex(), request.getShardTotal(),
                request.getTimeout(), request.getBlockStrategy());

        // 参数校验：jobName 和 taskId 至少传一个
        if (jobName == null || jobName.isEmpty()) {
            return errorResponse("任务标识不能为空（jobName 或 taskId 至少传一个）");
        }

        // 执行任务（带阻塞策略），用 jobName 从 JobRegistry 查找对应 @SparrowJob 处理方法
        ExecutionResult result = jobExecutor.execute(
                jobName,
                request.getTaskParam(),
                request.getShardIndex(),
                request.getShardTotal(),
                request.getTimeout(),
                request.getBlockStrategy()
        );

        // 上报执行结果到调度中心
        if (request.getLogId() != null) {
            reportResult(request, result);
        }

        // 返回执行结果
        return buildResponse(result);
    }

    /**
     * 构建HTTP响应
     */
    private Map<String, Object> buildResponse(ExecutionResult result) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", result.isSuccess());
        response.put("result", result.getResult());
        response.put("message", result.isSuccess() ? "执行成功" : result.getErrorMsg());
        response.put("costMs", result.getCostMs());
        response.put("timeout", result.isTimeout());
        response.put("blocked", result.isBlocked());
        
        if (result.getErrorType() != null) {
            response.put("errorType", result.getErrorType().name());
        }

        // 状态码：1-成功, 2-失败, 3-超时, 4-被阻塞
        if (result.isSuccess()) {
            response.put("code", 1);
        } else if (result.isBlocked()) {
            response.put("code", 4);
        } else if (result.isTimeout()) {
            response.put("code", 3);
        } else {
            response.put("code", 2);
        }

        return response;
    }

    /**
     * 查询任务列表
     */
    @GetMapping("/jobs")
    public Map<String, Object> listJobs() {
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", jobRegistry.getAllJobs().keySet());
        return response;
    }

    /**
     * 健康检查接口
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> response = new HashMap<>();
        response.put("status", "UP");
        response.put("appName", properties.getAppName());
        response.put("port", properties.getPort());
        response.put("jobCount", jobRegistry.size());
        return response;
    }

    /**
     * 上报执行结果到调度中心
     */
    private void reportResult(RunRequest request, ExecutionResult result) {
        try {
            String url = properties.getAdminAddress() + "/api/callback/result";

            Map<String, Object> body = new HashMap<>();
            body.put("logId", request.getLogId());
            body.put("taskId", request.getTaskId());
            
            // 状态：1-成功, 2-失败, 3-超时, 5-跳过, 6-丢弃
            if (result.isSuccess()) {
                body.put("status", 1);
            } else if (result.isBlocked()) {
                body.put("status", 6); // 丢弃/跳过
            } else if (result.isTimeout()) {
                body.put("status", 3);
            } else {
                body.put("status", 2);
            }
            
            body.put("costMs", result.getCostMs() != null ? result.getCostMs() : 0);
            body.put("result", result.getResult());
            body.put("errorMsg", result.getErrorMsg());
            
            if (result.getErrorType() != null) {
                body.put("errorType", result.getErrorType().name());
            }

            HttpResponse response = HttpRequest.post(url)
                    .body(JSONUtil.toJsonStr(body))
                    .contentType("application/json")
                    .timeout(3000)
                    .execute();

            if (!response.isOk()) {
                log.warn("[任务执行] 上报结果失败: logId={}, status={}", request.getLogId(), response.getStatus());
            }
        } catch (Exception e) {
            log.warn("[任务执行] 上报结果异常: logId={}", request.getLogId(), e);
        }
    }

    /**
     * 构建错误响应
     */
    private Map<String, Object> errorResponse(String message) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", message);
        response.put("code", 2);
        return response;
    }

    /**
     * 执行请求内部类
     */
    @lombok.Data
    public static class RunRequest {
        /**
         * 任务ID（数据库主键，仅用于日志关联，不用于查找执行方法）
         */
        private String taskId;

        /**
         * 执行器任务标识（对应 @SparrowJob(name=...) 的 name）
         * 调度中心传该值，执行器据此从 JobRegistry 查找对应处理方法。
         * 旧版调度中心不传该字段时，回退使用 taskId（兼容）
         */
        private String jobName;

        /**
         * 日志ID（用于结果回传）
         */
        private Long logId;

        /**
         * 任务参数
         */
        private String taskParam;

        /**
         * 分片索引
         */
        private Integer shardIndex;

        /**
         * 总分片数
         */
        private Integer shardTotal;

        /**
         * 超时时间（秒）
         */
        private Integer timeout;

        /**
         * 阻塞策略（SERIAL/DISCARD/COVERAGE/PARALLEL）
         */
        private String blockStrategy;
    }
}
