package com.sparrow.scheduler.admin.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.dto.DeadMessageQueryDTO;
import com.sparrow.scheduler.admin.dto.DeadMessageResendDTO;
import com.sparrow.scheduler.admin.entity.DelayMessageDead;
import com.sparrow.scheduler.admin.service.DelayMessageDeadService;
import com.sparrow.scheduler.admin.service.DelayMessageService;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 死信消息管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/notify/dead")
@RequiredArgsConstructor
@Tag(name = "死信消息管理", description = "延时消息死信队列管理接口")
public class DelayMessageDeadController {

    private final DelayMessageDeadService deadService;
    private final DelayMessageService messageService;

    /**
     * 分页查询死信消息列表
     */
    @GetMapping("/list")
    @Operation(summary = "分页查询死信消息", description = "支持多条件筛选查询死信消息")
    public Result<IPage<DelayMessageDead>> list(DeadMessageQueryDTO queryDTO) {
        IPage<DelayMessageDead> page = deadService.pageDeadMessages(queryDTO);
        return Result.success(page);
    }

    /**
     * 查询死信消息详情
     */
    @GetMapping("/{msgId}")
    @Operation(summary = "查询死信详情", description = "根据消息ID查询死信消息详情")
    public Result<DelayMessageDead> detail(
            @Parameter(description = "消息ID") @PathVariable Long msgId) {
        DelayMessageDead deadMessage = deadService.getDeadMessageByMsgId(msgId);
        return Result.success(deadMessage);
    }

    /**
     * 根据Topic查询死信消息
     */
    @GetMapping("/topic/{topic}")
    @Operation(summary = "按Topic查询死信", description = "根据消息Topic分页查询死信列表")
    public Result<IPage<DelayMessageDead>> listByTopic(
            @Parameter(description = "消息Topic") @PathVariable String topic,
            @Parameter(description = "当前页") @RequestParam(defaultValue = "1") Integer current,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "10") Integer size) {
        IPage<DelayMessageDead> page = deadService.pageByTopic(topic, current, size);
        return Result.success(page);
    }

    /**
     * 统计指定Topic的死信数量
     */
    @GetMapping("/count/{topic}")
    @Operation(summary = "统计死信数量", description = "统计指定Topic的死信消息数量")
    public Result<Long> countByTopic(
            @Parameter(description = "消息Topic") @PathVariable String topic) {
        long count = deadService.countByTopic(topic);
        return Result.success(count);
    }

    /**
     * 人工重发单条死信消息
     */
    @PostMapping("/resend/{msgId}")
    @Operation(summary = "重发死信", description = "人工重发单条死信消息，重置重试次数")
    public Result<Boolean> resendDeadMessage(
            @Parameter(description = "消息ID") @PathVariable Long msgId,
            @RequestBody(required = false) DeadMessageResendDTO resendDTO) {
        messageService.resendDeadMessage(msgId, resendDTO);
        return Result.success(true);
    }

    /**
     * 批量重发死信消息
     */
    @PostMapping("/resend/batch")
    @Operation(summary = "批量重发死信", description = "批量重发多条死信消息")
    public Result<Integer> batchResendDeadMessages(@RequestBody List<Long> msgIds) {
        int count = messageService.batchResendDeadMessages(msgIds);
        return Result.success(count);
    }

    /**
     * 批量重发指定Topic的所有死信
     */
    @PostMapping("/resend/topic/{topic}")
    @Operation(summary = "按Topic重发死信", description = "批量重发指定Topic的所有死信消息")
    public Result<Integer> resendByTopic(
            @Parameter(description = "消息Topic") @PathVariable String topic) {
        int count = messageService.resendDeadMessagesByTopic(topic);
        return Result.success(count);
    }

    /**
     * 删除单条死信消息
     */
    @DeleteMapping("/{msgId}")
    @Operation(summary = "删除死信", description = "删除指定的死信消息")
    public Result<Boolean> deleteDeadMessage(
            @Parameter(description = "消息ID") @PathVariable Long msgId) {
        messageService.deleteDeadMessage(msgId);
        return Result.success(true);
    }

    /**
     * 批量删除死信消息
     */
    @DeleteMapping("/batch")
    @Operation(summary = "批量删除死信", description = "批量删除指定的死信消息")
    public Result<Integer> batchDeleteDeadMessages(@RequestBody List<Long> msgIds) {
        int count = messageService.batchDeleteDeadMessages(msgIds);
        return Result.success(count);
    }

    /**
     * 删除指定Topic的所有死信
     */
    @DeleteMapping("/topic/{topic}")
    @Operation(summary = "按Topic删除死信", description = "删除指定Topic的所有死信消息")
    public Result<Integer> deleteByTopic(
            @Parameter(description = "消息Topic") @PathVariable String topic) {
        int count = messageService.deleteDeadMessagesByTopic(topic);
        return Result.success(count);
    }
}
