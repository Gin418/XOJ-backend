package com.oj.xojjudgeservice.judge.strategy;

import com.oj.model.dto.question.JudgeCase;
import com.oj.model.enums.JudgeInfoMessageEnum;

/**
 * 忽略空白判题策略：压缩所有连续空白后比较，相等即 AC（不区分格式错误），否则 WA。
 * 适用于输出允许任意空白布局的题目
 */
public class IgnoreWhitespaceJudgeStrategy implements JudgeStrategy {

    @Override
    public String judgeCase(JudgeCase judgeCase, String actualOutput) {
        String expected = JudgeOutputUtils.compressWhitespace(
                JudgeOutputUtils.normalizeOutput(judgeCase.getOutput()));
        String actual = JudgeOutputUtils.compressWhitespace(
                JudgeOutputUtils.normalizeOutput(actualOutput));
        return expected.equals(actual)
                ? JudgeInfoMessageEnum.ACCEPTED.getValue()
                : JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
    }
}
