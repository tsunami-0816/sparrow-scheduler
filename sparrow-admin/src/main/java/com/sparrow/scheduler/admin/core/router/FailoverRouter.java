package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 故障转移路由策略
 * <p>
 * 依次尝试节点，直到找到可用节点，全部不可用则抛出异常。
 * 适合对可用性要求高的场景。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class FailoverRouter implements ExecutorRouter {

    /**
     * 当前索引位置（用于下次选择）
     */
    private volatile int currentIndex = 0;

    @Override
    public String getStrategyType() {
        return RouteStrategyEnum.FAILOVER.getCode();
    }

    @Override
    public ExecutorNode select(List<ExecutorNode> nodes, String taskKey) {
        validateNodes(nodes);

        int nodeCount = nodes.size();
        int startIndex = currentIndex;
        
        // 从当前位置开始依次尝试
        for (int i = 0; i < nodeCount; i++) {
            int index = (startIndex + i) % nodeCount;
            ExecutorNode node = nodes.get(index);
            
            // 尝试检查节点可用性
            if (isNodeAvailable(node)) {
                // 更新当前索引到下一个位置
                currentIndex = (index + 1) % nodeCount;
                
                log.debug("[故障转移路由] 选中可用节点: index={}, nodeId={}, address={}", 
                        index, node.getNodeId(), node.getAddress());
                return node;
            }
        }

        // 全部节点不可用
        log.error("[故障转移路由] 所有节点均不可用, 尝试次数={}, 节点数={}", 
                nodeCount, nodeCount);
        throw new RuntimeException("所有执行器节点均不可用");
    }

    @Override
    public ExecutorNode selectWithRetry(List<ExecutorNode> nodes, String taskKey, 
                                        int maxRetry, Long... exclude) {
        validateNodes(nodes);

        // 过滤掉排除的节点
        List<ExecutorNode> availableNodes = new ArrayList<>(nodes);
        if (exclude != null && exclude.length > 0) {
            for (Long excludeId : exclude) {
                availableNodes.removeIf(n -> n.getNodeId().equals(excludeId));
            }
        }

        if (availableNodes.isEmpty()) {
            log.warn("[故障转移路由] 排除后无可用节点，使用全量节点");
            availableNodes = new ArrayList<>(nodes);
        }

        int nodeCount = availableNodes.size();
        int startIndex = currentIndex;
        int attemptCount = 0;

        // 依次尝试，最多尝试 maxRetry+1 次或遍历所有节点
        int maxAttempts = Math.min(maxRetry + 1, nodeCount);
        
        for (int i = 0; i < maxAttempts; i++) {
            int index = (startIndex + i) % nodeCount;
            ExecutorNode node = availableNodes.get(index);
            
            attemptCount++;
            log.debug("[故障转移路由] 尝试第{}次: nodeId={}, address={}", 
                    attemptCount, node.getNodeId(), node.getAddress());
            
            if (isNodeAvailable(node)) {
                currentIndex = (index + 1) % nodeCount;
                log.info("[故障转移路由] 选中可用节点: 尝试次数={}, nodeId={}, address={}", 
                        attemptCount, node.getNodeId(), node.getAddress());
                return node;
            }
        }

        // 全部尝试失败
        log.error("[故障转移路由] 所有尝试均失败, 尝试次数={}, 节点数={}", 
                attemptCount, availableNodes.size());
        throw new RuntimeException("故障转移失败：所有执行器节点均不可用");
    }

    /**
     * 检查节点是否可用
     * <p>
     * 可扩展为真正的健康检查，当前仅基于状态判断
     */
    private boolean isNodeAvailable(ExecutorNode node) {
        // 简单的状态判断：节点不为空即可
        // 实际可扩展为：ping检查、连接数检查等
        return node != null && node.getNodeId() != null;
    }

    /**
     * 获取当前索引位置
     */
    public int getCurrentIndex() {
        return currentIndex;
    }

    /**
     * 重置索引
     */
    public void resetIndex() {
        currentIndex = 0;
        log.info("[故障转移路由] 重置索引");
    }
}
