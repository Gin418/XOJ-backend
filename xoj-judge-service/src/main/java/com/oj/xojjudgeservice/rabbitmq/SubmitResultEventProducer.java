package com.oj.xojjudgeservice.rabbitmq;

import cn.hutool.json.JSONUtil;
import com.oj.model.dto.competition.CompetitionSubmitResultEvent;
import com.oj.model.entity.QuestionSubmit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 提交结果事件生产者：判题结果落库后发送事件，驱动竞赛服务增量更新排名缓存。
 * 发送失败仅记录日志，不影响判题主流程（榜单缓存可由查询触发懒重建兜底）。
 */
@Component
@Slf4j
public class SubmitResultEventProducer {

    private static final String SUBMIT_RESULT_EXCHANGE = "competition_rank_exchange";

    private static final String SUBMIT_RESULT_ROUTING_KEY = "competition_rank";

    @Resource
    private RabbitTemplate rabbitTemplate;

    /**
     * 发送提交结果事件（非竞赛提交不发送）
     *
     * @param questionSubmit 提交记录（需含竞赛信息与提交时间）
     * @param finalStatus 最终判题状态
     */
    public void sendSubmitFinishedEvent(QuestionSubmit questionSubmit, String finalStatus) {
        if (questionSubmit == null || questionSubmit.getCompetitionId() == null) {
            return;
        }
        CompetitionSubmitResultEvent event = new CompetitionSubmitResultEvent();
        event.setQuestionSubmitId(questionSubmit.getId());
        event.setCompetitionId(questionSubmit.getCompetitionId());
        event.setUserId(questionSubmit.getUserId());
        event.setQuestionId(questionSubmit.getQuestionId());
        event.setStatus(finalStatus);
        event.setCreateTime(questionSubmit.getCreateTime());
        try {
            rabbitTemplate.convertAndSend(SUBMIT_RESULT_EXCHANGE, SUBMIT_RESULT_ROUTING_KEY, JSONUtil.toJsonStr(event));
        } catch (Exception e) {
            log.error("发送提交结果事件失败, questionSubmitId = {}", questionSubmit.getId(), e);
        }
    }
}
