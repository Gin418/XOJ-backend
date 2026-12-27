package com.oj.xojcompetitionservice.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oj.xojcompetitionservice.mapper.CompetitionMapper;
import com.oj.xojcompetitionservice.mapper.UserCompetitionMapper;
import com.oj.xojcompetitionservice.service.CompetitionRankCacheService;
import com.oj.xojcompetitionservice.service.CompetitionService;
import com.oj.xojcompetitionservice.service.CompetitionQuestionService;
import com.oj.common.common.ErrorCode;
import com.oj.common.constant.CommonConstant;
import com.oj.common.constant.UserConstant;
import com.oj.common.exception.BusinessException;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.common.utils.SqlUtils;
import com.oj.model.dto.competition.CompetitionQueryRequest;
import com.oj.model.dto.competition.CompetitionSubmitInnerQueryRequest;
import com.oj.model.dto.competition.CompetitionSubmitResultEvent;
import com.oj.model.dto.competition.CompetitionSwitchUpdateRequest;
import com.oj.model.entity.Competition;
import com.oj.model.entity.CompetitionQuestion;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.entity.User;
import com.oj.model.entity.UserCompetition;
import com.oj.model.enums.CompetitionStatusEnum;
import com.oj.model.enums.JudgeInfoMessageEnum;
import com.oj.model.enums.QuestionStatusEnum;
import com.oj.model.vo.CompetitionDetailVO;
import com.oj.model.vo.CompetitionPageVO;
import com.oj.model.vo.CompetitionRankItemVO;
import com.oj.model.vo.CompetitionRankQuestionInfoVO;
import com.oj.model.vo.CompetitionRankQuestionVO;
import com.oj.model.vo.CompetitionWeekStatsVO;
import com.oj.model.vo.QuestionSimpleVO;
import com.oj.model.vo.UserVO;
import com.oj.xojserviceclient.service.QuestionFeignClient;
import com.oj.xojserviceclient.service.UserFeignClient;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CompetitionServiceImpl extends ServiceImpl<CompetitionMapper, Competition> implements CompetitionService {

    /**
     * 每次未通过提交的罚时：20 分钟（秒）
     */
    private static final long PENALTY_SECONDS_PER_FAIL = 20 * 60L;

    @Resource
    private CompetitionQuestionService competitionQuestionService;

    @Resource
    private UserCompetitionMapper userCompetitionMapper;

    @Resource
    private QuestionFeignClient questionFeignClient;

    @Resource
    private UserFeignClient userFeignClient;

    @Resource
    private CompetitionRankCacheService rankCacheService;

    @Override
    public QueryWrapper<Competition> queryWrapper(CompetitionQueryRequest competitionQueryRequest) {
        QueryWrapper<Competition> queryWrapper = new QueryWrapper<>();
        if (competitionQueryRequest == null) {
            return queryWrapper;
        }
        String sortField = competitionQueryRequest.getSortField();
        String sortOrder = competitionQueryRequest.getSortOrder();
        String competitionTitle = competitionQueryRequest.getCompetitionTitle();
        String status = competitionQueryRequest.getStatus();
        Long organizationId = competitionQueryRequest.getOrganizationId();

        queryWrapper.like(StringUtils.isNotBlank(competitionTitle), "competitionTitle", competitionTitle);
        queryWrapper.like(StringUtils.isNotBlank(status), "status", status);
        if (organizationId != null) {
            // 指定组织时查询该组织的竞赛
            queryWrapper.eq("organizationId", organizationId);
        } else {
            // 未指定组织时默认只查个人竞赛（organizationId 为空）
            queryWrapper.isNull("organizationId");
        }

        queryWrapper.eq("isDelete", false);
        queryWrapper.orderBy(SqlUtils.validSortField(sortField), sortOrder.equals(CommonConstant.SORT_ORDER_ASC),
                sortField);
        return queryWrapper;
    }

    @Override
    public Page<CompetitionPageVO> getCompetitionPage(CompetitionQueryRequest competitionQueryRequest) {
        Page<Competition> competitionPage = this.page(new Page<>(competitionQueryRequest.getCurrent(),
                competitionQueryRequest.getPageSize()), queryWrapper(competitionQueryRequest));
        List<Competition> competitionList = competitionPage.getRecords();
        Page<CompetitionPageVO> voPage = new Page<>(competitionPage.getCurrent(), competitionPage.getSize(),
                competitionPage.getTotal());
        if (CollectionUtils.isEmpty(competitionList)) {
            return voPage;
        }
        // 批量统计各竞赛参加人数（一次 group by 查询，避免 N+1）
        List<Long> competitionIds = competitionList.stream()
                .map(Competition::getId)
                .collect(Collectors.toList());
        QueryWrapper<UserCompetition> countWrapper = new QueryWrapper<>();
        countWrapper.select("competitionId", "count(*) as joinCount");
        countWrapper.in("competitionId", competitionIds);
        countWrapper.groupBy("competitionId");
        Map<Long, Long> joinCountMap = buildJoinCountMap(userCompetitionMapper.selectMaps(countWrapper));
        // 组装 VO，无参加记录默认 0
        List<CompetitionPageVO> pageVOList = competitionList.stream().map(competition -> {
            CompetitionPageVO pageVO = new CompetitionPageVO();
            BeanUtils.copyProperties(competition, pageVO);
            pageVO.setJoinCount(joinCountMap.getOrDefault(competition.getId(), 0L));
            return pageVO;
        }).collect(Collectors.toList());
        voPage.setRecords(pageVOList);
        return voPage;
    }

    /**
     * 从 group by 统计行中提取竞赛 id -> 参加人数（兼容列别名大小写差异）
     */
    private Map<Long, Long> buildJoinCountMap(List<Map<String, Object>> rows) {
        Map<Long, Long> joinCountMap = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Long competitionId = null;
            long joinCount = 0L;
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (value == null) {
                    continue;
                }
                if ("competitionId".equalsIgnoreCase(key)) {
                    competitionId = ((Number) value).longValue();
                } else if ("joinCount".equalsIgnoreCase(key)) {
                    joinCount = ((Number) value).longValue();
                }
            }
            if (competitionId != null) {
                joinCountMap.put(competitionId, joinCount);
            }
        }
        return joinCountMap;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long addCompetition(Competition competition, List<Long> questionIds) {
        refreshStatus(competition);
        boolean save = this.save(competition);
        ThrowUtils.throwIf(!save, ErrorCode.OPERATION_ERROR);
        competitionQuestionService.saveRelations(competition.getId(), questionIds);
        return competition.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean updateCompetition(Competition competition, List<Long> questionIds) {
        refreshStatus(competition);
        boolean update = this.updateById(competition);
        ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR);
        // 先删旧关系再写新关系，保证与最新题目列表一致
        competitionQuestionService.removeByCompetitionId(competition.getId());
        competitionQuestionService.saveRelations(competition.getId(), questionIds);
        // 题目列表/时间变化影响榜单统计，清除缓存等待下次查询重建
        evictRankCache(competition.getId());
        return true;
    }

    @Override
    public Boolean updateCompetitionSwitch(CompetitionSwitchUpdateRequest updateRequest) {
        Long id = updateRequest.getId();
        Competition competition = this.getById(id);
        ThrowUtils.throwIf(competition == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        // 仅管理员或竞赛创建者可修改
        Long userId = GatewayHeaderUtil.getUserId();
        if (!UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())
                && (userId == null || !userId.equals(competition.getUserId()))) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        // 只更新开关字段（updateById 忽略 null 字段）
        Competition updateCompetition = new Competition();
        updateCompetition.setId(id);
        updateCompetition.setAllowSubmitAfterEnd(updateRequest.getAllowSubmitAfterEnd());
        updateCompetition.setIsRevealed(updateRequest.getIsRevealed());
        updateCompetition.setIsFrozen(updateRequest.getIsFrozen());
        boolean update = this.updateById(updateCompetition);
        ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR);
        // 封榜状态变化影响榜单冻结边界，清除缓存等待下次查询重建
        if (updateRequest.getIsFrozen() != null) {
            evictRankCache(id);
        }
        return true;
    }

    /**
     * 根据开始/结束时间刷新竞赛状态，创建/修改时立即生效，无需等待定时任务。
     *
     * @param competition 竞赛（状态计算完成后写回 status 字段）
     */
    private void refreshStatus(Competition competition) {
        Date now = new Date();
        Date startTime = competition.getStartTime();
        Date endTime = competition.getEndTime();
        String status;
        // 已结束：endTime 非空且已到
        if (endTime != null && !endTime.after(now)) {
            status = CompetitionStatusEnum.ENDED.getCode();
        } else if (startTime != null && !startTime.after(now)) {
            // 进行中：startTime 已到且 endTime 未到（含 endTime 为空）
            status = CompetitionStatusEnum.ONGOING.getCode();
        } else {
            // 待开始：startTime 未到（startTime 为空时默认待开始）
            status = CompetitionStatusEnum.PENDING.getCode();
        }
        competition.setStatus(status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteCompetition(Long id) {
        boolean remove = this.removeById(id);
        ThrowUtils.throwIf(!remove, ErrorCode.OPERATION_ERROR);
        competitionQuestionService.removeByCompetitionId(id);
        evictRankCache(id);
        return true;
    }

    @Override
    public CompetitionDetailVO getCompetitionDetail(Long id) {
        Competition competition = this.getById(id);
        ThrowUtils.throwIf(competition == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        // 按题号顺序（A、B、C……）提取关联题目 id 列表
        List<Long> questionIds = competitionQuestionService.listByCompetitionId(id).stream()
                .map(CompetitionQuestion::getQuestionId)
                .collect(Collectors.toList());
        CompetitionDetailVO detailVO = new CompetitionDetailVO();
        BeanUtils.copyProperties(competition, detailVO);
        detailVO.setQuestionIds(questionIds);
        return detailVO;
    }

    @Override
    public Map<Long, Integer> getQuestionStatusMap(Long competitionId, Long userId, List<Long> questionIds) {
        Map<Long, Integer> statusMap = new HashMap<>();
        if (CollectionUtils.isEmpty(questionIds)) {
            return statusMap;
        }
        // 默认全部未提交
        for (Long questionId : questionIds) {
            statusMap.put(questionId, QuestionStatusEnum.NOT_SUBMITTED.getValue());
        }
        if (userId == null || userId <= 0) {
            return statusMap;
        }
        // 当前用户在竞赛中的提交按题目分组
        List<QuestionSubmit> submitList = questionFeignClient.listCompetitionSubmitsAll(competitionId);
        Map<Long, List<QuestionSubmit>> questionSubmitMap = submitList.stream()
                .filter(submit -> userId.equals(submit.getUserId()))
                .collect(Collectors.groupingBy(QuestionSubmit::getQuestionId));
        for (Long questionId : questionIds) {
            List<QuestionSubmit> submits = questionSubmitMap.get(questionId);
            if (CollectionUtils.isEmpty(submits)) {
                continue;
            }
            boolean accepted = submits.stream()
                    .anyMatch(submit -> JudgeInfoMessageEnum.ACCEPTED.getValue().equals(submit.getStatus()));
            statusMap.put(questionId, accepted ? QuestionStatusEnum.PASSED.getValue() : QuestionStatusEnum.FAILED.getValue());
        }
        return statusMap;
    }

    @Override
    public Map<Long, UserVO> getFirstAcceptedUserVOMap(List<CompetitionQuestion> relationList) {
        if (CollectionUtils.isEmpty(relationList)) {
            return Collections.emptyMap();
        }
        Set<Long> userIds = relationList.stream()
                .map(CompetitionQuestion::getFirstAcceptedUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (CollectionUtils.isEmpty(userIds)) {
            return Collections.emptyMap();
        }
        // 批量查询首杀用户信息，避免 N+1
        Map<Long, User> userMap = userFeignClient.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        Map<Long, UserVO> userVOMap = new HashMap<>();
        for (Long userId : userIds) {
            User user = userMap.get(userId);
            if (user != null) {
                userVOMap.put(userId, userFeignClient.getUserVO(user));
            }
        }
        return userVOMap;
    }

    @Override
    public List<CompetitionRankQuestionInfoVO> getRankQuestionInfoList(Long competitionId) {
        List<CompetitionQuestion> relationList = competitionQuestionService.listByCompetitionId(competitionId);
        if (CollectionUtils.isEmpty(relationList)) {
            return Collections.emptyList();
        }
        // 按题号顺序（questionOrder 升序）返回
        relationList.sort(Comparator.comparing(CompetitionQuestion::getQuestionOrder));
        // 批量查询题目简信息（标题），避免 N+1
        List<Long> questionIds = relationList.stream()
                .map(CompetitionQuestion::getQuestionId)
                .collect(Collectors.toList());
        Map<Long, QuestionSimpleVO> simpleVOMap = questionFeignClient.listQuestionSimpleByIds(questionIds).stream()
                .collect(Collectors.toMap(QuestionSimpleVO::getId, simpleVO -> simpleVO, (a, b) -> a));
        return relationList.stream().map(relation -> {
            CompetitionRankQuestionInfoVO infoVO = new CompetitionRankQuestionInfoVO();
            infoVO.setQuestionId(relation.getQuestionId());
            infoVO.setCustomId(competitionQuestionService.convertToQuestionNo(relation.getQuestionOrder()));
            infoVO.setSubmitNum(relation.getSubmitNum());
            infoVO.setAcceptedNum(relation.getAcceptedNum());
            QuestionSimpleVO simpleVO = simpleVOMap.get(relation.getQuestionId());
            if (simpleVO != null) {
                infoVO.setTitle(simpleVO.getTitle());
            }
            return infoVO;
        }).collect(Collectors.toList());
    }

    @Override
    public List<CompetitionRankItemVO> getRankList(Long competitionId, boolean realTime) {
        ThrowUtils.throwIf(this.getById(competitionId) == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        // 优先读缓存：未命中（首次访问/服务重启/缓存被失效）时全量重算并写缓存
        List<CompetitionRankItemVO> rankList = rankCacheService.getRankList(competitionId, realTime);
        if (rankList == null) {
            rankList = rebuildRankCache(competitionId, realTime);
        }
        // 排名序号、用户信息与首杀标志实时填充（不缓存，避免用户信息/首杀变化后过期）
        return fillRankDisplayInfo(competitionId, rankList, 0, 1);
    }

    /**
     * 重建榜单缓存（实时榜与正式榜同时重建）：加重建锁防止并发重复重算；
     * 抢锁失败说明其他实例正在重建，直接全量计算返回不写缓存
     */
    private List<CompetitionRankItemVO> rebuildRankCache(Long competitionId, boolean realTime) {
        boolean locked = rankCacheService.tryLockRebuild(competitionId);
        try {
            if (!locked) {
                return buildRankList(competitionId, realTime);
            }
            List<CompetitionRankItemVO> rankList = rankCacheService.getRankList(competitionId, realTime);
            if (rankList == null) {
                rankCacheService.saveRankList(competitionId, true, buildRankList(competitionId, true));
                rankCacheService.saveRankList(competitionId, false, buildRankList(competitionId, false));
                rankCacheService.markReady(competitionId);
                rankList = rankCacheService.getRankList(competitionId, realTime);
                if (rankList == null) {
                    rankList = buildRankList(competitionId, realTime);
                }
            }
            return rankList;
        } finally {
            if (locked) {
                rankCacheService.unlockRebuild(competitionId);
            }
        }
    }

    /**
     * 全量计算排名列表（通过数、罚时、每题情况，按通过数降序、罚时升序、用户 id 升序排序），
     * 不含排名序号与用户信息（由 fillRankDisplayInfo 实时填充）
     */
    private List<CompetitionRankItemVO> buildRankList(Long competitionId, boolean realTime) {
        Competition competition = this.getById(competitionId);
        if (competition == null) {
            return Collections.emptyList();
        }
        List<CompetitionQuestion> relationList = competitionQuestionService.listByCompetitionId(competitionId);
        if (CollectionUtils.isEmpty(relationList)) {
            return Collections.emptyList();
        }
        // 先从用户竞赛表查询参加竞赛的用户
        List<UserCompetition> userCompetitionList = userCompetitionMapper.selectList(
                new QueryWrapper<UserCompetition>().eq("competitionId", competitionId));
        if (CollectionUtils.isEmpty(userCompetitionList)) {
            return Collections.emptyList();
        }
        List<Long> joinUserIds = userCompetitionList.stream()
                .map(UserCompetition::getUserId)
                .collect(Collectors.toList());
        // 再根据用户 id 列表和竞赛 id 批量查询提交记录（按提交时间升序），按 用户 -> 题目 分组
        CompetitionSubmitInnerQueryRequest submitQueryRequest = new CompetitionSubmitInnerQueryRequest();
        submitQueryRequest.setCompetitionId(competitionId);
        submitQueryRequest.setUserIds(joinUserIds);
        List<QuestionSubmit> submitList = questionFeignClient.listCompetitionSubmitsByUserIds(submitQueryRequest);
        Map<Long, Map<Long, List<QuestionSubmit>>> userQuestionSubmitMap = submitList.stream()
                .collect(Collectors.groupingBy(QuestionSubmit::getUserId,
                        Collectors.groupingBy(QuestionSubmit::getQuestionId)));

        List<CompetitionRankItemVO> rankList = new ArrayList<>();
        for (Long userId : joinUserIds) {
            Map<Long, List<QuestionSubmit>> questionSubmitMap = userQuestionSubmitMap.getOrDefault(userId, Collections.emptyMap());
            rankList.add(computeUserRankItem(competition, relationList, questionSubmitMap, userId, realTime));
        }
        // 排序：通过数降序、罚时升序、用户 id 升序（保证顺序稳定）
        rankList.sort(Comparator.comparing(CompetitionRankItemVO::getAcceptedCount).reversed()
                .thenComparing(CompetitionRankItemVO::getPenaltyTime)
                .thenComparing(CompetitionRankItemVO::getUserId));
        return rankList;
    }

    /**
     * 计算单个用户在竞赛中的排名统计（通过数、罚时、每题情况），
     * 全量计算与提交事件增量重算共用同一规则，避免两套逻辑漂移
     */
    private CompetitionRankItemVO computeUserRankItem(Competition competition, List<CompetitionQuestion> relationList,
                                                      Map<Long, List<QuestionSubmit>> questionSubmitMap,
                                                      Long userId, boolean realTime) {
        // 竞赛开始时间（通过秒数 = 首次通过提交时间 - 开始时间）
        Date startTime = competition.getStartTime();
        // 封榜时间：已封榜时封榜后的提交不计入排名，单独统计为冻结提交数
        Date freezeTime = competition.getFreezeTime();
        // 结束时间：结束后的提交单独统计为赛后提交，不参与排名
        Date endTime = competition.getEndTime();
        CompetitionRankItemVO itemVO = new CompetitionRankItemVO();
        itemVO.setUserId(userId);
        int acceptedCount = 0;
        long penaltyTime = 0;
        // LinkedHashMap 保持题号顺序
        Map<Long, CompetitionRankQuestionVO> questionMap = new LinkedHashMap<>();
        for (CompetitionQuestion relation : relationList) {
            CompetitionRankQuestionVO questionVO = new CompetitionRankQuestionVO();
            List<QuestionSubmit> submits = questionSubmitMap.getOrDefault(
                    relation.getQuestionId(), Collections.emptyList());
            // 实时榜单：全部提交参与统计；正式榜单：只统计比赛期间的提交，已封榜时封榜后的提交冻结不计入排名
            List<QuestionSubmit> rankedSubmits = new ArrayList<>();
            int frozenSubmitCount = 0;
            for (QuestionSubmit submit : submits) {
                Date createTime = submit.getCreateTime();
                if (realTime) {
                    // 实时榜单：所有提交都计入排名，不冻结
                    rankedSubmits.add(submit);
                } else if (createTime != null && endTime != null && createTime.after(endTime)) {
                    // 正式榜单：比赛结束后的提交不计入排名
                    continue;
                } else if (Integer.valueOf(1).equals(competition.getIsFrozen())
                        && freezeTime != null && createTime != null && createTime.after(freezeTime)) {
                    frozenSubmitCount++;
                } else {
                    rankedSubmits.add(submit);
                }
            }
            int submitCount = rankedSubmits.size();
            // 提交已按时间升序，第一条 Accepted 即首次通过
            QuestionSubmit firstAccepted = null;
            for (QuestionSubmit submit : rankedSubmits) {
                if (JudgeInfoMessageEnum.ACCEPTED.getValue().equals(submit.getStatus())) {
                    firstAccepted = submit;
                    break;
                }
            }
            boolean accepted = firstAccepted != null;
            questionVO.setAccepted(accepted);
            long acceptTimeSeconds = -1;
            if (accepted) {
                acceptedCount++;
                if (startTime != null) {
                    acceptTimeSeconds = (firstAccepted.getCreateTime().getTime() - startTime.getTime()) / 1000;
                }
                questionVO.setFirstBlood(userId.equals(relation.getFirstAcceptedUserId()));
                // 罚时：首次通过前的失败提交数 × 20 分钟 + 通过记录与竞赛开始的秒差（通过后的提交不罚）
                int failCountBeforeAccept = rankedSubmits.indexOf(firstAccepted);
                // 提交次数只计到首次通过为止（通过后的提交不计入）
                submitCount = failCountBeforeAccept + 1;
                questionVO.setSubmitCount(submitCount);
                if (firstAccepted.getCreateTime() != null && endTime != null
                        && firstAccepted.getCreateTime().after(endTime)) {
                    long postContestAcceptSeconds = (firstAccepted.getCreateTime().getTime() - startTime.getTime()) / 1000;
                    questionVO.setPostContestAcceptSeconds(postContestAcceptSeconds);
                    questionVO.setPostContestAccepted(true);
                }
                penaltyTime += (long) failCountBeforeAccept * PENALTY_SECONDS_PER_FAIL + acceptTimeSeconds;
            } else {
                questionVO.setFirstBlood(false);
                // 未通过：全部提交都算罚时
                penaltyTime += (long) submitCount * PENALTY_SECONDS_PER_FAIL;
                questionVO.setSubmitCount(submitCount);
            }
            questionVO.setAcceptTimeSeconds(acceptTimeSeconds);
            // 封榜后的提交数（未揭榜时冻结，不参与排名统计）
            questionVO.setFrozenSubmitCount(frozenSubmitCount);
            questionMap.put(relation.getQuestionId(), questionVO);
        }
        itemVO.setQuestions(questionMap);
        itemVO.setAcceptedCount(acceptedCount);
        itemVO.setPenaltyTime(penaltyTime);
        return itemVO;
    }

    /**
     * 填充排名序号、用户信息与首杀标志：
     * 首杀可能被更早的通过提交抢占（updateAcceptNum 的 CAS），实时读取题目关系表修正。
     * 排名采用并列规则：通过数与罚时均相同的条目名次相同（如 1、2、2、4）
     *
     * @param rankOffset    当前页在榜单中的起始排名偏移（首页为 0）
     * @param firstItemRank 第一条记录的名次（并列规则下可能小于 rankOffset + 1）
     */
    private List<CompetitionRankItemVO> fillRankDisplayInfo(Long competitionId, List<CompetitionRankItemVO> rankList,
                                                            long rankOffset, long firstItemRank) {
        if (CollectionUtils.isEmpty(rankList)) {
            return rankList;
        }
        Map<Long, Long> firstAcceptedUserMap = competitionQuestionService.listByCompetitionId(competitionId).stream()
                .filter(relation -> relation.getFirstAcceptedUserId() != null)
                .collect(Collectors.toMap(CompetitionQuestion::getQuestionId,
                        CompetitionQuestion::getFirstAcceptedUserId, (a, b) -> a));
        List<Long> userIds = rankList.stream().map(CompetitionRankItemVO::getUserId).collect(Collectors.toList());
        Map<Long, User> userMap = userFeignClient.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        CompetitionRankItemVO prevItem = null;
        for (int i = 0; i < rankList.size(); i++) {
            CompetitionRankItemVO itemVO = rankList.get(i);
            if (i == 0) {
                itemVO.setRank((int) firstItemRank);
            } else if (isSameScore(prevItem, itemVO)) {
                // 与上一条同分：名次并列，沿用上一条名次
                itemVO.setRank(prevItem.getRank());
            } else {
                itemVO.setRank((int) (rankOffset + i + 1));
            }
            prevItem = itemVO;
            itemVO.setUserVO(userFeignClient.getUserVO(userMap.get(itemVO.getUserId())));
            Map<Long, CompetitionRankQuestionVO> questions = itemVO.getQuestions();
            if (questions != null) {
                for (Map.Entry<Long, CompetitionRankQuestionVO> entry : questions.entrySet()) {
                    entry.getValue().setFirstBlood(itemVO.getUserId().equals(firstAcceptedUserMap.get(entry.getKey())));
                }
            }
        }
        return rankList;
    }

    /**
     * 并列判定：通过数与罚时均相同视为同分（与榜单排序键一致）
     */
    private boolean isSameScore(CompetitionRankItemVO left, CompetitionRankItemVO right) {
        return left != null && right != null
                && Objects.equals(left.getAcceptedCount(), right.getAcceptedCount())
                && Objects.equals(left.getPenaltyTime(), right.getPenaltyTime());
    }

    /**
     * 全量列表中推导 fromIndex 处条目的并列名次：向前找到第一条不同分的条目，其位置 + 1 即名次
     */
    private long findTiedRankInList(List<CompetitionRankItemVO> rankList, int fromIndex) {
        CompetitionRankItemVO target = rankList.get(fromIndex);
        for (int i = fromIndex - 1; i >= 0; i--) {
            if (!isSameScore(rankList.get(i), target)) {
                return i + 2L;
            }
        }
        return 1L;
    }

    @Override
    public void refreshRankCacheOnSubmit(CompetitionSubmitResultEvent event) {
        Long competitionId = event.getCompetitionId();
        Long userId = event.getUserId();
        // 缓存未就绪时不处理（后续查询会全量重建，包含本次提交）
        if (competitionId == null || userId == null || !rankCacheService.hasRank(competitionId)) {
            return;
        }
        Competition competition = this.getById(competitionId);
        if (competition == null) {
            return;
        }
        List<CompetitionQuestion> relationList = competitionQuestionService.listByCompetitionId(competitionId);
        if (CollectionUtils.isEmpty(relationList)) {
            return;
        }
        // 拉取该用户在该竞赛的全部提交（按提交时间升序），按题目分组后重算
        CompetitionSubmitInnerQueryRequest submitQueryRequest = new CompetitionSubmitInnerQueryRequest();
        submitQueryRequest.setCompetitionId(competitionId);
        submitQueryRequest.setUserIds(Collections.singletonList(userId));
        List<QuestionSubmit> submitList = questionFeignClient.listCompetitionSubmitsByUserIds(submitQueryRequest);
        Map<Long, List<QuestionSubmit>> questionSubmitMap = submitList.stream()
                .collect(Collectors.groupingBy(QuestionSubmit::getQuestionId));
        // 实时榜与正式榜都重算：正式榜重算会重新应用封榜冻结规则，与全量计算语义一致
        rankCacheService.updateUserItem(competitionId, true,
                computeUserRankItem(competition, relationList, questionSubmitMap, userId, true));
        rankCacheService.updateUserItem(competitionId, false,
                computeUserRankItem(competition, relationList, questionSubmitMap, userId, false));
    }

    @Override
    public void evictRankCache(Long competitionId) {
        if (competitionId == null) {
            return;
        }
        rankCacheService.evict(competitionId);
    }

    @Override
    public CompetitionWeekStatsVO getWeekStats() {
        // 本周一 00:00:00 ~ 下周一 00:00:00（不含）
        LocalDateTime weekStart = LocalDate.now().with(DayOfWeek.MONDAY).atStartOfDay();
        LocalDateTime weekEnd = weekStart.plusWeeks(1);
        Date startTime = Date.from(weekStart.atZone(ZoneId.systemDefault()).toInstant());
        Date endTime = Date.from(weekEnd.atZone(ZoneId.systemDefault()).toInstant());
        // startTime 落在本周内的竞赛（仅个人竞赛，组织竞赛不在全局展示）
        QueryWrapper<Competition> queryWrapper = new QueryWrapper<>();
        queryWrapper.ge("startTime", startTime);
        queryWrapper.lt("startTime", endTime);
        queryWrapper.isNull("organizationId");
        queryWrapper.eq("isDelete", false);
        List<Competition> competitionList = this.list(queryWrapper);
        // 按状态统计
        int pendingCount = 0;
        int ongoingCount = 0;
        for (Competition competition : competitionList) {
            if (CompetitionStatusEnum.PENDING.getCode().equals(competition.getStatus())) {
                pendingCount++;
            } else if (CompetitionStatusEnum.ONGOING.getCode().equals(competition.getStatus())) {
                ongoingCount++;
            }
        }
        CompetitionWeekStatsVO statsVO = new CompetitionWeekStatsVO();
        statsVO.setAllCount(competitionList.size());
        statsVO.setPendingCount(pendingCount);
        statsVO.setOngoingCount(ongoingCount);
        return statsVO;
    }

    @Override
    public Page<CompetitionRankItemVO> getRankPage(Long competitionId, long current, long pageSize, boolean realTime) {
        ThrowUtils.throwIf(this.getById(competitionId) == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        long pageNum = Math.max(current, 1);
        long size = Math.max(pageSize, 1);
        long rankOffset = (pageNum - 1) * size;
        // 优先读缓存：ZRANGE 按索引范围只取当前页，ZCARD 取总数，不拉取全量
        Page<CompetitionRankItemVO> page = rankCacheService.getRankPage(competitionId, realTime, pageNum, size);
        // 第一条记录的名次：并列规则下可能与页偏移不一致，缓存分支由 Zset 推导，内存分支从全量列表回查
        long firstItemRank = rankOffset + 1;
        if (page == null) {
            // 未命中（首次访问/服务重启/缓存被失效）时全量重算并写缓存，本次请求内存分页返回
            List<CompetitionRankItemVO> rankList = rebuildRankCache(competitionId, realTime);
            page = new Page<>(pageNum, size);
            page.setTotal(rankList.size());
            int fromIndex = (int) Math.min(rankOffset, rankList.size());
            int toIndex = (int) Math.min(fromIndex + size, rankList.size());
            page.setRecords(rankList.subList(fromIndex, toIndex));
            if (fromIndex < rankList.size()) {
                firstItemRank = findTiedRankInList(rankList, fromIndex);
            }
        } else if (CollectionUtils.isNotEmpty(page.getRecords())) {
            long tiedRank = rankCacheService.getTiedRank(competitionId, realTime, page.getRecords().get(0).getUserId());
            if (tiedRank > 0) {
                firstItemRank = tiedRank;
            }
        }
        // 排名序号（含页偏移）、用户信息与首杀标志实时填充（不缓存，避免用户信息/首杀变化后过期）
        fillRankDisplayInfo(competitionId, page.getRecords(), rankOffset, firstItemRank);
        return page;
    }

    @Override
    public Integer getUserRank(Long competitionId, Long userId) {
        ThrowUtils.throwIf(this.getById(competitionId) == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        // 优先从 Zset 直接推导并列名次（ZSCORE/ZRANK 复杂度 O(logN)，无需拉取全量榜单）
        long tiedRank = rankCacheService.getTiedRank(competitionId, false, userId);
        if (tiedRank > 0) {
            return (int) tiedRank;
        }
        if (rankCacheService.hasRank(competitionId)) {
            // 缓存就绪但用户不在榜单中
            return null;
        }
        // 缓存未就绪：懒重建后在返回的全量列表中定位（抢锁失败时返回的也是全量计算列表）
        List<CompetitionRankItemVO> rankList = rebuildRankCache(competitionId, false);
        for (int i = 0; i < rankList.size(); i++) {
            if (userId.equals(rankList.get(i).getUserId())) {
                return (int) findTiedRankInList(rankList, i);
            }
        }
        return null;
    }
}
