package com.oj.xojcompetitionservice.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.oj.xojcompetitionservice.service.CompetitionService;
import com.oj.model.entity.Competition;
import com.oj.model.enums.CompetitionStatusEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;

/**
 * 竞赛状态定时刷新任务
 */
@Component
@Slf4j
public class CompetitionStatusTask {

    @Resource
    private CompetitionService competitionService;

    /**
     * 每分钟刷新一次竞赛状态。
     */
    @Scheduled(cron = "0 * * * * ?")
    public void refreshCompetitionStatus() {
        Date now = new Date();
        // 已结束：endTime 非空且已到
        competitionService.update(Wrappers.<Competition>lambdaUpdate()
                .set(Competition::getStatus, CompetitionStatusEnum.ENDED.getCode())
                .ne(Competition::getStatus, CompetitionStatusEnum.ENDED.getCode())
                .isNotNull(Competition::getEndTime)
                .le(Competition::getEndTime, now));
        // 进行中：startTime 已到且 endTime 未到
        competitionService.update(Wrappers.<Competition>lambdaUpdate()
                .set(Competition::getStatus, CompetitionStatusEnum.ONGOING.getCode())
                .ne(Competition::getStatus, CompetitionStatusEnum.ONGOING.getCode())
                .le(Competition::getStartTime, now)
                .and(wrapper -> wrapper.isNull(Competition::getEndTime)
                        .or().gt(Competition::getEndTime, now)));
        // 待开始：startTime 未到
        competitionService.update(Wrappers.<Competition>lambdaUpdate()
                .set(Competition::getStatus, CompetitionStatusEnum.PENDING.getCode())
                .ne(Competition::getStatus, CompetitionStatusEnum.PENDING.getCode())
                .gt(Competition::getStartTime, now));
        log.info("refreshCompetitionStatus done, now = {}", now);
    }

    /**
     * 每分钟检查封榜时间：时间一到自动封榜（isFrozen 置 1）并清除榜单缓存。
     * 只封榜未结束的竞赛：endTime 已到的竞赛不再自动封榜。
     * 管理员手动解封（isFrozen=0）时会同步清空 freezeTime，因此不会被本任务再次自动封榜。
     */
    @Scheduled(cron = "0 * * * * ?")
    public void autoFreezeCompetition() {
        Date now = new Date();
        // 封榜时间已到、未封榜且未结束的竞赛
        List<Competition> toFreezeList = competitionService.list(Wrappers.<Competition>lambdaQuery()
                .select(Competition::getId)
                .isNotNull(Competition::getFreezeTime)
                .le(Competition::getFreezeTime, now)
                .and(wrapper -> wrapper.isNull(Competition::getIsFrozen)
                        .or().ne(Competition::getIsFrozen, 1))
                // 只封榜未结束的竞赛：endTime 为空或晚于当前时间
                .and(wrapper -> wrapper.isNull(Competition::getEndTime)
                        .or().gt(Competition::getEndTime, now)));
        for (Competition competition : toFreezeList) {
            Competition updateCompetition = new Competition();
            updateCompetition.setId(competition.getId());
            updateCompetition.setIsFrozen(1);
            competitionService.updateById(updateCompetition);
            // 封榜状态变化影响榜单冻结边界，清除缓存等待下次查询重建
            competitionService.evictRankCache(competition.getId());
        }
        if (!toFreezeList.isEmpty()) {
            log.info("autoFreezeCompetition done, frozen count = {}, now = {}", toFreezeList.size(), now);
        }
    }
}
