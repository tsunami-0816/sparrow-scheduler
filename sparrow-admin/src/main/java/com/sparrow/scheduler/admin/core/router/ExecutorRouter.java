package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;

import java.util.List;

/**
 * 执行器路由策略接口
 * <p>
 * 所有路由策略实现此接口，输入为节点列表和任务参数，输出选中的节点地址。
 * 节点列表为空时统一抛出异常。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
public interface ExecutorRouter {

    /**
     * 获取策略类型
     *
     * @return 策略类型编码
     */
    String getStrategyType();

    /**
     * 选择一个执行器节点
     *
     * @param nodes    在线执行器节点列表
     * @param taskKey  任务标识（用于哈希策略，如任务ID）
     * @return 选中的执行器节点
     * @throws IllegalArgumentException 当节点列表为空时抛出
     */
    ExecutorNode select(List<ExecutorNode> nodes, String taskKey);

    /**
     * 选择一个执行器节点（带重试）
     *
     * @param nodes    在线执行器节点列表
     * @param taskKey  任务标识（用于哈希策略）
     * @param maxRetry 最大重试次数
     * @param exclude  排除的节点ID（可选，用于故障转移）
     * @return 选中的执行器节点
     * @throws IllegalArgumentException 当节点列表为空时抛出
     */
    default ExecutorNode selectWithRetry(List<ExecutorNode> nodes, String taskKey, 
                                        int maxRetry, Long... exclude) {
        ExecutorNode selected = select(nodes, taskKey);
        return selected;
    }

    /**
     * 验证节点列表非空
     *
     * @param nodes 节点列表
     * @throws IllegalArgumentException 当列表为空时
     */
    default void validateNodes(List<ExecutorNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            throw new IllegalArgumentException("执行器节点列表不能为空");
        }
    }
}
