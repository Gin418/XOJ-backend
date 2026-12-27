package com.oj.xojjudgeservice.judge.strategy;

import com.oj.model.dto.question.JudgeCase;
import com.oj.model.enums.JudgeInfoMessageEnum;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 浮点精度判题策略：逐行逐 token 比较，两侧均为数值的 token 按绝对 + 相对误差容限比较，
 * 其余 token 精确比较。适用于输出含浮点数的题目（数值计算、计算几何等）
 */
public class FloatPrecisionJudgeStrategy implements JudgeStrategy {

    /**
     * 默认误差容限
     */
    private static final double DEFAULT_EPSILON = 1e-6;

    /**
     * 误差容限（题目 judgeConfig.epsilon 配置，未配置用默认值）
     */
    private final double epsilon;

    public FloatPrecisionJudgeStrategy(Double epsilon) {
        this.epsilon = epsilon != null ? epsilon : DEFAULT_EPSILON;
    }

    @Override
    public String judgeCase(JudgeCase judgeCase, String actualOutput) {
        List<String> expectedLines = splitLines(JudgeOutputUtils.normalizeOutput(judgeCase.getOutput()));
        List<String> actualLines = splitLines(JudgeOutputUtils.normalizeOutput(actualOutput));
        if (expectedLines.size() != actualLines.size()) {
            return JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
        }
        for (int i = 0; i < expectedLines.size(); i++) {
            List<String> expectedTokens = tokenize(expectedLines.get(i));
            List<String> actualTokens = tokenize(actualLines.get(i));
            if (expectedTokens.size() != actualTokens.size()) {
                return JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
            }
            for (int j = 0; j < expectedTokens.size(); j++) {
                if (!tokenEquals(expectedTokens.get(j), actualTokens.get(j))) {
                    return JudgeInfoMessageEnum.WRONG_ANSWER.getValue();
                }
            }
        }
        return JudgeInfoMessageEnum.ACCEPTED.getValue();
    }

    /**
     * 单 token 比较：两侧均为数值时按误差容限比较，否则精确比较
     */
    private boolean tokenEquals(String expected, String actual) {
        Double expectedValue = parseDouble(expected);
        Double actualValue = parseDouble(actual);
        if (expectedValue != null && actualValue != null) {
            double diff = Math.abs(expectedValue - actualValue);
            // 绝对误差与相对误差取宽（与常见 OJ 浮点判题一致）
            double tolerance = Math.max(epsilon, epsilon * Math.max(Math.abs(expectedValue), Math.abs(actualValue)));
            return diff <= tolerance;
        }
        return expected.equals(actual);
    }

    /**
     * 解析数值 token（支持科学计数法），非数值返回 null
     */
    private Double parseDouble(String token) {
        try {
            return Double.parseDouble(token);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 按行拆分（输入已归一化，无末尾空行）
     */
    private List<String> splitLines(String normalized) {
        if (normalized.isEmpty()) {
            return Collections.emptyList();
        }
        return Arrays.asList(normalized.split("\n"));
    }

    /**
     * 行内按空白拆分 token（空行视为单个空 token）
     */
    private List<String> tokenize(String line) {
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return Collections.singletonList("");
        }
        return Arrays.asList(trimmed.split("\\s+"));
    }
}
