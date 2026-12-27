package com.oj.model.dto.competition;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 榜单刷新事件：提交成功后由 competition-service 发送、判题完成后由 judge-service 发送，
 * 驱动 competition-service 增量更新竞赛排名缓存（实时榜与正式榜）
 */
@Data
public class CompetitionSubmitResultEvent implements Serializable {

    /**
     * 提交 id
     */
    private Long questionSubmitId;

    /**
     * 竞赛 id
     */
    private Long competitionId;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 提交状态（判题结果）
     */
    private String status;

    /**
     * 提交时间
     */
    private Date createTime;

    private static final long serialVersionUID = 1L;
}
