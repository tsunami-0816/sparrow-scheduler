package com.sparrow.scheduler.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.core.scheduler.TaskExecutorRouter;
import com.sparrow.scheduler.admin.entity.ExecutorApp;
import com.sparrow.scheduler.admin.service.ExecutorAppService;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 执行器应用管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/executors/apps")
@RequiredArgsConstructor
@Tag(name = "执行器应用管理", description = "执行器应用的增删改查")
public class ExecutorAppController {

    private final ExecutorAppService executorAppService;
    private final TaskExecutorRouter taskExecutorRouter;

    @GetMapping("/page")
    @Operation(summary = "分页查询执行器应用列表")
    public Result<IPage<ExecutorApp>> page(
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String appName) {
        Page<ExecutorApp> page = new Page<>(current, size);
        LambdaQueryWrapper<ExecutorApp> wrapper = new LambdaQueryWrapper<>();
        if (status != null) {
            wrapper.eq(ExecutorApp::getStatus, status);
        }
        if (appName != null && !appName.isEmpty()) {
            wrapper.like(ExecutorApp::getAppName, appName);
        }
        wrapper.orderByDesc(ExecutorApp::getCreateTime);
        IPage<ExecutorApp> result = executorAppService.page(page, wrapper);
        return Result.success(result);
    }

    @GetMapping("/list")
    @Operation(summary = "查询所有执行器应用（下拉选择用）")
    public Result<List<ExecutorApp>> list() {
        return Result.success(executorAppService.list());
    }

    @GetMapping("/{appId}/jobs")
    @Operation(summary = "获取执行器应用上注册的Job列表（下拉选择用）")
    public Result<List<String>> listJobs(@PathVariable Long appId) {
        // 调用执行器 /api/jobs 接口拉取 @SparrowJob 注册的 jobName 列表
        return Result.success(taskExecutorRouter.fetchJobsFromExecutor(appId));
    }

    @GetMapping("/{appId}")
    @Operation(summary = "获取执行器应用详情")
    public Result<ExecutorApp> getById(@PathVariable Long appId) {
        return Result.success(executorAppService.getByAppId(appId));
    }

    @PostMapping
    @Operation(summary = "创建执行器应用")
    public Result<Long> create(@RequestBody ExecutorApp app) {
        executorAppService.save(app);
        log.info("创建执行器应用: appId={}, appName={}", app.getAppId(), app.getAppName());
        return Result.success(app.getAppId());
    }

    @PutMapping("/{appId}")
    @Operation(summary = "更新执行器应用")
    public Result<Void> update(@PathVariable Long appId, @RequestBody ExecutorApp app) {
        app.setAppId(appId);
        executorAppService.updateById(app);
        return Result.success();
    }

    @DeleteMapping("/{appId}")
    @Operation(summary = "删除执行器应用")
    public Result<Void> delete(@PathVariable Long appId) {
        executorAppService.removeById(appId);
        log.info("删除执行器应用: appId={}", appId);
        return Result.success();
    }
}
