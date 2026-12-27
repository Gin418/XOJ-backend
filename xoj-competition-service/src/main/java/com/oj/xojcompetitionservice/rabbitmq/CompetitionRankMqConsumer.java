package com.oj.xojcompetitionservice.rabbitmq;

import cn.hutool.json.JSONUtil;
import com.oj.model.dto.competition.CompetitionSubmitResultEvent;
import com.oj.xojcompetitionservice.service.CompetitionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 榜单刷新事件消费者：提交成功（competition-service）与判题结果落库（judge-service）后增量更新竞赛排名缓存（实时榜与正式榜）
 */
@Component
@Slf4j
public class CompetitionRankMqConsumer {

    @Resource
    private CompetitionService competitionService;

    @RabbitListener(queues = {CompetitionRankMqConfig.SUBMIT_RESULT_QUEUE})
    public void onMessage(String messageJson) {
        log.info("onSubmitResult message = {}", messageJson);
        try {
            CompetitionSubmitResultEvent event = JSONUtil.toBean(messageJson, CompetitionSubmitResultEvent.class);
            competitionService.refreshRankCacheOnSubmit(event);
        } catch (Exception e) {
            // 处理失败仅记录日志：榜单缓存由查询触发懒重建兜底，避免消息无限重投阻塞队列
            log.error("竞赛排名缓存增量更新失败, message = {}", messageJson, e);
        }
    }
}
