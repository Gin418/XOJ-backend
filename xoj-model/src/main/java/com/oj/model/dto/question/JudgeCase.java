package com.oj.model.dto.question;

import lombok.Data;

/**
 * 题目用例
 */
@Data
public class JudgeCase {

    /**
     * 测试点名称（文件名去掉 .in 后缀，如 test1；判题机读取用例时填充，题目编辑流程不传）
     */
    private String name;

    /**
     * 输入用例
     */
    private String input;

    /**
     * 输出用例
     */
    private String output;
}
