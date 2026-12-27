package com.oj.xojcompetitionservice.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 提交结果事件队列声明：与 judge-service 的声明保持参数一致（Broker 上幂等），
 * 本服务宕机期间消息堆积在持久化队列，重启后继续消费
 */
@Configuration
public class CompetitionRankMqConfig {

    public static final String SUBMIT_RESULT_EXCHANGE = "competition_rank_exchange";

    public static final String SUBMIT_RESULT_QUEUE = "competition_rank_queue";

    public static final String SUBMIT_RESULT_ROUTING_KEY = "competition_rank";

    @Bean
    public DirectExchange submitResultExchange() {
        return new DirectExchange(SUBMIT_RESULT_EXCHANGE, true, false);
    }

    @Bean
    public Queue submitResultQueue() {
        return new Queue(SUBMIT_RESULT_QUEUE, true);
    }

    @Bean
    public Binding submitResultQueueBinding() {
        return BindingBuilder.bind(submitResultQueue()).to(submitResultExchange()).with(SUBMIT_RESULT_ROUTING_KEY);
    }
}
