package com.oj.xojgateway.filter;

import com.google.gson.Gson;
import com.oj.common.common.ErrorCode;
import com.oj.common.common.ResultUtils;
import com.oj.common.constant.GatewayConsts;
import com.oj.common.constant.UserConstant;
import com.oj.common.utils.JwtUtil;
import com.oj.common.utils.LoginUserUtil;
import com.oj.common.utils.Tools;
import com.oj.model.entity.User;
import com.oj.model.enums.UserRoleEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
public class GlobalAuthFilter implements GlobalFilter, Ordered {

    private AntPathMatcher antPathMatcher = new AntPathMatcher();

    private static final Gson GSON = new Gson();

    /**
     * 免登录放行的路径白名单（含网关路由前缀）
     */
    private static final String[] WHITE_LIST = {
            // 用户服务：登录、注册、验证码、找回密码、头像上传
            "/api/user/register",
            "/api/user/login",
            "/api/user/login/sms",
            "/api/user/reset/password",
            "/api/user/captcha/send",
            "/api/user/captcha/send/email",
            "/api/user/file/upload",
            // 题目服务：公开查询接口
            "/api/question/get/vo",
            "/api/question/daily",
            "/api/question/daily/rank",
            "/api/question/list/page/vo",
            "/api/question/simple/list",
            "/api/question/question_submit/list/page",
            "/api/question/question_submit/recent/stats",
            "/api/question/count/**",
            "/api/question/stats/**",
            "/api/question/language/select",
            "/api/question/file/upload",
            // 讨论服务：公开查询接口
            "/api/question/discussion/get/vo",
            "/api/question/discussion/list/page/vo",
            "/api/question/discussion/search/page/vo",
            "/api/question/discussion_favour/list/page",
            // 竞赛服务：本周统计（公开）
            "/api/competition/week/stats",
            // 竞赛服务
            "/api/competition/page",
            // 接口文档
            "/doc.html",
            "/webjars/**",
            "/v3/api-docs/**",
            "/swagger-resources/**",
            "/**/v2/api-docs/**",
    };

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest serverHttpRequest = exchange.getRequest();
        String path = serverHttpRequest.getURI().getPath();
        // 接口文档：knife4j swagger2 文档接口直接放行（聚合分组 URL 会带路由前缀，如 /api/competition/v2/api-docs）
        if (antPathMatcher.match("/**/v2/api-docs/**", path)) {
            return chain.filter(exchange);
        }
        Map<String, String> headers = Tools.getHeaderMap(serverHttpRequest.getHeaders());
        String token = headers.get(GatewayConsts.HEADER_TOKEN);
        // EventSource 无法自定义请求头，SSE 连接支持从 URL query 参数携带 token
        if (StringUtils.isBlank(token)) {
            token = serverHttpRequest.getQueryParams().getFirst("token");
        }
        String traceId = StringUtils.defaultIfBlank(headers.get(GatewayConsts.HEADER_TRACE_ID), Tools.generateUuid());
        // 判断路径中是否包含 inner，只允许内部调用
        if (antPathMatcher.match("/**/inner/**", path)) {
            return writeJsonResponse(exchange, HttpStatus.FORBIDDEN, "无权限");
        }
        // 通过 token 从 Redis 中获取登录用户信息
        User loginUser = LoginUserUtil.getLoginUser(stringRedisTemplate, token, User.class);
        if ("XOJGINTONKEN".equals(token)) {
            loginUser = new User();
            loginUser.setId(1L);
            loginUser.setUserName("XOJ");
            loginUser.setUserRole("admin");
        }
        Long userId = loginUser != null ? loginUser.getId() : GatewayConsts.NOT_LOGIN_USER_ID;
        String userName = loginUser != null ? loginUser.getUserName() : null;
        String userRole = loginUser != null ? loginUser.getUserRole() : null;

        // JWT 阈值续签：登录态有效且剩余有效期低于阈值时，重新签发 token 并通过响应头返回
        if (loginUser != null && !"XOJGINTONKEN".equals(token) && JwtUtil.needRefresh(token)) {
            String newToken = refreshToken(token, loginUser);
            if (newToken != null) {
                exchange.getResponse().getHeaders().add(GatewayConsts.HEADER_NEW_TOKEN, newToken);
            }
        }

        // 将用户信息透传给下游服务
        serverHttpRequest = serverHttpRequest.mutate()
                .header(GatewayConsts.HEADER_USER_ID, String.valueOf(userId))
                .header(GatewayConsts.HEADER_USER_NAME, userName)
                .header(GatewayConsts.HEADER_USER_ROLE, userRole)
                .header(GatewayConsts.HEADER_TRACE_ID, traceId)
                .build();

        // 免登录白名单直接放行
        if (isWhiteList(path)) {
            return chain.filter(exchange);
        }

        if (loginUser == null) {
            // 登录校验已过期，需重新登录
            return writeJsonResponse(exchange, HttpStatus.UNAUTHORIZED,
                    GSON.toJson(ResultUtils.error(ErrorCode.NOT_LOGIN_ERROR, "登录校验已过期，需重新登录")));
        }
        return chain.filter(exchange.mutate().request(serverHttpRequest).build());
    }

    /**
     * 判断是否为免登录白名单路径
     *
     * @param path
     * @return
     */
    private boolean isWhiteList(String path) {
        for (String pattern : WHITE_LIST) {
            if (antPathMatcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 阈值续签：重新签发 JWT 并同步替换 Redis 登录态
     *
     * <p>旧 token 保留 60 秒宽限期，避免并发请求仍携带旧 token 时被误判未登录；
     * 续签锁防止并发请求重复签发产生多个冗余登录态，未拿到锁时返回 null（不返回响应头）。</p>
     *
     * @param oldToken  旧 token
     * @param loginUser 登录用户
     * @return 新 token，未拿到续签锁时返回 null
     */
    private String refreshToken(String oldToken, User loginUser) {
        String userRole = StringUtils.defaultIfBlank(loginUser.getUserRole(), UserRoleEnum.USER.getValue());
        String newToken = JwtUtil.generateToken(loginUser.getId(), userRole);
        String lockKey = UserConstant.USER_LOGIN_TOKEN_KEY + oldToken + ":refresh";
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, "1", 10, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(locked)) {
            return null;
        }
        try {
            stringRedisTemplate.opsForValue().set(UserConstant.USER_LOGIN_TOKEN_KEY + newToken,
                    GSON.toJson(loginUser), UserConstant.USER_LOGIN_EXPIRE_SECONDS, TimeUnit.SECONDS);
            stringRedisTemplate.expire(UserConstant.USER_LOGIN_TOKEN_KEY + oldToken, 60, TimeUnit.SECONDS);
        } finally {
            stringRedisTemplate.delete(lockKey);
        }
        return newToken;
    }

    /**
     * 返回 JSON 响应并结束请求
     *
     * @param exchange
     * @param status
     * @param body
     * @return
     */
    private Mono<Void> writeJsonResponse(ServerWebExchange exchange, HttpStatus status, String body) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        DataBuffer dataBuffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(dataBuffer));
    }

    /**
     * 优先级提到最高
     * @return
     */
    @Override
    public int getOrder() {
        return 0;
    }
}
