package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 路由策略工厂
 * <p>
 * 根据路由策略枚举动态获取对应实现，采用策略模式。
 * 支持扩展自定义策略。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class RouterFactory {

    /**
     * 策略缓存：策略类型 -> 策略实现
     */
    private final Map<String, ExecutorRouter> routerMap = new ConcurrentHashMap<>();

    /**
     * 构造函数自动注册所有内置策略
     */
    public RouterFactory() {
        registerStrategy(new RoundRobinRouter());
        registerStrategy(new RandomRouter());
        registerStrategy(new ConsistentHashRouter());
        registerStrategy(new FailoverRouter());
        registerStrategy(new LeastBusyRouter());
        // 额外注册 FIRST 策略（选择第一个）
        registerStrategy(new FirstRouter());
        
        log.info("[路由工厂] 已注册策略数量: {}", routerMap.size());
    }

    /**
     * 注册路由策略
     *
     * @param router 策略实现
     */
    public void registerStrategy(ExecutorRouter router) {
        routerMap.put(router.getStrategyType(), router);
        log.debug("[路由工厂] 注册策略: type={}", router.getStrategyType());
    }

    /**
     * 根据策略类型获取路由策略
     *
     * @param strategyType 策略类型编码
     * @return 路由策略实现
     * @throws IllegalArgumentException 当策略不存在时
     */
    public ExecutorRouter getRouter(String strategyType) {
        ExecutorRouter router = routerMap.get(strategyType);
        if (router == null) {
            throw new IllegalArgumentException("未找到路由策略: " + strategyType);
        }
        return router;
    }

    /**
     * 根据枚举获取路由策略
     *
     * @param strategyEnum 策略枚举
     * @return 路由策略实现
     */
    public ExecutorRouter getRouter(RouteStrategyEnum strategyEnum) {
        return getRouter(strategyEnum.getCode());
    }

    /**
     * 执行路由选择
     *
     * @param strategyType 策略类型
     * @param nodes        节点列表
     * @param taskKey      任务标识
     * @return 选中的节点
     */
    public ExecutorNode select(String strategyType, List<ExecutorNode> nodes, String taskKey) {
        ExecutorRouter router = getRouter(strategyType);
        return router.select(nodes, taskKey);
    }

    /**
     * 执行路由选择（带重试）
     *
     * @param strategyType 策略类型
     * @param nodes        节点列表
     * @param taskKey      任务标识
     * @param maxRetry     最大重试次数
     * @param exclude      排除的节点ID
     * @return 选中的节点
     */
    public ExecutorNode selectWithRetry(String strategyType, List<ExecutorNode> nodes, 
                                        String taskKey, int maxRetry, Long... exclude) {
        ExecutorRouter router = getRouter(strategyType);
        return router.selectWithRetry(nodes, taskKey, maxRetry, exclude);
    }

    /**
     * 获取所有已注册的策略类型
     */
    public Map<String, ExecutorRouter> getAllRouters() {
        return routerMap;
    }

    /**
     * 检查策略是否已注册
     */
    public boolean hasStrategy(String strategyType) {
        return routerMap.containsKey(strategyType);
    }

    /**
     * 移除策略
     */
    public boolean removeStrategy(String strategyType) {
        ExecutorRouter removed = routerMap.remove(strategyType);
        if (removed != null) {
            log.info("[路由工厂] 移除策略: type={}", strategyType);
            return true;
        }
        return false;
    }

    /**
     * 内置：第一个节点路由策略
     */
    private static class FirstRouter implements ExecutorRouter {

        @Override
        public String getStrategyType() {
            return RouteStrategyEnum.FIRST.getCode();
        }

        @Override
        public ExecutorNode select(List<ExecutorNode> nodes, String taskKey) {
            validateNodes(nodes);
            return nodes.get(0);
        }
    }
}
