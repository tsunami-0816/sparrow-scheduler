package com.sparrow.scheduler.admin.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.NodeStatusEnum;
import com.sparrow.scheduler.admin.service.ExecutorNodeService;
import com.sparrow.scheduler.admin.service.ExecutorRegistryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 执行器心跳检测定时任务
 * 每30秒扫描所有节点，超过90秒未心跳的标记为离线
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutorHeartbeatChecker {

    private final ExecutorNodeService nodeService;
    private final ExecutorRegistryService registryService;

    /**
     * 心跳超时时间（秒），超过此时间未收到心跳则标记为离线
     */
    @Value("${sparrow.executor.heartbeat.timeout:90}")
    private Integer heartbeatTimeout;

    /**
     * 心跳检测定时任务
     * 固定每30秒执行一次
     */
    @Scheduled(fixedRate = 30000)
    public void checkHeartbeat() {
        log.debug("[心跳检测] 开始执行心跳检测任务...");
        
        try {
            // 计算超时时间点
            LocalDateTime timeoutThreshold = LocalDateTime.now().minusSeconds(heartbeatTimeout);
            
            // 1. 查询所有在线但心跳超时的节点
            List<ExecutorNode> offlineNodes = findOfflineNodes(timeoutThreshold);
            
            if (offlineNodes.isEmpty()) {
                log.debug("[心跳检测] 无超时节点");
                return;
            }
            
            // 2. 标记这些节点为离线
            nodeService.markOfflineByLastHeartbeatBefore(timeoutThreshold);
            
            // 3. 触发节点离线事件
            for (ExecutorNode node : offlineNodes) {
                registryService.handleNodeOffline(node);
                log.warn("[心跳检测] 节点心跳超时，已标记离线: nodeId={}, address={}", 
                        node.getNodeId(), node.getAddress());
            }
            
            // 4. 更新在线节点数指标
            long onlineCount = registryService.countOnlineNodes();
            log.info("[心跳检测] 完成，本次标记{}个节点离线，当前在线节点数: {}", 
                    offlineNodes.size(), onlineCount);
            
        } catch (Exception e) {
            log.error("[心跳检测] 心跳检测任务执行异常", e);
        }
    }

    /**
     * 查找需要标记为离线的节点
     */
    private List<ExecutorNode> findOfflineNodes(LocalDateTime timeoutThreshold) {
        LambdaQueryWrapper<ExecutorNode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorNode::getStatus, NodeStatusEnum.ONLINE.getCode());
        wrapper.lt(ExecutorNode::getLastHeartbeat, timeoutThreshold);
        return nodeService.list(wrapper);
    }
}