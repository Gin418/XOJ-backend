package com.oj.model.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 竞赛分页项（竞赛信息 + 参加人数）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CompetitionPageVO extends CompetitionVO {

    /**
     * 参加人数
     */
    private Long joinCount;
}
