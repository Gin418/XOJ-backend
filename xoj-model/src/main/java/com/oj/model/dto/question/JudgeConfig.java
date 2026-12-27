package com.oj.model.dto.question;

import lombok.Data;

/**
 * 题目配置
 */
@Data
public class JudgeConfig {

    /**
     * 时间限制（ms）
     */
    private Long timeLimit;

    /**
     * 内存限制（MB）
     */
    private Long memoryLimit;

    /**
     * 判题模式（JudgeModeEnum 的 value）：exact 精确匹配（默认）、ignore_whitespace 忽略空白、
     * float_precision 浮点精度、multi_answer 多答案、testlib TESTLIB
     */
    private String judgeMode;

    /**
     * 浮点误差容限（float_precision 模式使用，默认 1e-6）
     */
    private Double epsilon;
}
