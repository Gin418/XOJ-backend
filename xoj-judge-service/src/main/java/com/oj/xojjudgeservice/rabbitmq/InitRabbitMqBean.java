package com.oj.xojjudgeservice.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

/**
 * 用于创建测试程序用到的交换机和队列（只用在程序启动前执行一次）
 * 声明式创建：将 Queue、Exchange、Binding 注册为 Bean，
 * 由 RabbitAdmin 在应用启动时自动声明到 Broker（与监听器使用同一连接配置）
 */
@Configuration
public class InitRabbitMqBean {

    // 交换机名称
    private static final String CODE_EXCHANGE_NAME = "code_exchange";

    // 队列名称
    private static final String CODE_QUEUE_NAME = "code_queue";

    // 路由键
    private static final String CODE_ROUTING_KEY = "my_routingKey";

    // 死信交换机名称
    private static final String CODE_DLX_EXCHANGE_NAME = "code_dlx_exchange";

    // 死信队列名称
    private static final String CODE_DLX_QUEUE_NAME = "code_queue.dlx";

    // 死信路由键
    private static final String CODE_DLX_ROUTING_KEY = "my_routingKey.dlx";

    // 提交结果事件交换机名称（与 competition-service 的声明保持参数一致）
    private static final String SUBMIT_RESULT_EXCHANGE_NAME = "competition_rank_exchange";

    // 提交结果事件队列名称
    private static final String SUBMIT_RESULT_QUEUE_NAME = "competition_rank_queue";

    // 提交结果事件路由键
    private static final String SUBMIT_RESULT_ROUTING_KEY = "competition_rank";

    // 提交状态广播交换机名称（user-service 侧需保持一致）
    private static final String SUBMIT_STATUS_EXCHANGE_NAME = "submit_status_exchange";

    // 声明持久化队列：消费失败被 basicNack(requeue=false) 的消息会转入死信队列，避免丢失
    @Bean
    public Queue codeQueue() {
        return QueueBuilder.durable(CODE_QUEUE_NAME)
                .deadLetterExchange(CODE_DLX_EXCHANGE_NAME)
                .deadLetterRoutingKey(CODE_DLX_ROUTING_KEY)
                .build();
    }

    // 声明持久化交换机
    @Bean
    public DirectExchange codeExchange() {
        return new DirectExchange(CODE_EXCHANGE_NAME, true, false);
    }

    // 将队列绑定到交换机
    @Bean
    public Binding codeQueueBinding() {
        return BindingBuilder.bind(codeQueue()).to(codeExchange()).with(CODE_ROUTING_KEY);
    }

    // 声明持久化死信交换机
    @Bean
    public DirectExchange codeDlxExchange() {
        return new DirectExchange(CODE_DLX_EXCHANGE_NAME, true, false);
    }

    // 声明持久化死信队列
    @Bean
    public Queue codeDlxQueue() {
        return new Queue(CODE_DLX_QUEUE_NAME, true);
    }

    // 将死信队列绑定到死信交换机
    @Bean
    public Binding codeDlxQueueBinding() {
        return BindingBuilder.bind(codeDlxQueue()).to(codeDlxExchange()).with(CODE_DLX_ROUTING_KEY);
    }

    // 声明提交状态广播交换机：fanout 广播到所有 user-service 实例（各实例推送给本地连接的 SSE 客户端）
    @Bean
    public FanoutExchange submitStatusExchange() {
        return new FanoutExchange(SUBMIT_STATUS_EXCHANGE_NAME, true, false);
    }

    // 声明提交结果事件持久化队列：competition-service 宕机期间消息堆积，重启后继续消费
    @Bean
    public Queue submitResultQueue() {
        return new Queue(SUBMIT_RESULT_QUEUE_NAME, true);
    }

    // 声明提交结果事件持久化交换机
    @Bean
    public DirectExchange submitResultExchange() {
        return new DirectExchange(SUBMIT_RESULT_EXCHANGE_NAME, true, false);
    }

    // 将提交结果事件队列绑定到交换机
    @Bean
    public Binding submitResultQueueBinding() {
        return BindingBuilder.bind(submitResultQueue()).to(submitResultExchange()).with(SUBMIT_RESULT_ROUTING_KEY);
    }

    // 判题重试模板：首次执行失败后最多重试 3 次（共 4 次尝试），指数退避（1s/2s/4s/8s 封顶）
    @Bean
    public RetryTemplate judgeRetryTemplate() {
        RetryTemplate retryTemplate = new RetryTemplate();
        ExponentialBackOffPolicy backOffPolicy = new ExponentialBackOffPolicy();
        backOffPolicy.setInitialInterval(1000);
        backOffPolicy.setMultiplier(2.0);
        backOffPolicy.setMaxInterval(8000);
        retryTemplate.setBackOffPolicy(backOffPolicy);
        retryTemplate.setRetryPolicy(new SimpleRetryPolicy(4));
        return retryTemplate;
    }
}
