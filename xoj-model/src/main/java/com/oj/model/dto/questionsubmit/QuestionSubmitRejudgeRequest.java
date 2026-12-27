package com.oj.model.dto.questionsubmit;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 题目提交重新判题请求
 */
@Data
public class QuestionSubmitRejudgeRequest implements Serializable {

    /**
     * 提交记录 id 列表
     */
    private List<Long> ids;

    private static final long serialVersionUID = 1L;
}
