package com.sparrow.scheduler.admin.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.dto.DelayMessageCreateDTO;
import com.sparrow.scheduler.admin.dto.DelayMessageQueryDTO;
import com.sparrow.scheduler.admin.entity.DelayMessage;
import com.sparrow.scheduler.admin.service.DelayMessageService;
import com.sparrow.scheduler.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 延时消息控制器
 */
@RestController
@RequestMapping("/api/delay-messages")
@RequiredArgsConstructor
public class DelayMessageController {

    private final DelayMessageService delayMessageService;

    /**
     * 投递延时消息
     *
     * @param dto 消息创建DTO
     * @return 消息ID
     */
    @PostMapping
    public Result<Long> deliverMessage(@RequestBody DelayMessageCreateDTO dto) {
        Long msgId = delayMessageService.deliverMessage(dto);
        return Result.success(msgId);
    }

    /**
     * 根据ID查询消息详情
     *
     * @param msgId 消息ID
     * @return 消息详情
     */
    @GetMapping("/{msgId}")
    public Result<DelayMessage> getMessage(@PathVariable Long msgId) {
        DelayMessage message = delayMessageService.getMessageById(msgId);
        return Result.success(message);
    }

    /**
     * 根据业务ID查询消息
     *
     * @param topic 消息Topic
     * @param bizId 业务ID
     * @return 消息详情
     */
    @GetMapping("/by-biz-id")
    public Result<DelayMessage> getMessageByBizId(@RequestParam String topic,
                                                   @RequestParam String bizId) {
        DelayMessage message = delayMessageService.getMessageByBizId(topic, bizId);
        return Result.success(message);
    }

    /**
     * 分页查询消息列表
     *
     * @param queryDTO 查询条件
     * @return 分页结果
     */
    @GetMapping("/page")
    public Result<IPage<DelayMessage>> pageMessages(DelayMessageQueryDTO queryDTO) {
        IPage<DelayMessage> page = delayMessageService.pageMessages(queryDTO);
        return Result.success(page);
    }

    /**
     * 取消延时消息
     *
     * @param msgId 消息ID
     * @return 是否取消成功
     */
    @PostMapping("/{msgId}/cancel")
    public Result<Boolean> cancelMessage(@PathVariable Long msgId) {
        boolean result = delayMessageService.cancelMessage(msgId);
        return Result.success(result);
    }

    /**
     * 根据业务ID取消消息
     *
     * @param topic 消息Topic
     * @param bizId 业务ID
     * @return 是否取消成功
     */
    @PostMapping("/cancel-by-biz-id")
    public Result<Boolean> cancelMessageByBizId(@RequestParam String topic,
                                                 @RequestParam String bizId) {
        boolean result = delayMessageService.cancelMessageByBizId(topic, bizId);
        return Result.success(result);
    }
}
