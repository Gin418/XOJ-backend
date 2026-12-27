package com.oj.common.config;


import feign.Request;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import feign.Retryer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;
import java.util.Enumeration;
import java.util.concurrent.TimeUnit;

/**
 * @Author Q
 * @Description Feign 配置：把当前 HTTP 请求的请求头（如网关下发的 X-USER-ID）转发到下游服务，
 * 被各服务 @ComponentScan("com.oj") 扫描生效
 * @Date 2026/11/5 10:00
 * @Version 1.0.0
 **/
@Configuration
public class FeignConfigure implements RequestInterceptor {

    /**
     * 链接超时时间
     */
    private static final int CONNECT_TIME_OUT_MILLIS = 30000;

    /**
     * 返回超时时间
     */
    private static final int READ_TIMEOUT_MILLIS = 30000;

    @Bean
    public Request.Options options() {
        return new Request.Options(CONNECT_TIME_OUT_MILLIS, TimeUnit.MILLISECONDS, READ_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS, true);
    }

    @Bean
    public Retryer feignRetryer() {
        return new Retryer.Default();
    }

    /**
     * 用来直接转发请求头信息到其他服务
     *
     * @param template
     */
    @Override
    public void apply(RequestTemplate template) {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder
                .getRequestAttributes();
        // 非 HTTP 请求线程（MQ 消费、定时任务等）没有请求上下文，无需转发
        if (attributes == null) {
            return;
        }
        HttpServletRequest request = attributes.getRequest();
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames == null) {
            return;
        }
        while (headerNames.hasMoreElements()) {
            String name = headerNames.nextElement();
            String values = request.getHeader(name);
            // content-length 由 Feign 根据实际请求体重新计算，转发会污染请求
            if (name.equalsIgnoreCase("content-length")) {
                continue;
            }
            template.header(name, values);
        }
    }
}
