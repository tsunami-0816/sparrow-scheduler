package com.sparrow.scheduler.admin.service;

import com.sparrow.scheduler.admin.dto.ExecutorHeartbeatDTO;
import com.sparrow.scheduler.admin.dto.ExecutorRegisterDTO;
import com.sparrow.scheduler.admin.dto.ExecutorUnregisterDTO;
import com.sparrow.scheduler.admin.entity.ExecutorNode;

/**
 * 执行器注册服务接口
 */
public interface ExecutorRegistryService {

    /**
     * 注册执行器节点
     *
     * @param dto 注册请求
     * @return 节点ID
     */
    Long register(ExecutorRegisterDTO dto);

    /**
     * 心跳上报
     *
     * @param dto 心跳请求
     * @return 是否成功
     */
    boolean heartbeat(ExecutorHeartbeatDTO dto);

    /**
     * 注销执行器节点
     *
     * @param dto 注销请求
     * @return 是否成功
     */
    boolean unregister(ExecutorUnregisterDTO dto);

    /**
     * 根据应用名和地址获取节点
     *
     * @param appName 应用名
     * @param address 地址
     * @return 节点
     */
    ExecutorNode getNodeByAppNameAndAddress(String appName, String address);

    /**
     * 处理节点上线事件
     *
     * @param node 节点
     */
    void handleNodeOnline(ExecutorNode node);

    /**
     * 处理节点离线事件
     *
     * @param node 节点
     */
    void handleNodeOffline(ExecutorNode node);

    /**
     * 统计在线节点数
     *
     * @return 在线节点数
     */
    long countOnlineNodes();
}