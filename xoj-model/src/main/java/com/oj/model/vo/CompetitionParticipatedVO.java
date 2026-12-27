package com.oj.model.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户参加的竞赛（竞赛信息 + 参加人数 + 用户在正式榜单中的排名）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CompetitionParticipatedVO extends CompetitionVO {

    /**
     * 参加人数
     */
    private Long joinCount;

    /**
     * 用户在正式榜单中的排名（未上榜时为空）
     */
    private Integer rank;
}
