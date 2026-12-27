package com.oj.model.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 单个测试用例的执行情况（逐用例判题结果，序列化进提交 judgeInfo JSON 的 cases 数组）
 */
@Data
public class JudgeCaseResult implements Serializable {

    /**
     * 未运行：遇到错误用例提前停止后，后续用例未执行
     */
    public static final String NOT_RUN = "NOT_RUN";

    /**
     * 测试点名称（文件名去掉 .in 后缀，如 test1）
     */
    private String testCaseName;

    /**
     * 该用例耗时（ms）
     */
    private Long time;

    /**
     * 该用例内存（KB）
     */
    private Long memory;

    /**
     * 用例级判定状态（大写蛇形，与 JudgeInfoMessageEnum 枚举名一致）：
     * ACCEPTED / PRESENTATION_ERROR / WRONG_ANSWER / TIME_LIMIT_EXCEEDED /
     * MEMORY_LIMIT_EXCEEDED / SIGNALLED / NONZERO_EXIT_STATUS / NOT_RUN
     */
    private String status;

    /**
     * 用例判题顺序（从 1 开始）
     */
    private Integer orderNo;

    private static final long serialVersionUID = 1L;
}
