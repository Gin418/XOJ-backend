package com.oj.xojjudgeservice.judge.strategy;

import com.oj.model.dto.question.JudgeCase;

/**
 * 判题策略
 */
public interface JudgeStrategy {

    /**
     * 判定单个用例：比对实际输出与期望输出
     *
     * @param judgeCase 测试用例（含期望输出）
     * @param actualOutput 沙箱实际输出（未产生输出时为空）
     * @return 用例状态（JudgeInfoMessageEnum：ACCEPTED / PRESENTATION_ERROR / WRONG_ANSWER）
     */
    String judgeCase(JudgeCase judgeCase, String actualOutput);
}
