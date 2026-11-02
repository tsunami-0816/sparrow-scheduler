package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 轮询路由策略
 * <p>
 * 按顺序依次选择节点，记录当前位置，原子自增。
 * 支持按应用维度独立计数。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class RoundRobinRouter implements ExecutorRouter {

    /**
     * 轮询计数器：appId -> counter
     */
    private final ConcurrentHashMap<Long, AtomicInteger> counterMap = new ConcurrentHashMap<>();

    @Override
    public String getStrategyType() {
        return RouteStrategyEnum.ROUND_ROBIN.getCode();
    }

    @Override
    public ExecutorNode select(List<ExecutorNode> nodes, String taskKey) {
        validateNodes(nodes);

        // 使用节点ID的哈希作为分组键，或者默认使用固定key
        Long appId = nodes.get(0).getAppId();
        AtomicInteger counter = counterMap.computeIfAbsent(appId, k -> new AtomicInteger(0));
        
        // 原子自增，确保线程安全
        int index = Math.abs(counter.getAndIncrement()) % nodes.size();
        
        ExecutorNode selected = nodes.get(index);
        log.debug("[轮询路由] 选中节点: index={}, nodeId={}, address={}", 
                index, selected.getNodeId(), selected.getAddress());
        
        return selected;
    }

    /**
     * 重置指定应用的轮询计数器
     *
     * @param appId 应用ID
     */
    public void resetCounter(Long appId) {
        counterMap.remove(appId);
        log.info("[轮询路由] 重置计数器: appId={}", appId);
    }

    /**
     * 重置所有轮询计数器
     */
    public void resetAll() {
        counterMap.clear();
        log.info("[轮询路由] 重置所有计数器");
    }
}
