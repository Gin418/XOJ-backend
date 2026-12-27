package com.oj.xojjudgeservice.judge;

import com.oj.model.dto.question.JudgeConfig;
import com.oj.model.enums.JudgeModeEnum;
import com.oj.xojjudgeservice.judge.strategy.ExactMatchJudgeStrategy;
import com.oj.xojjudgeservice.judge.strategy.FloatPrecisionJudgeStrategy;
import com.oj.xojjudgeservice.judge.strategy.IgnoreWhitespaceJudgeStrategy;
import com.oj.xojjudgeservice.judge.strategy.JudgeStrategy;
import com.oj.xojjudgeservice.judge.strategy.MultiAnswerJudgeStrategy;
import com.oj.xojjudgeservice.judge.strategy.TestlibJudgeStrategy;
import org.springframework.stereotype.Service;

/**
 * 判题管理（简化调用）：按题目配置的判题模式选择输出比对策略
 */
@Service
public class JudgeManager {

    /**
     * 按题目配置选择判题策略：judgeConfig.judgeMode 决定比对模式（缺省为精确匹配），
     * 语言特判仅在精确匹配模式下生效（预留 Java 特判扩展）
     *
     * @param language 编程语言
     * @param judgeConfig 题目判题配置（judgeMode / epsilon）
     * @return 判题策略
     */
    JudgeStrategy getStrategy(JudgeConfig judgeConfig) {
        JudgeModeEnum mode = JudgeModeEnum.getEnumByValue(
                judgeConfig != null ? judgeConfig.getJudgeMode() : null);
        if (mode == null) {
            mode = JudgeModeEnum.EXACT;
        }
        switch (mode) {
            case IGNORE_WHITESPACE:
                return new IgnoreWhitespaceJudgeStrategy();
            case FLOAT_PRECISION:
                return new FloatPrecisionJudgeStrategy(judgeConfig != null ? judgeConfig.getEpsilon() : null);
            case MULTI_ANSWER:
                return new MultiAnswerJudgeStrategy();
            case TESTLIB:
                return new TestlibJudgeStrategy();
            case EXACT:
            default:
                return new ExactMatchJudgeStrategy();
        }
    }

}
