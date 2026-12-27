package com.oj.xojuserservice.rabbitmq;

import com.google.gson.Gson;
import com.oj.model.dto.questionsubmit.SubmitStatusEvent;
import com.oj.xojuserservice.sse.SseEmitterManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 提交状态消费者：监听提交状态广播队列，
 * 将判题状态变更推送给本实例上连接的提交者 SSE 客户端。
 */
@Component
@Slf4j
public class SubmitStatusMqConsumer {

    private static final Gson GSON = new Gson();

    @Resource
    private SseEmitterManager sseEmitterManager;

    @RabbitListener(queues = "#{submitStatusQueue.name}")
    public void onSubmitStatus(String messageJson) {
        SubmitStatusEvent event = GSON.fromJson(messageJson, SubmitStatusEvent.class);
        if (event == null || event.getUserId() == null) {
            log.warn("收到无效的提交状态事件，忽略: {}", messageJson);
            return;
        }
        // 推送给提交者在本实例上的所有连接（多标签页均可收到）
        sseEmitterManager.sendToUser(event.getUserId(), SseEmitterManager.EVENT_SUBMIT_STATUS, event);
    }
}
