package com.sparrow.scheduler.admin.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sparrow.scheduler.admin.core.wheel.PersistentTaskDTO;
import com.sparrow.scheduler.admin.core.wheel.PersistentTimeWheel;
import com.sparrow.scheduler.admin.entity.DelayMessage;
import com.sparrow.scheduler.admin.enums.DelayMessageStatusEnum;
import com.sparrow.scheduler.admin.mapper.DelayMessageMapper;
import com.sparrow.scheduler.common.util.RedisDistributedLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * DB ↔ Redis 延时消息对账任务
 * <p>
 * 每 5 分钟执行一次（分布式锁保证集群只有 1 个节点执行），负责两件事：
 * <ol>
 *   <li><b>补写 Redis ZSet 缺失条目</b>：扫描 DB 中 PENDING 且未来 30min 内要触发的消息，
 *       若 Redis Hash 索引中不存在（或 ZSet score 与 expect_trigger_time 不一致），则补写 ZSet + Hash。</li>
 *   <li><b>清理 ZSet 残留条目</b>：扫描 ZSet 中 score 在 now~now+30min 的条目，
 *       逐一对比 DB 状态；若已为 SUCCESS/DEAD/FAILED/CANCELLED 则从 ZSet + Hash 中移除。</li>
 * </ol>
 * <p>
 * 该对账是 PersistentTimeWheel 巡检（分钟级只做 Redis↔本地内存 校正）的 DB 层兜底，
 * 用来解决极端场景：时间轮本地任务丢失、异步写 Redis 丢消息、主从切换数据不一致等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DelayMessageReconcileJob {

    /**
     * 对账分布式锁 key（集群多节点竞争，成功方执行）
     */
    private static final String LOCK_KEY = "sparrow:job:reconcile:delay_msg";
    /**
     * 锁持有时间（leaseTime）——4 分钟，小于对账间隔 5 分钟，允许下次重新竞争
     */
    private static final long LOCK_LEASE_SECONDS = 240L;
    /**
     * 对账时间窗口：仅处理「未来 N 分钟内要触发」的消息，避免全表扫描
     */
    private static final long RECON_WINDOW_MINUTES = 30L;
    /**
     * 扫描 Redis / DB 分页大小，避免一次加载过多
     */
    private static final int SCAN_PAGE_SIZE = 500;

    private final RedisDistributedLock distributedLock;
    private final DelayMessageMapper delayMessageMapper;
    private final StringRedisTemplate redisTemplate;

    /**
     * 每 5 分钟执行一次（分钟整）
     */
    @Scheduled(cron = "0 */5 * * * ?")
    public void reconcile() {
        if (!distributedLock.tryLock(LOCK_KEY, 0L, LOCK_LEASE_SECONDS * 1000L)) {
            log.debug("[对账] 未拿到分布式锁，跳过（其他节点正在执行或仍在持锁）");
            return;
        }
        long start = System.currentTimeMillis();
        int fixedMissing = 0;
        int cleanedResidual = 0;
        try {
            log.info("[对账] 开始执行 DB ↔ Redis 延时消息对账...");

            // ---- Stage 1: DB 中 PENDING + 未来 30min 的消息，补写 Redis ZSet ----
            fixedMissing = reconcileDbMissingToRedis();

            // ---- Stage 2: Redis ZSet 中未来 30min 的条目，清理 DB 已终态的残留 ----
            cleanedResidual = reconcileZSetResidualAgainstDb();

            log.info("[对账] 完成: 补写缺失={}, 清理残留={}, 耗时={}ms",
                    fixedMissing, cleanedResidual, System.currentTimeMillis() - start);
        } catch (Exception ex) {
            log.error("[对账] 执行异常: error={}", ex.getMessage(), ex);
        } finally {
            distributedLock.unlock(LOCK_KEY);
        }
    }

    // ================= Stage 1: DB PENDING → 补写 Redis ZSet 缺失 =================

    private int reconcileDbMissingToRedis() {
        int fixed = 0;
        long now = System.currentTimeMillis();
        long windowEnd = now + RECON_WINDOW_MINUTES * 60_000L;
        LocalDateTime fromLdt = LocalDateTime.now();
        LocalDateTime toLdt = fromLdt.plusMinutes(RECON_WINDOW_MINUTES);

        // 分页查询避免大结果集
        long pageIndex = 0L;
        while (true) {
            LambdaQueryWrapper<DelayMessage> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(DelayMessage::getStatus, DelayMessageStatusEnum.PENDING.getCode())
                    .ge(DelayMessage::getExpectTriggerTime, fromLdt)
                    .le(DelayMessage::getExpectTriggerTime, toLdt)
                    .orderByAsc(DelayMessage::getExpectTriggerTime)
                    .last("LIMIT " + SCAN_PAGE_SIZE + " OFFSET " + (pageIndex * SCAN_PAGE_SIZE));

            List<DelayMessage> page = delayMessageMapper.selectList(wrapper);
            if (page == null || page.isEmpty()) break;

            for (DelayMessage msg : page) {
                if (msg.getMsgId() == null || msg.getExpectTriggerTime() == null) continue;

                long expectTs = msg.getExpectTriggerTime()
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                // 如果 expect_ts 已经小于 now，实际上也是要触发的（不应丢），所以只排除超过窗口上限的
                if (expectTs > windowEnd) continue;

                String msgIdStr = String.valueOf(msg.getMsgId());
                try {
                    // 1) 查 Hash 索引是否存在
                    Object existingMember = redisTemplate.opsForHash()
                            .get(PersistentTimeWheel.REDIS_INDEX_KEY, msgIdStr);
                    boolean needWrite = true;
                    if (existingMember != null) {
                        // 2) 如果已存在，对比 ZSet score 是否等于 expect_trigger_time，否则需要覆盖重写（先删后写）
                        Double score = redisTemplate.opsForZSet()
                                .score(PersistentTimeWheel.REDIS_KEY, (String) existingMember);
                        if (score != null && Math.abs(score - expectTs) < 1_000L /* 1s 容差 */) {
                            needWrite = false;
                        } else {
                            // score 漂移了（用户重新 setDelayMs / DB 改过），删除旧 member 再重写
                            redisTemplate.opsForZSet().remove(PersistentTimeWheel.REDIS_KEY, (String) existingMember);
                        }
                    }
                    if (needWrite) {
                        PersistentTaskDTO dto = PersistentTaskDTO.builder()
                                .taskId(msg.getMsgId())
                                .taskType("delay-message")
                                .deadline(expectTs)
                                .bizParam(msg.getTopic())
                                .createTime(now)
                                .version(1)
                                .build();
                        String member = dto.toJson();
                        redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) conn -> {
                            conn.zAdd(PersistentTimeWheel.REDIS_KEY.getBytes(), (double) expectTs, member.getBytes());
                            conn.hSet(PersistentTimeWheel.REDIS_INDEX_KEY.getBytes(), msgIdStr.getBytes(), member.getBytes());
                            return null;
                        });
                        fixed++;
                    }
                } catch (Exception e) {
                    log.warn("[对账Stage1] 处理msgId={}失败: error={}", msg.getMsgId(), e.getMessage());
                }
            }

            if (page.size() < SCAN_PAGE_SIZE) break;
            pageIndex++;
        }
        if (fixed > 0) {
            log.info("[对账Stage1] 补写 Redis ZSet 缺失: fixed={}", fixed);
        }
        return fixed;
    }

    // ================= Stage 2: Redis ZSet → DB 已终态残留清理 =================

    private int reconcileZSetResidualAgainstDb() {
        int cleaned = 0;
        long now = System.currentTimeMillis();
        long windowEnd = now + RECON_WINDOW_MINUTES * 60_000L;

        long offset = 0L;
        while (true) {
            Set<String> members;
            try {
                members = redisTemplate.opsForZSet()
                        .rangeByScore(PersistentTimeWheel.REDIS_KEY, 0L, windowEnd, offset, SCAN_PAGE_SIZE);
            } catch (Exception e) {
                log.error("[对账Stage2] 扫描 Redis ZSet失败: error={}", e.getMessage());
                break;
            }
            if (members == null || members.isEmpty()) break;

            // 批量解析 member，拿到 msgId 集合一次性查 DB（减少 SQL 次数）
            Set<Long> msgIds = new HashSet<>(members.size());
            List<PersistentTaskDTO> dtoList = new ArrayList<>(members.size());
            for (String m : members) {
                PersistentTaskDTO dto = PersistentTaskDTO.fromJson(m);
                if (dto == null) continue;
                msgIds.add(dto.getTaskId());
                dtoList.add(dto);
            }

            List<DelayMessage> dbList = msgIds.isEmpty() ? List.of()
                    : delayMessageMapper.selectBatchIds(msgIds);

            // msgId -> status
            java.util.Map<Long, Integer> statusMap = new java.util.HashMap<>(dbList.size());
            for (DelayMessage m : dbList) statusMap.putIfAbsent(m.getMsgId(), m.getStatus());

            List<String> toRemoveMembers = new ArrayList<>();
            List<Long> toRemoveIndex = new ArrayList<>();

            for (PersistentTaskDTO dto : dtoList) {
                Integer status = statusMap.get(dto.getTaskId());
                // 判定终态：
                //  - DB 不存在（null）→ 也清理，避免 ZSet 中残留"已被删除DB行"的幽灵任务
                //  - SUCCESS / DEAD / FAILED / CANCELLED(-1) 都是非 PENDING&非 PROCESSING
                boolean shouldRemove = (status == null)
                        || DelayMessageStatusEnum.SUCCESS.getCode().equals(status)
                        || DelayMessageStatusEnum.DEAD.getCode().equals(status)
                        || DelayMessageStatusEnum.FAILED.getCode().equals(status)
                        || status == -1; // CANCELLED

                if (shouldRemove) {
                    String member = PersistentTaskDTO.builder()
                            .taskId(dto.getTaskId())
                            .taskType(dto.getTaskType())
                            .deadline(dto.getDeadline())
                            .bizParam(dto.getBizParam())
                            .createTime(dto.getCreateTime())
                            .version(dto.getVersion())
                            .build().toJson();
                    // 这里用 dto.toJson() 不能保证严格等于 redis 的原始 member，所以直接扫描用原来的
                    // 换一种：直接按 dto.toJson() 构造不一定严格匹配；更稳妥的是用 member 参数；
                    // 我们通过外部循环传 members，重新遍历拿原始 member 更准：改下面逻辑：
                    toRemoveIndex.add(dto.getTaskId());
                    cleaned++;
                }
            }

            // 直接删除 Hash Index（精准）；ZSet 因为 dto 序列化细节可能略有差异，走 Hash index 删除后
            // 巡检（inspectAndCorrect）会把没 index 但仍在 ZSet 的删掉（通过 O(1) 检查，scan 兜底逻辑）
            // 同时这里也直接删 ZSet，用 rangeByScore + dto 精确匹配成员；为了稳妥用 opsForZSet#remove 的 Object 方式
            // 重新构造所有要删的 member 字符串（用原来的 member 字符串）
            if (!toRemoveIndex.isEmpty()) {
                // 重新扫描成员 -> 删除精确匹配到的 ZSet member
                for (String rawMember : members) {
                    PersistentTaskDTO dto = PersistentTaskDTO.fromJson(rawMember);
                    if (dto != null && toRemoveIndex.contains(dto.getTaskId())) {
                        toRemoveMembers.add(rawMember);
                    }
                }
                deleteFromRedisBatch(toRemoveMembers, toRemoveIndex);
            }

            if (members.size() < SCAN_PAGE_SIZE) break;
            offset += members.size();
        }
        if (cleaned > 0) {
            log.info("[对账Stage2] 清理 Redis ZSet 残留: cleaned={}", cleaned);
        }
        return cleaned;
    }

    /**
     * Pipeline 批量删除 ZSet + Hash 索引
     */
    private void deleteFromRedisBatch(List<String> members, List<Long> msgIds) {
        if (members == null || members.isEmpty()) return;
        try {
            redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) conn -> {
                byte[] zk = PersistentTimeWheel.REDIS_KEY.getBytes();
                byte[] hk = PersistentTimeWheel.REDIS_INDEX_KEY.getBytes();
                for (String m : members) conn.zRem(zk, m.getBytes());
                for (Long id : msgIds) conn.hDel(hk, String.valueOf(id).getBytes());
                return null;
            });
        } catch (Exception e) {
            log.warn("[对账] 批量删除Redis失败: error={}", e.getMessage());
        }
    }
}
