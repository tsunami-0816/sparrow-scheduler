package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 随机路由策略
 * <p>
 * 随机选择一个在线节点，适合无状态的任务场景。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class RandomRouter implements ExecutorRouter {

    @Override
    public String getStrategyType() {
        return RouteStrategyEnum.RANDOM.getCode();
    }

    @Override
    public ExecutorNode select(List<ExecutorNode> nodes, String taskKey) {
        validateNodes(nodes);

        int index = ThreadLocalRandom.current().nextInt(nodes.size());
        ExecutorNode selected = nodes.get(index);
        
        log.debug("[随机路由] 选中节点: index={}, nodeId={}, address={}", 
                index, selected.getNodeId(), selected.getAddress());
        
        return selected;
    }
}
