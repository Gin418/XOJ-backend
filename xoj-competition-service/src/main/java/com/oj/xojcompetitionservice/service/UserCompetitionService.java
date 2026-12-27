package com.oj.xojcompetitionservice.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.oj.model.entity.UserCompetition;
import com.oj.model.vo.CompetitionParticipatedVO;

import java.util.List;

public interface UserCompetitionService extends IService<UserCompetition> {

    /**
     * 用户参加竞赛
     *
     * @param competitionId 竞赛 id
     * @param userId        用户 id
     * @return 关系记录 id
     */
    Long joinCompetition(Long competitionId, Long userId);

    /**
     * 查询用户是否已参加竞赛
     *
     * @param competitionId 竞赛 id
     * @param userId        用户 id
     * @return 是否已参加
     */
    boolean hasJoined(Long competitionId, Long userId);

    /**
     * 查询用户参加的个人竞赛列表（按参加时间倒序，最多 limit 条），含参加人数，可选附带正式榜排名
     *
     * @param userId   用户 id
     * @param limit    返回条数上限（null 或小于等于 0 时默认 10）
     * @param withRank 是否附带用户在正式榜单中的排名
     * @return 参加的竞赛 VO 列表
     */
    List<CompetitionParticipatedVO> listParticipatedCompetitions(Long userId, Integer limit, boolean withRank);
}
