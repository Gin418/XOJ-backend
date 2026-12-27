package com.oj.model.enums;

import org.apache.commons.lang3.ObjectUtils;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 判题模式枚举：按题目 judgeConfig.judgeMode 配置选择输出比对策略
 */
public enum JudgeModeEnum {

    EXACT("exact", "精确匹配"),
    IGNORE_WHITESPACE("ignore_whitespace", "忽略空白"),
    FLOAT_PRECISION("float_precision", "浮点精度"),
    MULTI_ANSWER("multi_answer", "多答案"),
    TESTLIB("testlib", "TESTLIB");

    private final String value;

    private final String text;

    JudgeModeEnum(String value, String text) {
        this.value = value;
        this.text = text;
    }

    /**
     * 获取值列表
     *
     * @return
     */
    public static List<String> getValues() {
        return Arrays.stream(values()).map(item -> item.value).collect(Collectors.toList());
    }

    /**
     * 根据 value 获取枚举
     *
     * @param value
     * @return
     */
    public static JudgeModeEnum getEnumByValue(String value) {
        if (ObjectUtils.isEmpty(value)) {
            return null;
        }
        for (JudgeModeEnum anEnum : JudgeModeEnum.values()) {
            if (anEnum.value.equals(value)) {
                return anEnum;
            }
        }
        return null;
    }

    public String getValue() {
        return value;
    }

    public String getText() {
        return text;
    }
}
