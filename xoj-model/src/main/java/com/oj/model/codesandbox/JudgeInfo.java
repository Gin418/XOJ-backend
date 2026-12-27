package com.oj.model.codesandbox;

import lombok.Data;

/**
 * 判题信息
 */
@Data
public class JudgeInfo {


    /**
     * 判题信息
     */
    private String message;

    /**
     * 测试用例总数
     */
    private Integer totalTestCaseCount;

    /**
     * 消耗内存(KB)
     */
    private Long memory;

    /**
     * 消耗时间（ms）
     */
    private Long time;
}
