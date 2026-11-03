package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.core.retry.RetryStrategy;
import com.sparrow.scheduler.admin.core.wheel.PersistentTimeWheel;
import com.sparrow.scheduler.admin.dto.DeadMessageResendDTO;
import com.sparrow.scheduler.admin.dto.DelayMessageCreateDTO;
import com.sparrow.scheduler.admin.dto.DelayMessageQueryDTO;
import com.sparrow.scheduler.admin.entity.DelayMessage;
import com.sparrow.scheduler.admin.entity.DelayMessageDead;
import com.sparrow.scheduler.admin.entity.DelayMessageIdempotent;
import com.sparrow.scheduler.admin.enums.DelayMessageStatusEnum;
import com.sparrow.scheduler.admin.mapper.DelayMessageIdempotentMapper;
import com.sparrow.scheduler.admin.mapper.DelayMessageMapper;
import com.sparrow.scheduler.admin.service.DelayMessageDeadService;
import com.sparrow.scheduler.admin.service.DelayMessageService;
import com.sparrow.scheduler.common.enums.ErrorCodeEnum;
import com.sparrow.scheduler.common.exception.BusinessException;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import com.sparrow.scheduler.common.util.SnowflakeIdGenerator;
import com.sparrow.scheduler.common.util.RedisDistributedLock;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 延时消息服务实现类
 */
@Slf4j
@Service
public class DelayMessageServiceImpl extends BaseServiceImpl<DelayMessageMapper, DelayMessage>
        implements DelayMessageService {

    private final PersistentTimeWheel timeWheel;
    private final SnowflakeIdGenerator idGenerator;
    private final RedisDistributedLock distributedLock;
    /**
     * Redis 操作（用于延时消息 SETNX 幂等）
     */
    private final StringRedisTemplate redisTemplate;
    /**
     * DB 幂等表 Mapper（Redis 异常时兜底）
     */
    private final DelayMessageIdempotentMapper delayMsgIdempotentMapper;
    /**
     * 延时消息回调专用 RestTemplate（连接5s / 读取15s）
     */
    private final RestTemplate callbackRestTemplate;
    /**
     * 延时消息回调专用隔离线程池（core=16/max=64/queue=1024）
     */
    private final ThreadPoolExecutor callbackExecutorService;
    private final DelayMessageDeadService deadService;
    /**
     * Resilience4j 熔断器注册表（每个 callbackUrl 独立一个 CircuitBreaker）
     */
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    /**
     * 熔断器通用配置（按 callback_url 维度创建时复用）
     * 滑动窗口 100 次（COUNT_BASED），失败率阈值 50%，熔断保持 30s 进入半开
     */
    private static final CircuitBreakerConfig CALLBACK_CB_CONFIG = CircuitBreakerConfig.custom()
            .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
            .slidingWindowSize(100)
            .failureRateThreshold(50f)
            .minimumNumberOfCalls(20)              // 至少 20 次才统计失败率，避免小样本误判
            .waitDurationInOpenState(Duration.ofSeconds(30))   // 熔断打开保持 30 秒
            .permittedNumberOfCallsInHalfOpenState(10)         // 半开时允许 10 次探测
            .automaticTransitionFromOpenToHalfOpenEnabled(true)
            // 所有 Exception 都计为失败（包括 HTTP 5xx、连接超时、IOE 等）
            .recordExceptions(Exception.class)
            .build();

    public DelayMessageServiceImpl(PersistentTimeWheel timeWheel,
                                   SnowflakeIdGenerator idGenerator,
                                   RedisDistributedLock distributedLock,
                                   StringRedisTemplate redisTemplate,
                                   DelayMessageIdempotentMapper delayMsgIdempotentMapper,
                                   @Qualifier("callbackRestTemplate") RestTemplate callbackRestTemplate,
                                   @Qualifier("callbackExecutorService") ThreadPoolExecutor callbackExecutorService,
                                   DelayMessageDeadService deadService,
                                   CircuitBreakerRegistry circuitBreakerRegistry) {
        this.timeWheel = timeWheel;
        this.idGenerator = idGenerator;
        this.distributedLock = distributedLock;
        this.redisTemplate = redisTemplate;
        this.delayMsgIdempotentMapper = delayMsgIdempotentMapper;
        this.callbackRestTemplate = callbackRestTemplate;
        this.callbackExecutorService = callbackExecutorService;
        this.deadService = deadService;
        this.circuitBreakerRegistry = circuitBreakerRegistry;
    }

    /**
     * 延时消息幂等 Redis Key 前缀
     */
    private static final String MSG_IDEMPOTENT_KEY_PREFIX = "sparrow:msg:idempotent:";

    /**
     * 延时消息幂等 Redis 过期时间（24 小时，足够覆盖绝大多数重复投递窗口）
     */
    private static final long MSG_IDEMPOTENT_TTL_MS = 24 * 60 * 60 * 1000L;

    /**
     * 最小延时时间（毫秒）
     */
    private static final long MIN_DELAY_MS = 1000L;

    /**
     * 最大延时时间（毫秒）- 24小时
     */
    private static final long MAX_DELAY_MS = 24 * 60 * 60 * 1000L;

    /**
     * 默认最大重试次数
     */
    private static final int DEFAULT_MAX_RETRY = 3;

    /**
     * 最大重试次数上限
     */
    private static final int MAX_RETRY_LIMIT = 10;

    /**
     * 基础重试延时时间（毫秒）- 10秒
     */
    private static final long RETRY_BASE_DELAY_MS = 10_000L;

    /**
     * 最大重试延时时间（毫秒）- 10分钟
     */
    private static final long RETRY_MAX_DELAY_MS = 600_000L;

    // ==================== 消息投递 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long deliverMessage(DelayMessageCreateDTO dto) {
        // 1. 参数校验
        validateCreateDTO(dto);

        // 2. 幂等校验：bizId + topic 防重复投递
        DelayMessage existing = getMessageByBizId(dto.getTopic(), dto.getBizId());
        if (existing != null && DelayMessageStatusEnum.PENDING.getCode().equals(existing.getStatus())) {
            log.warn("Message already exists with same bizId: topic={}, bizId={}, msgId={}",
                    dto.getTopic(), dto.getBizId(), existing.getMsgId());
            throw new BusinessException(ErrorCodeEnum.MESSAGE_ALREADY_EXISTS,
                    String.format("消息已存在: topic=%s, bizId=%s", dto.getTopic(), dto.getBizId()));
        }

        // 3. 生成消息ID + 全链路追踪ID
        Long msgId = idGenerator.nextId();
        String traceId = UUID.randomUUID().toString().replace("-", "");
        org.slf4j.MDC.put("traceId", traceId);
        try {
            log.info("[延时消息投递] 生成traceId: topic={}, bizId={}, msgId={}, traceId={}",
                    dto.getTopic(), dto.getBizId(), msgId, traceId);
        } finally {
            org.slf4j.MDC.remove("traceId");
        }

        // 4. 创建消息实体
        DelayMessage message = new DelayMessage();
        message.setMsgId(msgId);
        message.setTraceId(traceId);
        message.setTopic(dto.getTopic());
        message.setBizId(dto.getBizId());
        message.setBody(dto.getBody());
        message.setDelayMs(dto.getDelayMs());
        // 用 plusNanos 保留 delayMs 的毫秒精度，避免 plusSeconds(delayMs/1000) 截断小数毫秒
        message.setExpectTriggerTime(LocalDateTime.now().plusNanos(dto.getDelayMs() * 1_000_000L));
        message.setStatus(DelayMessageStatusEnum.PENDING.getCode());
        message.setRetryCount(0);
        message.setMaxRetry(dto.getMaxRetry() != null ? dto.getMaxRetry() : DEFAULT_MAX_RETRY);
        message.setCallbackUrl(dto.getCallbackUrl());

        // 5. 落库
        boolean saved = super.save(message);
        if (!saved) {
            log.error("Failed to save delay message: msgId={}", msgId);
            throw new BusinessException(ErrorCodeEnum.OPERATION_FAILED, "消息保存失败");
        }

        // 6. 提交到持久化时间轮
        try {
            String bizParam = String.format("{\"msgId\":%d,\"topic\":\"%s\",\"callbackUrl\":\"%s\"}",
                    msgId, dto.getTopic(), dto.getCallbackUrl() != null ? dto.getCallbackUrl() : "");

            timeWheel.addTask(dto.getDelayMs(), () -> {
                log.info("Message triggered by time wheel: msgId={}, topic={}", msgId, dto.getTopic());
                triggerMessageByTimeWheel(msgId);
            }, "DELAY_MESSAGE", bizParam);

            log.info("Message delivered successfully: msgId={}, topic={}, delayMs={}",
                    msgId, dto.getTopic(), dto.getDelayMs());
        } catch (Exception e) {
            log.error("Failed to add message to time wheel: msgId={}", msgId, e);
            // 回滚数据库
            super.removeById(msgId);
            throw new BusinessException(ErrorCodeEnum.OPERATION_FAILED, "消息投递到时间轮失败");
        }

        // 7. 记录指标
        MetricsManager.recordMessageDeliver(dto.getTopic());
        updatePendingMessagesMetric();

        return msgId;
    }

    // ==================== 消息取消 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean cancelMessage(Long msgId) {
        DelayMessage message = getMessageById(msgId);
        if (message == null) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_NOT_FOUND);
        }

        // 只有待触发和处理中状态才能取消
        Integer status = message.getStatus();
        if (!DelayMessageStatusEnum.PENDING.getCode().equals(status)
                && !DelayMessageStatusEnum.PROCESSING.getCode().equals(status)) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_STATUS_ERROR,
                    String.format("消息状态为%s，无法取消", DelayMessageStatusEnum.getByCode(status).getDesc()));
        }

        // 从时间轮移除
        timeWheel.cancelTask(msgId);

        // 更新数据库状态为已取消（使用逻辑删除或设置特殊状态）
        message.setStatus(-1); // -1 表示已取消
        boolean updated = super.updateById(message);

        if (updated) {
            log.info("Message cancelled: msgId={}, topic={}", msgId, message.getTopic());
            updatePendingMessagesMetric();
        }

        return updated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean cancelMessageByBizId(String topic, String bizId) {
        DelayMessage message = getMessageByBizId(topic, bizId);
        if (message == null) {
            return false;
        }
        return cancelMessage(message.getMsgId());
    }

    // ==================== 消息触发（时间轮回调） ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void triggerMessageByTimeWheel(Long msgId) {
        // --------- 分布式锁：防止集群多节点重复投递同一条延时消息 ---------
        String lockName = "delay:msg:" + msgId;
        final long LOCK_WAIT_MS = 0L;
        final long LOCK_LEASE_MS = 15_000L;
        boolean locked = false;
        try {
            locked = distributedLock.tryLock(lockName, LOCK_WAIT_MS, LOCK_LEASE_MS);
            if (!locked) {
                log.warn("[分布式锁] 延时消息已被其他节点处理，跳过: msgId={}", msgId);
                return;
            }

            // --- 幂等：先 Redis SETNX，异常时用 DB 唯一索引兜底 ---
            if (!checkMsgIdempotent(msgId)) {
                log.warn("[幂等] 延时消息已投递过, 跳过: msgId={}", msgId);
                return;
            }

            DelayMessage message = getMessageById(msgId);
            if (message == null) {
                log.warn("Message not found when triggering: msgId={}", msgId);
                return;
            }

            // 检查消息状态
            if (!DelayMessageStatusEnum.PENDING.getCode().equals(message.getStatus())) {
                log.warn("Message status is not pending: msgId={}, status={}", msgId, message.getStatus());
                return;
            }

            // 更新状态为处理中（事务内提交，保证即使异步任务抛异常也不会回滚 PROCESSING 状态）
            message.setStatus(DelayMessageStatusEnum.PROCESSING.getCode());
            message.setActualTriggerTime(LocalDateTime.now());
            super.updateById(message);

            // 计算触发误差（毫秒）
            double triggerError = 0;
            if (message.getExpectTriggerTime() != null && message.getActualTriggerTime() != null) {
                triggerError = java.time.Duration.between(
                                message.getExpectTriggerTime(), message.getActualTriggerTime())
                        .toMillis();
                triggerError = Math.max(0, triggerError);
            }
            MetricsManager.recordMessageTriggerError(triggerError);

            // 捕获 MDC 上下文（traceId 等），异步线程里恢复
            final String traceId = message.getTraceId();
            final Long finalMsgId = msgId;
            final DelayMessage snapshot = message;

            // 把真正的回调处理提交到隔离线程池，完全释放时间轮扫描线程，避免业务回调慢导致后续秒层卡住
            try {
                callbackExecutorService.submit(() -> {
                    try {
                        if (traceId != null) {
                            org.slf4j.MDC.put("traceId", traceId);
                        }
                        doAsyncExecuteCallback(snapshot, finalMsgId);
                    } catch (Exception ex) {
                        log.error("[异步回调] 处理异常: msgId={}, error={}", finalMsgId, ex.getMessage(), ex);
                        // 兜底：执行结果处理 + 重试/死信
                        doFinishCallbackExecution(finalMsgId, false, ex.getMessage());
                    } finally {
                        org.slf4j.MDC.remove("traceId");
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException rejected) {
                // CallerRunsPolicy 会在队列满时让调用者自己跑（不会走到这里），但加个兜底日志
                log.warn("[回调线程池] 队列已满, 回退同步执行: msgId={}", msgId);
                doAsyncExecuteCallback(snapshot, finalMsgId);
            }
        } finally {
            if (locked) {
                distributedLock.unlock(lockName);
            }
        }
    }

    /**
     * 线程池内真正执行回调。成功/失败统一调用 doFinishCallbackExecution 落库。
     * 注意：DB 操作要在独立事务里，所以本方法和 doFinishCallbackExecution 都走 Spring 代理
     * （本类内部调用需要自己注入代理，这里我们通过 DelayMessageService 接口把操作拆成事务方法）
     */
    private void doAsyncExecuteCallback(DelayMessage snapshotMsg, Long msgId) {
        boolean success = false;
        String errorMsg = null;
        try {
            if (snapshotMsg.getCallbackUrl() != null && !snapshotMsg.getCallbackUrl().isEmpty()) {
                executeHttpCallback(snapshotMsg);
            } else {
                log.info("No callback URL configured, message is ready for processing: msgId={}", msgId);
            }
            success = true;
            log.info("Message triggered successfully: msgId={}, topic={}", msgId, snapshotMsg.getTopic());
        } catch (Exception e) {
            errorMsg = e.getMessage();
            log.error("Message trigger failed: msgId={}, retryCount={}, error={}",
                    msgId, snapshotMsg.getRetryCount(), e.getMessage(), e);
        }
        doFinishCallbackExecution(msgId, success, errorMsg);
    }

    /**
     * 回调完成后的结果处理（独立事务，允许异步线程里直接调用）
     * - success=true: 更新为 SUCCESS
     * - success=false: 走 handleRetry(指数退避重试/死信)
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void doFinishCallbackExecution(Long msgId, boolean success, String errorMsg) {
        DelayMessage message = super.getById(msgId);
        if (message == null) {
            log.warn("doFinishCallbackExecution: msgId={} not found", msgId);
            return;
        }
        if (success) {
            message.setStatus(DelayMessageStatusEnum.SUCCESS.getCode());
            message.setActualTriggerTime(LocalDateTime.now());
            super.updateById(message);
            MetricsManager.recordMessageTrigger("success");
            updatePendingMessagesMetric();
        } else {
            handleRetry(message, errorMsg);
            // handleRetry 内部已调用 updatePendingMessagesMetric / updateDeadMessagesMetric
        }
    }

    /**
     * 处理重试逻辑（指数退避策略）
     *
     * @param message  消息实体
     * @param errorMsg 失败原因
     */
    private void handleRetry(DelayMessage message, String errorMsg) {
        int retryCount = message.getRetryCount() != null ? message.getRetryCount() : 0;
        int maxRetry = message.getMaxRetry() != null ? message.getMaxRetry() : DEFAULT_MAX_RETRY;

        // 使用指数退避策略判断是否可以重试
        RetryStrategy.RetryResult retryResult = RetryStrategy.createResult(retryCount, maxRetry);

        if (retryResult.isCanRetry()) {
            // 可以重试：计算下次重试时间，重新放入时间轮
            long nextDelayMs = retryResult.getNextDelayMs();
            int newRetryCount = retryCount + 1;

            // 更新消息状态为待触发
            message.setRetryCount(newRetryCount);
            message.setStatus(DelayMessageStatusEnum.PENDING.getCode());
            message.setExpectTriggerTime(LocalDateTime.now().plusSeconds(nextDelayMs / 1000));
            super.updateById(message);

            log.info("Message will retry with exponential backoff: msgId={}, retryCount={}/{}, delay={}",
                    message.getMsgId(), newRetryCount, maxRetry,
                    RetryStrategy.formatDelay(nextDelayMs));

            // 重新提交到时间轮
            String retryBizParam = String.format("{\"msgId\":%d,\"retryCount\":%d}",
                    message.getMsgId(), newRetryCount);
            timeWheel.addTask(nextDelayMs, () -> triggerMessageByTimeWheel(message.getMsgId()),
                    "DELAY_MESSAGE_RETRY", retryBizParam);

            MetricsManager.recordMessageTrigger("retry");
        } else {
            // 超过重试次数：移入死信队列
            moveToDead(message, errorMsg);
        }

        updatePendingMessagesMetric();
        updateDeadMessagesMetric();
    }

    /**
     * 移入死信队列
     *
     * @param message  原消息
     * @param errorMsg 失败原因
     */
    private void moveToDead(DelayMessage message, String errorMsg) {
        String traceId = message.getTraceId();
        try {
            if (traceId != null) {
                org.slf4j.MDC.put("traceId", traceId);
            }
            log.warn("[死信转移] 移入死信队列: msgId={}, retryCount={}, maxRetry={}, reason={}",
                    message.getMsgId(), message.getRetryCount(), message.getMaxRetry(), errorMsg);

            // 1. 更新原消息状态为失败
            message.setStatus(DelayMessageStatusEnum.FAILED.getCode());
            message.setActualTriggerTime(LocalDateTime.now());
            super.updateById(message);

            // 2. 创建死信记录（同步 traceId、namespaceId，保持链路可追踪）
            DelayMessageDead deadMessage = new DelayMessageDead();
            deadMessage.setMsgId(idGenerator.nextId()); // 新的ID
            deadMessage.setTraceId(traceId);
            deadMessage.setNamespaceId(message.getNamespaceId());
            deadMessage.setTopic(message.getTopic());
            deadMessage.setBizId(message.getBizId());
            deadMessage.setBody(message.getBody());
            deadMessage.setDelayMs(message.getDelayMs());
            deadMessage.setExpectTriggerTime(message.getExpectTriggerTime());
            deadMessage.setActualTriggerTime(message.getActualTriggerTime());
            deadMessage.setStatus(DelayMessageStatusEnum.FAILED.getCode());
            deadMessage.setRetryCount(message.getRetryCount());
            deadMessage.setMaxRetry(message.getMaxRetry());
            deadMessage.setCallbackUrl(message.getCallbackUrl());
            deadMessage.setDeadReason(errorMsg);
            deadMessage.setDeadTime(LocalDateTime.now());

            deadService.save(deadMessage);

            // 3. 记录指标
            MetricsManager.recordMessageTrigger("dead");
            log.info("[死信转移] 完成: msgId={}, deadMsgId={}",
                    message.getMsgId(), deadMessage.getMsgId());
        } finally {
            org.slf4j.MDC.remove("traceId");
        }
    }

    // ==================== HTTP回调 ====================

    /**
     * 回调 URL -> CircuitBreaker name 的安全转换（避免 URL 里含特殊字符影响指标名/文件路径）
     */
    private static String cbNameFor(String callbackUrl) {
        if (callbackUrl == null) return "null";
        // 取 host:port/path 的摘要前缀 + 长度，保证可读且唯一
        String clean = callbackUrl
                .replaceFirst("^https?://", "")
                .replaceAll("[^A-Za-z0-9_\\-./]", "_");
        if (clean.length() > 80) {
            clean = clean.substring(0, 80) + "_" + Math.abs(callbackUrl.hashCode());
        }
        return clean;
    }

    /**
     * 执行HTTP回调（使用带超时配置的 callbackRestTemplate）
     * 连接超时 5s / 读取超时 15s，避免业务接口 hang 住导致线程卡死。
     * <p>
     * 【熔断保护】按 callback_url 维度建立独立 CircuitBreaker：
     *   - 滑动窗口 100 次，失败率阈值 50%
     *   - 熔断打开时保持 30s，再进入半开
     *   - 熔断打开直接抛 CallNotPermittedException → 进入重试/死信
     */
    private void executeHttpCallback(DelayMessage message) {
        String callbackUrl = message.getCallbackUrl();
        String body = message.getBody();

        // 1. 拿到（或创建）对应 URL 的 CircuitBreaker
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(cbNameFor(callbackUrl), CALLBACK_CB_CONFIG);

        log.debug("Executing HTTP callback (cb={}, state={}): url={}, msgId={}",
                cb.getName(), cb.getState(), callbackUrl, message.getMsgId());

        // 熔断打开 -> 直接抛异常进入重试队列（不发送真实 HTTP 请求）
        if (cb.getState() == CircuitBreaker.State.OPEN) {
            log.warn("[回调熔断] 熔断器OPEN, 直接跳过HTTP请求并进入重试: msgId={}, url={}",
                    message.getMsgId(), callbackUrl);
            throw new BusinessException(ErrorCodeEnum.MESSAGE_CALLBACK_FAILED,
                    "回调熔断器已打开，临时跳过请求等待下一次重试");
        }

        try {
            // 2. 构建回调请求体
            String requestBody = String.format("{\"msgId\":%d,\"topic\":\"%s\",\"body\":%s}",
                    message.getMsgId(),
                    message.getTopic(),
                    body != null ? body : "null");

            // 3. 用 CircuitBreaker 包装真正的 HTTP 请求（成功/失败自动累计到滑动窗口）
            String response = cb.executeCallable(() ->
                    callbackRestTemplate.postForObject(callbackUrl, requestBody, String.class));
            log.debug("HTTP callback response: msgId={}, response={}", message.getMsgId(), response);
        } catch (CallNotPermittedException callNotPermitted) {
            // 熔断器 OPEN -> 快速失败
            log.warn("[回调熔断] 不允许调用(CALL_NOT_PERMITTED)，进入重试队列: msgId={}, url={}",
                    message.getMsgId(), callbackUrl);
            throw new BusinessException(ErrorCodeEnum.MESSAGE_CALLBACK_FAILED,
                    "回调熔断器打开中，拒绝请求并重试");
        } catch (Exception e) {
            log.error("HTTP callback failed: msgId={}, url={}, error={}",
                    message.getMsgId(), callbackUrl, e.getMessage());
            throw new BusinessException(ErrorCodeEnum.MESSAGE_CALLBACK_FAILED,
                    String.format("回调通知失败: %s", e.getMessage()));
        }
    }

    // ==================== 消息查询 ====================

    @Override
    public IPage<DelayMessage> pageMessages(DelayMessageQueryDTO queryDTO) {
        Page<DelayMessage> page = new Page<>(queryDTO.getCurrent(), queryDTO.getSize());
        LambdaQueryWrapper<DelayMessage> wrapper = new LambdaQueryWrapper<>();

        if (queryDTO.getTopic() != null && !queryDTO.getTopic().isEmpty()) {
            wrapper.eq(DelayMessage::getTopic, queryDTO.getTopic());
        }

        if (queryDTO.getBizId() != null && !queryDTO.getBizId().isEmpty()) {
            wrapper.eq(DelayMessage::getBizId, queryDTO.getBizId());
        }

        if (queryDTO.getStatus() != null) {
            wrapper.eq(DelayMessage::getStatus, queryDTO.getStatus());
        }

        if (queryDTO.getStartTime() != null) {
            wrapper.ge(DelayMessage::getCreateTime, queryDTO.getStartTime());
        }

        if (queryDTO.getEndTime() != null) {
            wrapper.le(DelayMessage::getCreateTime, queryDTO.getEndTime());
        }

        // 已取消（status = -1）的消息也需要在列表中可见，便于用户确认取消结果
        wrapper.orderByDesc(DelayMessage::getCreateTime);

        return super.page(page, wrapper);
    }

    @Override
    public DelayMessage getMessageById(Long msgId) {
        DelayMessage message = super.getById(msgId);
        if (message == null) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_NOT_FOUND);
        }
        return message;
    }

    @Override
    public DelayMessage getMessageByBizId(String topic, String bizId) {
        LambdaQueryWrapper<DelayMessage> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DelayMessage::getTopic, topic)
                .eq(DelayMessage::getBizId, bizId)
                .last("LIMIT 1");
        return baseMapper.selectOne(wrapper);
    }

    // ==================== 死信管理 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resendDeadMessage(Long msgId, DeadMessageResendDTO resendDTO) {
        DelayMessageDead deadMessage = deadService.getById(msgId);
        if (deadMessage == null) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_DEAD_NOT_FOUND);
        }

        // 1. 创建新消息（重置重试次数）
        DelayMessageCreateDTO dto = new DelayMessageCreateDTO();
        dto.setTopic(deadMessage.getTopic());
        dto.setBizId(deadMessage.getBizId() + "_RESEND_" + System.currentTimeMillis());
        dto.setBody(deadMessage.getBody());

        // 使用自定义延时或原延时
        if (resendDTO != null && resendDTO.getDelayMs() != null) {
            dto.setDelayMs(resendDTO.getDelayMs());
        } else {
            dto.setDelayMs(deadMessage.getDelayMs() != null ? deadMessage.getDelayMs() : MIN_DELAY_MS);
        }

        // 使用自定义回调URL或原URL
        if (resendDTO != null && resendDTO.getCallbackUrl() != null && !resendDTO.getCallbackUrl().isEmpty()) {
            dto.setCallbackUrl(resendDTO.getCallbackUrl());
        } else {
            dto.setCallbackUrl(deadMessage.getCallbackUrl());
        }

        // 重置重试次数
        boolean resetRetry = resendDTO == null || resendDTO.getResetRetryCount() == null || resendDTO.getResetRetryCount();
        dto.setMaxRetry(resetRetry
                ? (deadMessage.getMaxRetry() != null ? deadMessage.getMaxRetry() : DEFAULT_MAX_RETRY)
                : deadMessage.getMaxRetry());

        // 2. 投递新消息
        Long newMsgId = deliverMessage(dto);

        // 3. 更新死信状态为已重发
        deadMessage.setStatus(5); // 5 = 已重发
        deadService.updateById(deadMessage);

        log.info("Dead message resent: deadMsgId={}, newMsgId={}, resetRetry={}",
                msgId, newMsgId, resetRetry);

        MetricsManager.recordMessageTrigger("dead_resend");
        updateDeadMessagesMetric();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchResendDeadMessages(List<Long> msgIds) {
        int successCount = 0;
        List<Long> failedIds = new ArrayList<>();

        for (Long msgId : msgIds) {
            try {
                resendDeadMessage(msgId, null);
                successCount++;
            } catch (Exception e) {
                log.error("Failed to resend dead message: msgId={}", msgId, e);
                failedIds.add(msgId);
            }
        }

        log.info("Batch resend completed: total={}, success={}, failed={}",
                msgIds.size(), successCount, failedIds.size());

        if (!failedIds.isEmpty()) {
            MetricsManager.recordMessageTrigger("dead_resend_failed");
        }

        return successCount;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int resendDeadMessagesByTopic(String topic) {
        LambdaQueryWrapper<DelayMessageDead> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DelayMessageDead::getTopic, topic);
        wrapper.eq(DelayMessageDead::getStatus, DelayMessageStatusEnum.FAILED.getCode());
        List<DelayMessageDead> deadMessages = deadService.list(wrapper);

        int successCount = 0;
        for (DelayMessageDead dead : deadMessages) {
            try {
                resendDeadMessage(dead.getMsgId(), null);
                successCount++;
            } catch (Exception e) {
                log.error("Failed to resend dead message by topic: msgId={}", dead.getMsgId(), e);
            }
        }

        log.info("Topic batch resend completed: topic={}, total={}, success={}",
                topic, deadMessages.size(), successCount);
        return successCount;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDeadMessage(Long msgId) {
        DelayMessageDead deadMessage = deadService.getById(msgId);
        if (deadMessage == null) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_DEAD_NOT_FOUND);
        }

        deadService.removeById(msgId);
        log.info("Dead message deleted: msgId={}, topic={}", msgId, deadMessage.getTopic());
        updateDeadMessagesMetric();
        MetricsManager.recordMessageTrigger("dead_delete");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchDeleteDeadMessages(List<Long> msgIds) {
        int successCount = 0;
        for (Long msgId : msgIds) {
            try {
                deadService.removeById(msgId);
                successCount++;
            } catch (Exception e) {
                log.error("Failed to delete dead message: msgId={}", msgId, e);
            }
        }

        log.info("Batch delete completed: total={}, success={}", msgIds.size(), successCount);
        updateDeadMessagesMetric();

        if (successCount > 0) {
            MetricsManager.recordMessageTrigger("dead_batch_delete");
        }

        return successCount;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteDeadMessagesByTopic(String topic) {
        LambdaQueryWrapper<DelayMessageDead> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DelayMessageDead::getTopic, topic);
        List<DelayMessageDead> deadMessages = deadService.list(wrapper);

        int successCount = 0;
        for (DelayMessageDead dead : deadMessages) {
            try {
                deadService.removeById(dead.getMsgId());
                successCount++;
            } catch (Exception e) {
                log.error("Failed to delete dead message by topic: msgId={}", dead.getMsgId(), e);
            }
        }

        log.info("Topic batch delete completed: topic={}, total={}, success={}",
                topic, deadMessages.size(), successCount);
        updateDeadMessagesMetric();

        if (successCount > 0) {
            MetricsManager.recordMessageTrigger("dead_topic_delete");
        }

        return successCount;
    }

    // ==================== 辅助方法 ====================

    /**
     * 参数校验
     */
    private void validateCreateDTO(DelayMessageCreateDTO dto) {
        if (dto.getTopic() == null || dto.getTopic().isEmpty()) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_TOPIC_EMPTY);
        }

        if (dto.getBizId() == null || dto.getBizId().isEmpty()) {
            throw new BusinessException(ErrorCodeEnum.PARAM_NULL, "业务ID不能为空");
        }

        if (dto.getBody() == null || dto.getBody().isEmpty()) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_BODY_EMPTY);
        }

        if (dto.getDelayMs() == null || dto.getDelayMs() < MIN_DELAY_MS) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_DELAY_INVALID,
                    String.format("延时时间不能小于%d毫秒", MIN_DELAY_MS));
        }

        if (dto.getDelayMs() > MAX_DELAY_MS) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_DELAY_INVALID,
                    "延时时间不能超过24小时");
        }

        if (dto.getMaxRetry() != null && dto.getMaxRetry() > MAX_RETRY_LIMIT) {
            throw new BusinessException(ErrorCodeEnum.PARAM_ERROR,
                    String.format("最大重试次数不能超过%d次", MAX_RETRY_LIMIT));
        }
    }

    /**
     * 更新待触发消息数量指标
     */
    private void updatePendingMessagesMetric() {
        try {
            LambdaQueryWrapper<DelayMessage> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(DelayMessage::getStatus, DelayMessageStatusEnum.PENDING.getCode());
            long count = super.count(wrapper);
            MetricsManager.updatePendingMessages((int) count);
        } catch (Exception e) {
            log.debug("Failed to update pending messages metric", e);
        }
    }

    /**
     * 更新死信消息数量指标
     */
    private void updateDeadMessagesMetric() {
        try {
            long count = deadService.count();
            MetricsManager.updateDeadMessages((int) count);
        } catch (Exception e) {
            log.debug("Failed to update dead messages metric", e);
        }
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<DelayMessage> wrapper, DelayMessage queryWrapper) {
        // 这个方法用于通用分页查询，已被pageMessages方法覆盖
    }

    // ==================== 幂等辅助方法 ====================

    /**
     * 延时消息幂等校验
     * 优先 Redis SETNX；Redis 异常则回退 DB delay_message_idempotent 唯一索引兜底
     */
    private boolean checkMsgIdempotent(Long msgId) {
        String key = MSG_IDEMPOTENT_KEY_PREFIX + msgId;
        try {
            Boolean ok = redisTemplate.opsForValue()
                    .setIfAbsent(key, "1", MSG_IDEMPOTENT_TTL_MS, TimeUnit.MILLISECONDS);
            if (ok != null && ok) {
                return true;
            }
            return false;
        } catch (Exception ex) {
            log.warn("[幂等] Redis不可用，回退到DB幂等表: msgId={}, error={}", msgId, ex.getMessage());
            return fallbackDelayMsgIdempotent(msgId);
        }
    }

    /**
     * DB 幂等兜底：插 delay_message_idempotent，唯一键冲突=重复
     */
    private boolean fallbackDelayMsgIdempotent(Long msgId) {
        try {
            DelayMessageIdempotent record = new DelayMessageIdempotent();
            record.setId(idGenerator.nextId());
            record.setMsgId(msgId);
            record.setExecNode(currentNodeTag());
            record.setCreateTime(LocalDateTime.now());
            delayMsgIdempotentMapper.insert(record);
            log.info("[幂等DB兜底] 首次投递, 已写幂等表: msgId={}", msgId);
            return true;
        } catch (org.springframework.dao.DuplicateKeyException dup) {
            log.warn("[幂等DB兜底] 唯一键冲突，判定已投递: msgId={}", msgId);
            return false;
        } catch (Exception ex) {
            log.error("[幂等DB兜底] 写幂等表失败, 为可用性放行: msgId={}", msgId, ex);
            return true;
        }
    }

    private String currentNodeTag() {
        try {
            java.net.InetAddress addr = java.net.InetAddress.getLocalHost();
            return addr.getHostName() + "/" + addr.getHostAddress();
        } catch (Exception ignore) {
            return "unknown";
        }
    }
}
