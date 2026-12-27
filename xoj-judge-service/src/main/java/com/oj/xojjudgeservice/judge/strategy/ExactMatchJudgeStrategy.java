package com.oj.xojjudgeservice.judge.strategy;

import com.oj.model.dto.question.JudgeCase;
import com.oj.model.enums.JudgeInfoMessageEnum;

/**
 * 精确匹配判题策略（默认模式）：归一化后完全相等判 AC，
 * 仅空白/换行差异判格式错误（PE），字符本身不同判 WA
 */
public class ExactMatchJudgeStrategy implements JudgeStrategy {

    @Override
    public String judgeCase(JudgeCase judgeCase, String actualOutput) {
        String expected = JudgeOutputUtils.normalizeOutput(judgeCase.getOutput());
        String actual = JudgeOutputUtils.normalizeOutput(actualOutput);
        if (expected.equals(actual)) {
            return JudgeInfoMessageEnum.ACCEPTED.getValue();
        }
        // 输出格式差异（多余空白、换行等）判为格式错误
        if (JudgeOutputUtils.compressWhitespace(expected).equals(JudgeOutputUtils.compressWhitespace(actual))) {
            return JudgeInfoMessageEnum.PRESENTATION_ERROR.getValue();
        }
        return JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
    }
}
