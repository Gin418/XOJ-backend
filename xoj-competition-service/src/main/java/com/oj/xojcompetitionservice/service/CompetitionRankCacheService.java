package com.oj.xojcompetitionservice.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oj.model.vo.CompetitionRankItemVO;

import java.util.List;

/**
 * 竞赛排名缓存服务：双 Zset（实时榜 / 正式榜）承担排序，Hash 存储每用户每题详情。
 * 提交结果事件驱动单用户增量重算，查询未命中时由调用方全量重算后写入。
 */
public interface CompetitionRankCacheService {

    /**
     * 榜单缓存是否就绪（双榜均写入完成）
     */
    boolean hasRank(Long competitionId);

    /**
     * 读取榜单（按排名升序，不含用户信息与排名序号）
     *
     * @return 榜单列表；缓存未就绪或损坏时返回 null
     */
    List<CompetitionRankItemVO> getRankList(Long competitionId, boolean realTime);

    /**
     * 读取榜单分页（ZRANGE 按索引范围只取当前页，ZCARD 取总数，不拉取全量）
     *
     * @param pageNum  页码（从 1 开始）
     * @param pageSize 每页大小
     * @return 分页结果；缓存未就绪或损坏时返回 null
     */
    Page<CompetitionRankItemVO> getRankPage(Long competitionId, boolean realTime, long pageNum, long pageSize);

    /**
     * 计算用户在同分并列规则下的名次（= 榜单中首个同分成员的索引 + 1，如 1、2、2、4），
     * 用于分页时推导页首条目的真实名次；用户不在榜单中返回 0
     */
    long getTiedRank(Long competitionId, boolean realTime, Long userId);

    /**
     * 全量覆盖写入单个榜单（清空旧数据后写入，不置就绪标志，由调用方双榜写完后显式 markReady）
     */
    void saveRankList(Long competitionId, boolean realTime, List<CompetitionRankItemVO> rankList);

    /**
     * 标记榜单缓存就绪
     */
    void markReady(Long competitionId);

    /**
     * 增量更新单个用户在榜单中的条目（score 与详情）
     */
    void updateUserItem(Long competitionId, boolean realTime, CompetitionRankItemVO itemVO);

    /**
     * 清除竞赛的全部榜单缓存（竞赛信息变化/报名变化时调用，后续查询会懒重建）
     */
    void evict(Long competitionId);

    /**
     * 尝试获取重建锁（避免多实例/多线程并发重复全量重算）
     */
    boolean tryLockRebuild(Long competitionId);

    /**
     * 释放重建锁
     */
    void unlockRebuild(Long competitionId);
}
