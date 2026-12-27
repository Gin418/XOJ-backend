package com.oj.xojcompetitionservice.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oj.xojcompetitionservice.mapper.UserCompetitionMapper;
import com.oj.xojcompetitionservice.service.CompetitionService;
import com.oj.xojcompetitionservice.service.UserCompetitionService;
import com.oj.common.common.ErrorCode;
import com.oj.common.exception.ThrowUtils;
import com.oj.model.entity.Competition;
import com.oj.model.entity.UserCompetition;
import com.oj.model.vo.CompetitionParticipatedVO;
import com.oj.model.vo.CompetitionVO;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class UserCompetitionServiceImpl extends ServiceImpl<UserCompetitionMapper, UserCompetition> implements UserCompetitionService {

    @Resource
    private CompetitionService competitionService;

    @Override
    public Long joinCompetition(Long competitionId, Long userId) {
        // 校验竞赛存在
        Competition competition = competitionService.getById(competitionId);
        ThrowUtils.throwIf(competition == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        // 校验竞赛未结束（只要未结束即可报名）
        ThrowUtils.throwIf(competition.getEndTime() != null && competition.getEndTime().before(new Date()),
                ErrorCode.OPERATION_ERROR, "竞赛已结束，无法报名");
        // 校验用户未重复参加
        ThrowUtils.throwIf(this.hasJoined(competitionId, userId), ErrorCode.OPERATION_ERROR, "已参加该竞赛");
        // 新增参加记录
        UserCompetition userCompetition = new UserCompetition();
        userCompetition.setCompetitionId(competitionId);
        userCompetition.setUserId(userId);
        userCompetition.setPenaltyTime(0L);
        boolean save = this.save(userCompetition);
        ThrowUtils.throwIf(!save, ErrorCode.OPERATION_ERROR);
        // 新用户进入榜单，清除排名缓存等待下次查询重建
        competitionService.evictRankCache(competitionId);
        return userCompetition.getId();
    }

    @Override
    public boolean hasJoined(Long competitionId, Long userId) {
        QueryWrapper<UserCompetition> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("competitionId", competitionId);
        queryWrapper.eq("userId", userId);
        return this.count(queryWrapper) > 0;
    }

    @Override
    public List<CompetitionParticipatedVO> listParticipatedCompetitions(Long userId, Integer limit, boolean withRank) {
        int size = (limit == null || limit <= 0) ? 10 : limit;
        // 先查个人竞赛 id 列表（organizationId 为空的竞赛），组织竞赛不在此列表展示
        QueryWrapper<Competition> personalCompetitionWrapper = new QueryWrapper<>();
        personalCompetitionWrapper.select("id");
        personalCompetitionWrapper.isNull("organizationId");
        List<Long> personalCompetitionIds = competitionService.list(personalCompetitionWrapper).stream()
                .map(Competition::getId)
                .collect(Collectors.toList());
        if (CollectionUtils.isEmpty(personalCompetitionIds)) {
            return Collections.emptyList();
        }
        // 查询用户参加的个人竞赛关系（按参加时间倒序，取前 size 条）
        QueryWrapper<UserCompetition> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("userId", userId);
        queryWrapper.in("competitionId", personalCompetitionIds);
        queryWrapper.orderByDesc("createTime");
        List<UserCompetition> relationList = this.page(new Page<>(1, size), queryWrapper).getRecords();
        if (CollectionUtils.isEmpty(relationList)) {
            return Collections.emptyList();
        }
        // 批量查询竞赛信息，避免 N+1
        List<Long> competitionIds = relationList.stream()
                .map(UserCompetition::getCompetitionId)
                .collect(Collectors.toList());
        Map<Long, Competition> competitionMap = competitionService.listByIds(competitionIds).stream()
                .collect(Collectors.toMap(Competition::getId, competition -> competition, (a, b) -> a));
        // 批量统计各竞赛参加人数（一次 group by 查询，避免 N+1）
        QueryWrapper<UserCompetition> countWrapper = new QueryWrapper<>();
        countWrapper.select("competitionId", "count(*) as joinCount");
        countWrapper.in("competitionId", competitionIds);
        countWrapper.groupBy("competitionId");
        Map<Long, Long> joinCountMap = this.listMaps(countWrapper).stream()
                .collect(Collectors.toMap(
                        row -> ((Number) row.get("competitionId")).longValue(),
                        row -> ((Number) row.get("joinCount")).longValue(),
                        (a, b) -> a));
        // 按参加时间倒序组装 VO
        List<CompetitionParticipatedVO> voList = relationList.stream()
                .map(relation -> {
                    Competition competition = competitionMap.get(relation.getCompetitionId());
                    if (competition == null) {
                        return null;
                    }
                    CompetitionParticipatedVO vo = new CompetitionParticipatedVO();
                    BeanUtils.copyProperties(CompetitionVO.objToVo(competition), vo);
                    vo.setJoinCount(joinCountMap.getOrDefault(competition.getId(), 0L));
                    return vo;
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        // 附带正式榜排名：Zset 直接推导名次，无需拉取全量榜单
        if (withRank) {
            for (CompetitionParticipatedVO vo : voList) {
                vo.setRank(competitionService.getUserRank(vo.getId(), userId));
            }
        }
        return voList;
    }
}
