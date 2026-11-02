package com.sparrow.scheduler.admin.core.router;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 一致性哈希路由策略
 * <p>
 * 基于任务ID计算哈希，相同任务始终路由到同一节点。
 * 使用虚拟节点保证哈希均衡，节点变更时自动重建哈希环。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class ConsistentHashRouter implements ExecutorRouter {

    /**
     * 虚拟节点数量
     */
    private static final int VIRTUAL_NODE_COUNT = 150;

    /**
     * 哈希环：哈希值 -> 节点地址
     */
    private SortedMap<Long, String> ring = new TreeMap<>();

    /**
     * 节点地址 -> 实际节点映射
     */
    private final Map<String, ExecutorNode> nodeMap = new ConcurrentHashMap<>();

    /**
     * 读写锁，保证并发安全
     */
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * 哈希环缓存（基于节点列表的hash，避免重复构建）
     */
    private volatile String lastRingKey;

    @Override
    public String getStrategyType() {
        return RouteStrategyEnum.CONSISTENT_HASH.getCode();
    }

    @Override
    public ExecutorNode select(List<ExecutorNode> nodes, String taskKey) {
        validateNodes(nodes);

        // 检查是否需要重建哈希环
        String ringKey = generateRingKey(nodes);
        if (!ringKey.equals(lastRingKey)) {
            rebuildRing(nodes);
            lastRingKey = ringKey;
        }

        // 根据taskKey计算哈希
        long hash = hash(taskKey);
        
        // 在哈希环上查找顺时针方向的第一个节点
        String address = getNodeFromRing(hash, nodes);
        
        if (address == null) {
            // 哈希环为空，返回第一个节点
            log.warn("[一致性哈希] 哈希环为空，返回第一个节点");
            return nodes.get(0);
        }

        ExecutorNode selected = nodeMap.get(address);
        if (selected == null) {
            // 从当前节点列表中查找
            selected = nodes.stream()
                    .filter(n -> n.getAddress().equals(address))
                    .findFirst()
                    .orElse(nodes.get(0));
        }

        log.debug("[一致性哈希] taskKey={}, hash={}, selectedNode={}", 
                taskKey, hash, selected.getAddress());
        
        return selected;
    }

    /**
     * 重建哈希环
     */
    private void rebuildRing(List<ExecutorNode> nodes) {
        lock.writeLock().lock();
        try {
            ring.clear();
            nodeMap.clear();

            for (ExecutorNode node : nodes) {
                nodeMap.put(node.getAddress(), node);
                
                // 为每个物理节点创建虚拟节点
                for (int i = 0; i < VIRTUAL_NODE_COUNT; i++) {
                    String virtualNodeKey = node.getAddress() + "#" + i;
                    long hash = hash(virtualNodeKey);
                    ring.put(hash, node.getAddress());
                }
            }

            log.info("[一致性哈希] 重建哈希环完成: 物理节点数={}, 虚拟节点数={}, 总虚拟节点={}", 
                    nodes.size(), VIRTUAL_NODE_COUNT, ring.size());
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 从哈希环获取节点
     */
    private String getNodeFromRing(long hash, List<ExecutorNode> nodes) {
        lock.readLock().lock();
        try {
            if (ring.isEmpty()) {
                return null;
            }

            // 查找顺时针方向第一个节点
            SortedMap<Long, String> tailMap = ring.tailMap(hash);
            if (!tailMap.isEmpty()) {
                return tailMap.get(tailMap.firstKey());
            }

            // 到尾部了，回到头部
            return ring.get(ring.firstKey());
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 生成哈希环缓存key
     */
    private String generateRingKey(List<ExecutorNode> nodes) {
        StringBuilder sb = new StringBuilder();
        for (ExecutorNode node : nodes) {
            sb.append(node.getNodeId()).append(",").append(node.getAddress()).append(";");
        }
        return sb.toString();
    }

    /**
     * 哈希算法（MD5 + 取模）
     */
    private long hash(String key) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(key.getBytes());
            
            // 取前8字节转换为long
            long hash = 0;
            for (int i = 0; i < 8; i++) {
                hash = (hash << 8) | (digest[i] & 0xFF);
            }
            return Math.abs(hash);
        } catch (NoSuchAlgorithmException e) {
            // fallback: 使用String的hashCode
            return Math.abs(key.hashCode());
        }
    }

    /**
     * 获取哈希环大小
     */
    public int getRingSize() {
        lock.readLock().lock();
        try {
            return ring.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 强制重建哈希环（节点变更时调用）
     */
    public void forceRebuild(List<ExecutorNode> nodes) {
        rebuildRing(nodes);
        lastRingKey = generateRingKey(nodes);
    }
}
