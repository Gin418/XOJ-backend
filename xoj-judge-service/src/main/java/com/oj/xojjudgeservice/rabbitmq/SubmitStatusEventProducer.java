package com.oj.xojjudgeservice.rabbitmq;

import cn.hutool.json.JSONUtil;
import com.oj.model.dto.questionsubmit.SubmitStatusEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 提交状态事件生产者：判题状态变化时（中间状态写缓存 / 最终状态落库）广播事件，
 * 由 user-service 消费并通过 SSE 推送给提交者。
 * 发送失败仅记录日志，不影响判题主流程。
 */
@Component
@Slf4j
public class SubmitStatusEventProducer {

    private static final String SUBMIT_STATUS_EXCHANGE = "submit_status_exchange";

    @Resource
    private RabbitTemplate rabbitTemplate;

    /**
     * 广播提交状态变更事件
     *
     * @param submitId 提交记录 id
     * @param userId 提交用户 id
     * @param status 最新状态（JudgeInfoMessageEnum 值）
     */
    public void sendSubmitStatusEvent(Long submitId, Long userId, String status) {
        SubmitStatusEvent event = new SubmitStatusEvent();
        event.setSubmitId(submitId);
        event.setUserId(userId);
        event.setStatus(status);
        try {
            // fanout 交换机忽略路由键，广播到所有绑定的 user-service 实例
            rabbitTemplate.convertAndSend(SUBMIT_STATUS_EXCHANGE, "", JSONUtil.toJsonStr(event));
        } catch (Exception e) {
            log.error("发送提交状态事件失败, submitId = {}", submitId, e);
        }
    }
}
