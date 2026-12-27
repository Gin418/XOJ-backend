package com.oj.xojjudgeservice.judge;

import com.oj.model.codesandbox.JudgeInfo;
import com.oj.model.vo.JudgeCaseResult;
import lombok.Data;

import java.util.List;

/**
 * 逐用例运行聚合结果：runAllCases 的返回值，供 doJudge 落库使用
 */
@Data
public class RunCaseResult {

    /**
     * 提交级资源统计（时间/内存取各用例最大值，错误信息取首个）
     */
    private JudgeInfo judgeInfo;

    /**
     * 代码文件大小（字节）
     */
    private Long codeSize;

    /**
     * 提交级状态（JudgeInfoMessageEnum 值，如 Accepted / Wrong_Answer）
     */
    private String status;

    /**
     * 逐用例执行情况
     */
    private List<JudgeCaseResult> caseResults;
}
