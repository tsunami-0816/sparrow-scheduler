package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 忙碌转移路由策略
 * <p>
 * 选择当前排队任务数最少的节点，实现负载均衡。
 * 基于节点当前待执行任务数统计。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class LeastBusyRouter implements ExecutorRouter {

    /**
     * 节点任务计数：nodeId -> 待执行任务数
     */
    private final Map<Long, AtomicInteger> nodeTaskCountMap = new ConcurrentHashMap<>();

    /**
     * 节点成功执行计数：nodeId -> 成功执行次数（用于优先选择稳定节点）
     */
    private final Map<Long, AtomicInteger> nodeSuccessCountMap = new ConcurrentHashMap<>();

    @Override
    public String getStrategyType() {
        return RouteStrategyEnum.LEAST_BUSY.getCode();
    }

    @Override
    public ExecutorNode select(List<ExecutorNode> nodes, String taskKey) {
        validateNodes(nodes);

        ExecutorNode selected = null;
        int minTaskCount = Integer.MAX_VALUE;

        // 遍历所有节点，选择任务数最少的
        for (ExecutorNode node : nodes) {
            int taskCount = getNodeTaskCount(node.getNodeId());
            
            // 如果任务数相同，优先选择成功次数多的（更稳定）
            if (taskCount < minTaskCount || 
                (taskCount == minTaskCount && selected != null && 
                 getNodeSuccessCount(node.getNodeId()) > getNodeSuccessCount(selected.getNodeId()))) {
                minTaskCount = taskCount;
                selected = node;
            }
        }

        if (selected == null) {
            // 理论上不会到这里，因为已经validate过
            selected = nodes.get(0);
            log.warn("[忙碌转移路由] 未找到最小负载节点，返回第一个节点");
        }

        log.debug("[忙碌转移路由] 选中节点: nodeId={}, address={}, currentTasks={}", 
                selected.getNodeId(), selected.getAddress(), minTaskCount);

        return selected;
    }

    /**
     * 获取节点当前任务数
     */
    public int getNodeTaskCount(Long nodeId) {
        return nodeTaskCountMap.computeIfAbsent(nodeId, k -> new AtomicInteger(0)).get();
    }

    /**
     * 增加节点任务数（任务开始执行时调用）
     */
    public void incrementTaskCount(Long nodeId) {
        nodeTaskCountMap.computeIfAbsent(nodeId, k -> new AtomicInteger(0)).incrementAndGet();
        log.debug("[忙碌转移路由] 节点任务数+1: nodeId={}, currentTasks={}", 
                nodeId, getNodeTaskCount(nodeId));
    }

    /**
     * 减少节点任务数（任务执行完成时调用）
     */
    public void decrementTaskCount(Long nodeId) {
        AtomicInteger counter = nodeTaskCountMap.get(nodeId);
        if (counter != null) {
            int newCount = counter.decrementAndGet();
            if (newCount < 0) {
                // 防止负数
                counter.set(0);
            }
            log.debug("[忙碌转移路由] 节点任务数-1: nodeId={}, currentTasks={}", 
                    nodeId, newCount);
        }
    }

    /**
     * 记录成功执行
     */
    public void recordSuccess(Long nodeId) {
        nodeSuccessCountMap.computeIfAbsent(nodeId, k -> new AtomicInteger(0)).incrementAndGet();
    }

    /**
     * 获取节点成功执行次数
     */
    public int getNodeSuccessCount(Long nodeId) {
        return nodeSuccessCountMap.computeIfAbsent(nodeId, k -> new AtomicInteger(0)).get();
    }

    /**
     * 重置指定节点的统计
     */
    public void resetNodeStats(Long nodeId) {
        nodeTaskCountMap.remove(nodeId);
        nodeSuccessCountMap.remove(nodeId);
        log.info("[忙碌转移路由] 重置节点统计: nodeId={}", nodeId);
    }

    /**
     * 获取所有节点的负载信息
     */
    public Map<Long, Integer> getAllNodeTaskCounts() {
        Map<Long, Integer> result = new ConcurrentHashMap<>();
        for (Map.Entry<Long, AtomicInteger> entry : nodeTaskCountMap.entrySet()) {
            result.put(entry.getKey(), entry.getValue().get());
        }
        return result;
    }

    /**
     * 获取平均任务数
     */
    public double getAverageTaskCount() {
        if (nodeTaskCountMap.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (AtomicInteger count : nodeTaskCountMap.values()) {
            total += count.get();
        }
        return (double) total / nodeTaskCountMap.size();
    }

    /**
     * 清理不存在的节点统计
     */
    public void cleanupNodeStats(List<ExecutorNode> activeNodes) {
        for (Long nodeId : nodeTaskCountMap.keySet()) {
            if (activeNodes.stream().noneMatch(n -> n.getNodeId().equals(nodeId))) {
                nodeTaskCountMap.remove(nodeId);
                nodeSuccessCountMap.remove(nodeId);
                log.info("[忙碌转移路由] 清理无效节点统计: nodeId={}", nodeId);
            }
        }
    }
}
