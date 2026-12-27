package com.oj.xojcompetitionservice.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.oj.model.dto.competition.CompetitionQueryRequest;
import com.oj.model.dto.competition.CompetitionSubmitResultEvent;
import com.oj.model.dto.competition.CompetitionSwitchUpdateRequest;
import com.oj.model.entity.Competition;
import com.oj.model.entity.CompetitionQuestion;
import com.oj.model.vo.CompetitionDetailVO;
import com.oj.model.vo.CompetitionPageVO;
import com.oj.model.vo.CompetitionRankItemVO;
import com.oj.model.vo.CompetitionRankQuestionInfoVO;
import com.oj.model.vo.CompetitionWeekStatsVO;
import com.oj.model.vo.UserVO;

import java.util.List;
import java.util.Map;

public interface CompetitionService extends IService<Competition> {

    QueryWrapper<Competition> queryWrapper(CompetitionQueryRequest competitionQueryRequest);

    /**
     * 分页查询竞赛列表（含参加人数）
     *
     * @param competitionQueryRequest 分页查询请求
     * @return 竞赛分页 VO 列表
     */
    Page<CompetitionPageVO> getCompetitionPage(CompetitionQueryRequest competitionQueryRequest);

    /**
     * 新增竞赛并保存题目关系
     *
     * @param competition 竞赛实体
     * @param questionIds 题目 id 列表
     * @return 竞赛 id
     */
    Long addCompetition(Competition competition, List<Long> questionIds);

    /**
     * 修改竞赛并刷新题目关系（先删旧关系再写新关系）
     *
     * @param competition 竞赛实体
     * @param questionIds 题目 id 列表
     * @return 是否成功
     */
    Boolean updateCompetition(Competition competition, List<Long> questionIds);

    /**
     * 修改竞赛开关（是否允许赛后提交、是否揭榜），仅管理员或竞赛创建者可修改
     *
     * @param updateRequest 更新请求
     * @return 是否成功
     */
    Boolean updateCompetitionSwitch(CompetitionSwitchUpdateRequest updateRequest);

    /**
     * 删除竞赛及其题目关系
     *
     * @param id 竞赛 id
     * @return 是否成功
     */
    Boolean deleteCompetition(Long id);

    /**
     * 查询竞赛详情（竞赛全部信息 + 关联题目 id 列表）
     *
     * @param id 竞赛 id
     * @return 竞赛详情 VO
     */
    CompetitionDetailVO getCompetitionDetail(Long id);

    /**
     * 查询竞赛排名（按通过数降序、罚时升序）
     *
     * @param competitionId 竞赛 id
     * @param realTime      是否实时榜单（true 查全部提交、false 正式榜单只查比赛期间的提交）
     * @return 排名列表
     */
    List<CompetitionRankItemVO> getRankList(Long competitionId, boolean realTime);

    /**
     * 分页查询竞赛排名（按通过数降序、罚时升序）
     *
     * @param competitionId 竞赛 id
     * @param current       当前页
     * @param pageSize      页大小
     * @param realTime      是否实时榜单（true 查全部提交、false 正式榜单只查比赛期间的提交）
     * @return 排名分页结果
     */
    Page<CompetitionRankItemVO> getRankPage(Long competitionId, long current, long pageSize, boolean realTime);

    /**
     * 查询用户在竞赛正式榜中的名次（同分并列规则，优先从 Zset 直接推导，无需拉取全量榜单）
     *
     * @param competitionId 竞赛 id
     * @param userId        用户 id
     * @return 名次；未上榜返回 null
     */
    Integer getUserRank(Long competitionId, Long userId);

    /**
     * 查询用户在竞赛中各题的提交情况（0 未提交、1 提交未通过、2 通过）
     *
     * @param competitionId 竞赛 id
     * @param userId        用户 id
     * @param questionIds   题目 id 列表
     * @return 题目 id -> 提交情况
     */
    Map<Long, Integer> getQuestionStatusMap(Long competitionId, Long userId, List<Long> questionIds);

    /**
     * 查询题目关系列表中各题首杀用户信息
     *
     * @param relationList 题目关系列表
     * @return 用户 id -> 用户 VO（脱敏）
     */
    Map<Long, UserVO> getFirstAcceptedUserVOMap(List<CompetitionQuestion> relationList);

    /**
     * 查询竞赛排名页题目统计（题号、标题、提交数、通过数，按题号顺序）
     *
     * @param competitionId 竞赛 id
     * @return 题目统计列表
     */
    List<CompetitionRankQuestionInfoVO> getRankQuestionInfoList(Long competitionId);

    /**
     * 查询本周竞赛统计（总数、未开始、进行中）
     *
     * @return 本周竞赛统计 VO
     */
    CompetitionWeekStatsVO getWeekStats();

    /**
     * 提交结果事件驱动增量更新竞赛排名缓存（实时榜与正式榜）
     *
     * @param event 判题结果事件
     */
    void refreshRankCacheOnSubmit(CompetitionSubmitResultEvent event);

    /**
     * 清除竞赛排名缓存（竞赛信息变化/报名变化时调用，后续查询会懒重建）
     *
     * @param competitionId 竞赛 id
     */
    void evictRankCache(Long competitionId);
}
