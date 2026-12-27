package com.oj.xojjudgeservice.judge;

import com.oj.model.entity.QuestionSubmit;

/**
 * 判题服务
 */
public interface JudgeService {

    /**
     * 判题
     * @param questionSubmitId
     * @return
     */
    QuestionSubmit doJudge(long questionSubmitId);

    /**
     * 恢复提交状态：清除判题过程状态缓存，使状态回落到数据库中的等待判题。
     * 判题异常重试前调用，保证下次重试可以重新进入判题
     *
     * @param questionSubmitId
     */
    void restoreSubmitStatus(long questionSubmitId);
}
