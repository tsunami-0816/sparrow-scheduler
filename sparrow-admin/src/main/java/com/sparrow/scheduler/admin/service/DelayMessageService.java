package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.dto.DeadMessageResendDTO;
import com.sparrow.scheduler.admin.dto.DelayMessageCreateDTO;
import com.sparrow.scheduler.admin.dto.DelayMessageQueryDTO;
import com.sparrow.scheduler.admin.entity.DelayMessage;

import java.util.List;

/**
 * 延时消息服务接口
 */
public interface DelayMessageService extends BaseService<DelayMessage> {

    /**
     * 投递延时消息
     *
     * @param dto 消息创建DTO
     * @return 消息ID
     */
    Long deliverMessage(DelayMessageCreateDTO dto);

    /**
     * 取消延时消息
     *
     * @param msgId 消息ID
     * @return 是否取消成功
     */
    boolean cancelMessage(Long msgId);

    /**
     * 根据业务ID取消消息
     *
     * @param topic 消息Topic
     * @param bizId 业务ID
     * @return 是否取消成功
     */
    boolean cancelMessageByBizId(String topic, String bizId);

    /**
     * 触发延时消息到期执行（内部使用）
     *
     * @param msgId 消息ID
     */
    void triggerMessageByTimeWheel(Long msgId);

    /**
     * 回调结果收尾（异步回调线程内调用，独立事务）
     * <p>
     * 为了避免本类内部调用绕过 Spring 代理丢失事务，
     * 结果处理逻辑暴露在接口里，方便外部/内部调用都走代理。
     *
     * @param msgId     消息ID
     * @param success   是否成功
     * @param errorMsg  失败原因（success=false 时使用）
     */
    void doFinishCallbackExecution(Long msgId, boolean success, String errorMsg);

    /**
     * 分页查询消息
     *
     * @param queryDTO 查询条件
     * @return 分页结果
     */
    IPage<DelayMessage> pageMessages(DelayMessageQueryDTO queryDTO);

    /**
     * 根据ID查询消息
     *
     * @param msgId 消息ID
     * @return 消息详情
     */
    DelayMessage getMessageById(Long msgId);

    /**
     * 根据业务ID查询消息（用于幂等校验）
     *
     * @param topic 消息Topic
     * @param bizId 业务ID
     * @return 消息（如果存在）
     */
    DelayMessage getMessageByBizId(String topic, String bizId);

    // ==================== 死信管理接口 ====================

    /**
     * 人工重发单条死信消息
     *
     * @param msgId     死信消息ID
     * @param resendDTO 重发参数（可选）
     */
    void resendDeadMessage(Long msgId, DeadMessageResendDTO resendDTO);

    /**
     * 批量重发死信消息
     *
     * @param msgIds 死信消息ID列表
     * @return 成功重发数量
     */
    int batchResendDeadMessages(List<Long> msgIds);

    /**
     * 重发指定Topic的所有死信
     *
     * @param topic 消息Topic
     * @return 成功重发数量
     */
    int resendDeadMessagesByTopic(String topic);

    /**
     * 删除单条死信消息
     *
     * @param msgId 死信消息ID
     */
    void deleteDeadMessage(Long msgId);

    /**
     * 批量删除死信消息
     *
     * @param msgIds 死信消息ID列表
     * @return 成功删除数量
     */
    int batchDeleteDeadMessages(List<Long> msgIds);

    /**
     * 删除指定Topic的所有死信
     *
     * @param topic 消息Topic
     * @return 成功删除数量
     */
    int deleteDeadMessagesByTopic(String topic);
}
