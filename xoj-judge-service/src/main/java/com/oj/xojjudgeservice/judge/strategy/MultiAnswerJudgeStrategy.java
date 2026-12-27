package com.oj.xojjudgeservice.judge.strategy;

import com.oj.model.dto.question.JudgeCase;
import com.oj.model.enums.JudgeInfoMessageEnum;

/**
 * 多答案判题策略：期望输出每行一个候选答案（多解时 .out 文件逐行存放合法输出），
 * 实际输出与任一候选（归一化后）完全一致即 AC。适用于存在多种合法输出的题目
 */
public class MultiAnswerJudgeStrategy implements JudgeStrategy {

    @Override
    public String judgeCase(JudgeCase judgeCase, String actualOutput) {
        String actual = JudgeOutputUtils.normalizeOutput(actualOutput);
        String expectedRaw = JudgeOutputUtils.normalizeOutput(judgeCase.getOutput());
        for (String candidate : expectedRaw.split("\n")) {
            if (candidate.equals(actual)) {
                return JudgeInfoMessageEnum.ACCEPTED.getValue();
            }
        }
        return JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
    }
}
