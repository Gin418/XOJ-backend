package com.oj.xojjudgeservice.rabbitmq;

import com.oj.common.constant.RedisConstant;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.enums.JudgeInfoMessageEnum;
import com.oj.xojjudgeservice.judge.JudgeService;
import com.oj.xojserviceclient.service.QuestionFeignClient;
import com.rabbitmq.client.Channel;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Component
@Slf4j
public class MyMessageConsumer {

    @Resource
    private JudgeService judgeService;

    @Resource
    private QuestionFeignClient questionFeignClient;

    @Resource
    private RetryTemplate judgeRetryTemplate;

    @Resource
    private SubmitResultEventProducer submitResultEventProducer;

    @Resource
    private SubmitStatusEventProducer submitStatusEventProducer;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    // 指定程序监听的消息队列和确认机制
    @SneakyThrows
    @RabbitListener(queues = {"code_queue"}, ackMode = "MANUAL")
    public void receiveMessage(String message, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) {
        log.info("receiveMessage message = {}", message);
        long questionSubmitId = Long.parseLong(message);
        try {
            // 判题失败自动重试（重试策略见 judgeRetryTemplate），重试耗尽后消息进入死信队列
            judgeRetryTemplate.execute(context -> {
                try {
                    judgeService.doJudge(questionSubmitId);
                } catch (Exception e) {
                    // 异常后把提交状态改回等待判题，保证下次重试能重新进入判题
                    judgeService.restoreSubmitStatus(questionSubmitId);
                    throw e;
                }
                return null;
            });
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("判题失败，重试耗尽，消息进入死信队列, questionSubmitId = {}", questionSubmitId, e);
            channel.basicNack(deliveryTag, false, false);
        }
    }

    // 死信队列监听：判题重试耗尽仍失败的提交，状态置为系统错误
    @SneakyThrows
    @RabbitListener(queues = {"code_queue.dlx"}, ackMode = "MANUAL")
    public void receiveDlxMessage(String message, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) {
        log.error("receiveDlxMessage message = {}", message);
        try {
            long questionSubmitId = Long.parseLong(message);
            // 仅当提交仍处于处理中状态时才改为系统错误，避免覆盖已完成的判题结果
            QuestionSubmit questionSubmit = questionFeignClient.getQuestionSubmitById(questionSubmitId);
            String status = questionSubmit != null ? questionSubmit.getStatus() : null;
            if (status == null || JudgeInfoMessageEnum.WAITING_JUDGE.getValue().equals(status)
                    || JudgeInfoMessageEnum.COMPILING.getValue().equals(status)
                    || JudgeInfoMessageEnum.JUDGING.getValue().equals(status)) {
                QuestionSubmit questionSubmitUpdate = new QuestionSubmit();
                questionSubmitUpdate.setId(questionSubmitId);
                questionSubmitUpdate.setStatus(JudgeInfoMessageEnum.INTERNAL_ERROR.getValue());
                boolean update = questionFeignClient.updateQuestionSubmitById(questionSubmitUpdate);
                if (!update) {
                    log.error("死信处理：提交状态更新失败, questionSubmitId = {}", questionSubmitId);
                } else {
                    // 最终状态已落库，清除 Redis 中的过程状态
                    stringRedisTemplate.delete(RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + questionSubmitId);
                    // 通知竞赛服务更新榜单缓存（失败仅记录日志，不影响死信处理流程）
                    submitResultEventProducer.sendSubmitFinishedEvent(questionSubmit, JudgeInfoMessageEnum.INTERNAL_ERROR.getValue());
                    // 广播状态变更事件，由 user-service 通过 SSE 推送给提交者
                    submitStatusEventProducer.sendSubmitStatusEvent(questionSubmitId, questionSubmit.getUserId(),
                            JudgeInfoMessageEnum.INTERNAL_ERROR.getValue());
                }
            } else {
                log.warn("死信处理：提交已有最终状态，跳过覆盖, questionSubmitId = {}, status = {}",
                        questionSubmitId, status);
            }
        } catch (Exception e) {
            log.error("死信处理异常, message = {}", message, e);
        } finally {
            channel.basicAck(deliveryTag, false);
        }
    }
}