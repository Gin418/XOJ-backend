package com.oj.xojcompetitionservice.rabbitmq;

import cn.hutool.json.JSONUtil;
import com.oj.model.dto.competition.CompetitionSubmitResultEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 榜单刷新事件生产者：提交成功后发送事件，由消费者异步增量更新竞赛排名缓存。
 * 发送失败仅记录日志，不影响提交主流程（榜单缓存可由查询触发懒重建兜底）。
 */
@Component
@Slf4j
public class CompetitionRankEventProducer {

    @Resource
    private RabbitTemplate rabbitTemplate;

    /**
     * 发送榜单刷新事件（与判题完成事件共用同一交换机/队列，消费者统一按用户重算榜单）
     *
     * @param competitionId 竞赛 id
     * @param userId 提交用户 id
     * @param questionSubmitId 提交记录 id
     */
    public void sendSubmitEvent(long competitionId, long userId, long questionSubmitId) {
        CompetitionSubmitResultEvent event = new CompetitionSubmitResultEvent();
        event.setCompetitionId(competitionId);
        event.setUserId(userId);
        event.setQuestionSubmitId(questionSubmitId);
        try {
            rabbitTemplate.convertAndSend(CompetitionRankMqConfig.SUBMIT_RESULT_EXCHANGE,
                    CompetitionRankMqConfig.SUBMIT_RESULT_ROUTING_KEY, JSONUtil.toJsonStr(event));
        } catch (Exception e) {
            log.error("发送榜单刷新事件失败, competitionId = {}, userId = {}, questionSubmitId = {}",
                    competitionId, userId, questionSubmitId, e);
        }
    }
}
