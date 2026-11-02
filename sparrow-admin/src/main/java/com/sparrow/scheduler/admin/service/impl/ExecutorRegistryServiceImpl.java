package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sparrow.scheduler.admin.dto.ExecutorHeartbeatDTO;
import com.sparrow.scheduler.admin.dto.ExecutorRegisterDTO;
import com.sparrow.scheduler.admin.dto.ExecutorUnregisterDTO;
import com.sparrow.scheduler.admin.entity.ExecutorApp;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.NodeStatusEnum;
import com.sparrow.scheduler.admin.mapper.ExecutorAppMapper;
import com.sparrow.scheduler.admin.service.ExecutorAppService;
import com.sparrow.scheduler.admin.service.ExecutorNodeService;
import com.sparrow.scheduler.admin.service.ExecutorRegistryService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 执行器注册服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutorRegistryServiceImpl implements ExecutorRegistryService {

    private final ExecutorAppMapper appMapper;
    private final ExecutorNodeService nodeService;
    private final ExecutorAppService appService;
    private final MeterRegistry meterRegistry;

    // 在线节点数计数器
    private final AtomicLong onlineNodesCount = new AtomicLong(0);

    /**
     * 注册执行器节点
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long register(ExecutorRegisterDTO dto) {
        String appName = dto.getAppName();
        String address = dto.getAddress();

        // 1. 查询或创建应用
        ExecutorApp app = getAppByName(appName);
        if (app == null) {
            app = createApp(dto);
            log.info("[执行器注册] 创建新应用: appName={}, appId={}", appName, app.getAppId());
        }

        // 2. 查询或创建节点
        ExecutorNode node = nodeService.getByAddress(address);
        boolean isNewNode = (node == null);

        if (isNewNode) {
            node = createNode(app.getAppId(), address, dto.getWeight());
            log.info("[执行器注册] 注册新节点: appName={}, address={}, nodeId={}", appName, address, node.getNodeId());
        } else {
            // 节点已存在，更新信息
            node.setAppId(app.getAppId());
            node.setWeight(dto.getWeight());
            node.setLastHeartbeat(LocalDateTime.now());
            node.setStatus(NodeStatusEnum.ONLINE.getCode());
            nodeService.updateById(node);
            log.info("[执行器注册] 节点重新注册: appName={}, address={}, nodeId={}", appName, address, node.getNodeId());
        }

        // 3. 触发节点上线事件
        handleNodeOnline(node);

        // 4. 注册在线节点数指标
        registerOnlineNodesMetric();

        return node.getNodeId();
    }

    /**
     * 心跳上报
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean heartbeat(ExecutorHeartbeatDTO dto) {
        ExecutorNode node = getNodeByAppNameAndAddress(dto.getAppName(), dto.getAddress());
        if (node == null) {
            log.warn("[心跳上报] 节点不存在: appName={}, address={}", dto.getAppName(), dto.getAddress());
            return false;
        }

        // 更新心跳时间
        LocalDateTime now = LocalDateTime.now();
        node.setLastHeartbeat(now);

        // 如果节点之前是离线状态，且不是手动下线，则标记为上线
        // 手动下线的节点（manualOffline=1）不被心跳自动恢复，需手动点"上线"
        boolean isManualOffline = node.getManualOffline() != null && node.getManualOffline() == 1;
        if (NodeStatusEnum.OFFLINE.getCode().equals(node.getStatus()) && !isManualOffline) {
            node.setStatus(NodeStatusEnum.ONLINE.getCode());
            log.info("[心跳上报] 节点重新上线: appName={}, address={}", dto.getAppName(), dto.getAddress());
            handleNodeOnline(node);
        }

        nodeService.updateById(node);
        log.debug("[心跳上报] 更新心跳: appName={}, address={}, time={}, manualOffline={}",
                dto.getAppName(), dto.getAddress(), now, isManualOffline);

        return true;
    }

    /**
     * 注销执行器节点
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean unregister(ExecutorUnregisterDTO dto) {
        ExecutorNode node = getNodeByAppNameAndAddress(dto.getAppName(), dto.getAddress());
        if (node == null) {
            log.warn("[执行器注销] 节点不存在: appName={}, address={}", dto.getAppName(), dto.getAddress());
            return false;
        }

        // 标记为离线
        node.setStatus(NodeStatusEnum.OFFLINE.getCode());
        node.setUpdateTime(LocalDateTime.now());
        nodeService.updateById(node);

        // 触发节点离线事件
        handleNodeOffline(node);
        
        log.info("[执行器注销] 节点已下线: appName={}, address={}, nodeId={}", 
                dto.getAppName(), dto.getAddress(), node.getNodeId());

        // 更新在线节点数
        updateOnlineNodesCount();

        return true;
    }

    /**
     * 根据应用名和地址获取节点
     */
    @Override
    public ExecutorNode getNodeByAppNameAndAddress(String appName, String address) {
        // 先根据地址查询节点
        ExecutorNode node = nodeService.getByAddress(address);
        if (node == null) {
            return null;
        }

        // 验证应用名是否匹配
        ExecutorApp app = appMapper.selectById(node.getAppId());
        if (app == null || !appName.equals(app.getAppName())) {
            return null;
        }

        return node;
    }

    /**
     * 处理节点上线事件
     */
    @Override
    public void handleNodeOnline(ExecutorNode node) {
        ExecutorApp app = appMapper.selectById(node.getAppId());
        String appName = app != null ? app.getAppName() : "unknown";
        
        log.info("[节点上线] 应用: {}, 地址: {}, 节点ID: {}", appName, node.getAddress(), node.getNodeId());
        
        // TODO: 发送节点上线通知（如Webhook、邮件等）
        
        // 更新在线节点数
        updateOnlineNodesCount();
    }

    /**
     * 处理节点离线事件
     */
    @Override
    public void handleNodeOffline(ExecutorNode node) {
        ExecutorApp app = appMapper.selectById(node.getAppId());
        String appName = app != null ? app.getAppName() : "unknown";
        
        log.info("[节点离线] 应用: {}, 地址: {}, 节点ID: {}", appName, node.getAddress(), node.getNodeId());
        
        // TODO: 发送节点离线告警（如Webhook、邮件等）
    }

    /**
     * 统计在线节点数
     */
    @Override
    public long countOnlineNodes() {
        LambdaQueryWrapper<ExecutorNode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorNode::getStatus, NodeStatusEnum.ONLINE.getCode());
        return nodeService.count(wrapper);
    }

    /**
     * 根据应用名查询应用
     */
    private ExecutorApp getAppByName(String appName) {
        LambdaQueryWrapper<ExecutorApp> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorApp::getAppName, appName);
        return appMapper.selectOne(wrapper);
    }

    /**
     * 创建应用
     */
    private ExecutorApp createApp(ExecutorRegisterDTO dto) {
        ExecutorApp app = new ExecutorApp();
        app.setAppName(dto.getAppName());
        app.setAppDesc(dto.getAppDesc());
        app.setRouteStrategy("ROUND_ROBIN"); // 默认轮询路由
        app.setStatus(1); // 默认启用
        appMapper.insert(app);
        return app;
    }

    /**
     * 创建节点
     */
    private ExecutorNode createNode(Long appId, String address, Integer weight) {
        ExecutorNode node = new ExecutorNode();
        node.setAppId(appId);
        node.setAddress(address);
        node.setWeight(weight);
        node.setLastHeartbeat(LocalDateTime.now());
        node.setStatus(NodeStatusEnum.ONLINE.getCode());
        nodeService.save(node);
        return node;
    }

    /**
     * 更新在线节点数
     */
    private void updateOnlineNodesCount() {
        long count = countOnlineNodes();
        onlineNodesCount.set(count);
    }

    /**
     * 注册在线节点数指标
     */
    private void registerOnlineNodesMetric() {
        try {
            Gauge.builder("sparrow_executor_online_nodes", onlineNodesCount, AtomicLong::get)
                    .description("Number of online executor nodes")
                    .register(meterRegistry);
        } catch (Exception e) {
            // 指标已注册，忽略异常
        }
    }
}