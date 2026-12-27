package com.oj.xojjudgeservice.judge.strategy;

import com.oj.model.dto.question.JudgeCase;
import com.oj.model.enums.JudgeInfoMessageEnum;

/**
 * TESTLIB 判题策略：按 testlib checker 的输出判定协议，期望输出为通过标记（如 OK），
 * 实际输出最后一个非空行与标记一致（忽略大小写）即 AC，否则 WA。
 * 适用于交互式 / 特殊判题类题目
 */
public class TestlibJudgeStrategy implements JudgeStrategy {

    /**
     * 期望输出为空时的默认通过标记
     */
    private static final String DEFAULT_MARKER = "OK";

    @Override
    public String judgeCase(JudgeCase judgeCase, String actualOutput) {
        String marker = JudgeOutputUtils.normalizeOutput(judgeCase.getOutput()).trim();
        if (marker.isEmpty()) {
            marker = DEFAULT_MARKER;
        }
        // 取实际输出最后一个非空行作为判定结果
        String actual = JudgeOutputUtils.normalizeOutput(actualOutput);
        int lastNewline = actual.lastIndexOf('\n');
        String lastLine = lastNewline >= 0 ? actual.substring(lastNewline + 1).trim() : actual.trim();
        return marker.equalsIgnoreCase(lastLine)
                ? JudgeInfoMessageEnum.ACCEPTED.getValue()
                : JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
    }
}
