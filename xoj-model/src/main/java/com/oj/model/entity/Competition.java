package com.oj.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class Competition {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String competitionTitle;

    private String description;

    private Date startTime;

    private Date endTime;

    /**
     * 封榜时间（封榜后排名不再更新）
     */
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

    private Long userId;

    /**
     * 组织 id（null 表示不属于任何组织的个人竞赛）
     */
    private Long organizationId;

    private String status;

    /**
     * 竞赛规则类型（ACM 赛制 / OI 赛制）
     */
    private String ruleType;
}
