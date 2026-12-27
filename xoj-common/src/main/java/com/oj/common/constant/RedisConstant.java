package com.oj.common.constant;

/**
 * Redis 常量
 */
public interface RedisConstant {

    /**
     * 判题过程状态缓存 key 前缀：判题进行中的中间状态（编译中 / 测评中）仅写入 Redis 不落库，
     * 沙箱执行完成得到最终状态落库后删除该 key
     */
    String JUDGE_SUBMIT_STATUS_KEY_PREFIX = "judge:submit:status:";

    /**
     * 判题过程状态缓存过期时间（分钟），兜底清理判题中断后残留的中间状态
     */
    long JUDGE_SUBMIT_STATUS_TTL_MINUTES = 10;

    /**
     * 提交限流 key 前缀：同一用户提交代码的滑动窗口计数
     */
    String SUBMIT_RATE_LIMIT_KEY_PREFIX = "submit:rate:";

    /**
     * 提交限流窗口时长（毫秒）：10 秒内最多提交 SUBMIT_RATE_LIMIT_MAX_COUNT 次
     */
    long SUBMIT_RATE_LIMIT_WINDOW_MILLIS = 10_000L;

    /**
     * 提交限流窗口内最大提交次数
     */
    long SUBMIT_RATE_LIMIT_MAX_COUNT = 5L;

}
