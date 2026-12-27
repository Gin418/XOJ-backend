package com.oj.model.dto.competition;

import lombok.Data;

import java.util.Date;

/**
 * 竞赛题目首杀更新请求（内部服务间调用）
 */
@Data
public class CompetitionQuestionAcceptUpdateRequest {

    /**
     * 竞赛 id
     */
    private Long competitionId;

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 通过的用户 id
     */
    private Long userId;

    /**
     * 通过用户的提交时间（首杀判定时间）
     */
    private Date acceptTime;
}
