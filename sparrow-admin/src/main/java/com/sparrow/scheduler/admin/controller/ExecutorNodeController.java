package com.sparrow.scheduler.admin.controller;

import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.service.ExecutorNodeService;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 执行器节点管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/executors")
@RequiredArgsConstructor
@Tag(name = "执行器节点管理", description = "执行器节点的查询与管理")
public class ExecutorNodeController {

    private final ExecutorNodeService executorNodeService;

    @GetMapping("/apps/{appId}/nodes")
    @Operation(summary = "根据应用ID获取节点列表")
    public Result<List<ExecutorNode>> listByAppId(@PathVariable Long appId) {
        return Result.success(executorNodeService.listByAppId(appId));
    }

    @PostMapping("/apps/{appId}/nodes")
    @Operation(summary = "手动添加执行器节点")
    public Result<Void> addNode(@PathVariable Long appId, @RequestBody ExecutorNode node) {
        node.setAppId(appId);
        executorNodeService.save(node);
        log.info("添加执行器节点: appId={}, address={}", appId, node.getAddress());
        return Result.success();
    }

    @GetMapping("/nodes/{nodeId}")
    @Operation(summary = "获取节点详情")
    public Result<ExecutorNode> getById(@PathVariable Long nodeId) {
        return Result.success(executorNodeService.getByNodeId(nodeId));
    }

    @DeleteMapping("/nodes/{nodeId}")
    @Operation(summary = "移除执行器节点")
    public Result<Void> remove(@PathVariable Long nodeId) {
        executorNodeService.removeById(nodeId);
        log.info("移除执行器节点: nodeId={}", nodeId);
        return Result.success();
    }

    @PutMapping("/nodes/{nodeId}")
    @Operation(summary = "更新节点信息（权重等）")
    public Result<Void> update(@PathVariable Long nodeId, @RequestBody ExecutorNode node) {
        node.setNodeId(nodeId);
        executorNodeService.updateById(node);
        return Result.success();
    }
}
