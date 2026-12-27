package com.oj.model.dto.competition;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class CompetitionUpdateRequest {

    private Long id;

    /**
     * 竞赛标题
     */
    private String competitionTitle;

    /**
     * 描述
     */
    private String description;

    /**
     * 开始时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date startTime;

    /**
     * 结束时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date endTime;

    /**
     * 封榜时间（封榜后排名不再更新）
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date freezeTime;

    /**
     * 是否允许赛后提交（0 不允许、1 允许）
     */
    private Integer allowSubmitAfterEnd;

    /**
     * 是否揭榜（0 未揭榜、1 已揭榜）
     */
    private Integer isRevealed;

    /**
     * 封榜状态（0 未封榜、1 已封榜）
     */
    private Integer isFrozen;

    /**
     * 竞赛规则类型（ACM 赛制 / OI 赛制）
     */
    private String ruleType;

    /**
     * 题目Ids
     */
    private List<Long> questionIds;
}
