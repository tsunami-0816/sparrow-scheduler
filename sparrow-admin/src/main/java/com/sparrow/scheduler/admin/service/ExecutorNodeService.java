package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import java.time.LocalDateTime;
import java.util.List;

public interface ExecutorNodeService extends BaseService<ExecutorNode> {

    ExecutorNode getByNodeId(Long nodeId);

    ExecutorNode getByAddress(String address);

    List<ExecutorNode> listByAppId(Long appId);

    List<ExecutorNode> listOnlineByAppId(Long appId);

    IPage<ExecutorNode> pageByAppId(Long appId, Integer current, Integer size);

    boolean updateHeartbeat(Long nodeId);

    void markOfflineByLastHeartbeatBefore(LocalDateTime beforeTime);
}
