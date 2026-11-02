package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.enums.NodeStatusEnum;
import com.sparrow.scheduler.admin.mapper.ExecutorNodeMapper;
import com.sparrow.scheduler.admin.service.ExecutorNodeService;
import com.sparrow.scheduler.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
public class ExecutorNodeServiceImpl extends BaseServiceImpl<ExecutorNodeMapper, ExecutorNode> implements ExecutorNodeService {

    @Override
    public ExecutorNode getByNodeId(Long nodeId) {
        ExecutorNode node = baseMapper.selectById(nodeId);
        if (node == null) {
            throw new BusinessException("执行器节点不存在");
        }
        return node;
    }

    @Override
    public ExecutorNode getByAddress(String address) {
        LambdaQueryWrapper<ExecutorNode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorNode::getAddress, address);
        return baseMapper.selectOne(wrapper);
    }

    @Override
    public List<ExecutorNode> listByAppId(Long appId) {
        LambdaQueryWrapper<ExecutorNode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorNode::getAppId, appId);
        wrapper.orderByDesc(ExecutorNode::getCreateTime);
        return baseMapper.selectList(wrapper);
    }

    @Override
    public List<ExecutorNode> listOnlineByAppId(Long appId) {
        LambdaQueryWrapper<ExecutorNode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorNode::getAppId, appId);
        wrapper.eq(ExecutorNode::getStatus, NodeStatusEnum.ONLINE.getCode());
        wrapper.orderByDesc(ExecutorNode::getLastHeartbeat);
        return baseMapper.selectList(wrapper);
    }

    @Override
    public IPage<ExecutorNode> pageByAppId(Long appId, Integer current, Integer size) {
        Page<ExecutorNode> page = new Page<>(current, size);
        LambdaQueryWrapper<ExecutorNode> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorNode::getAppId, appId);
        wrapper.orderByDesc(ExecutorNode::getCreateTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateHeartbeat(Long nodeId) {
        ExecutorNode node = getByNodeId(nodeId);
        node.setLastHeartbeat(LocalDateTime.now());
        node.setStatus(NodeStatusEnum.ONLINE.getCode());
        int rows = baseMapper.updateById(node);
        return rows > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markOfflineByLastHeartbeatBefore(LocalDateTime beforeTime) {
        LambdaUpdateWrapper<ExecutorNode> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(ExecutorNode::getStatus, NodeStatusEnum.ONLINE.getCode());
        wrapper.lt(ExecutorNode::getLastHeartbeat, beforeTime);
        wrapper.set(ExecutorNode::getStatus, NodeStatusEnum.OFFLINE.getCode());
        wrapper.set(ExecutorNode::getUpdateTime, LocalDateTime.now());
        int rows = baseMapper.update(null, wrapper);
        log.info("标记{}个节点为离线状态", rows);
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<ExecutorNode> wrapper, ExecutorNode queryWrapper) {
        if (queryWrapper.getAppId() != null) {
            wrapper.eq(ExecutorNode::getAppId, queryWrapper.getAppId());
        }
        if (queryWrapper.getAddress() != null && !queryWrapper.getAddress().isEmpty()) {
            wrapper.like(ExecutorNode::getAddress, queryWrapper.getAddress());
        }
        if (queryWrapper.getStatus() != null) {
            wrapper.eq(ExecutorNode::getStatus, queryWrapper.getStatus());
        }
        wrapper.orderByDesc(ExecutorNode::getCreateTime);
    }
}
