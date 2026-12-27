package com.oj.xojcompetitionservice.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.google.gson.Gson;
import com.oj.model.vo.CompetitionRankItemVO;
import com.oj.xojcompetitionservice.service.CompetitionRankCacheService;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 竞赛排名缓存实现：
 * - 排序：Zset，score = penaltyTime - acceptedCount * SCORE_WEIGHT，member 为零填充 userId。
 *   ZRANGE 升序即排名从前到后：通过数越多 score 越小越靠前、罚时越小越靠前、
 *   同分时按 member 字典序（零填充后即 userId 升序），与原内存排序规则完全一致。
 * - 详情：Hash，field 为零填充 userId，value 为排名条目 JSON（不含用户信息与排名序号）。
 * - 实时榜与正式榜（封榜冻结语义）各维护一套 Zset + Hash。
 * - 过期：所有 key 设置 1 天 TTL（滑动过期，提交事件刷新），过期后由查询懒重建自动恢复，
 *   防止长期不活跃的竞赛榜单永久占用内存。
 */
@Service
public class CompetitionRankCacheServiceImpl implements CompetitionRankCacheService {

    private static final Gson GSON = new Gson();

    /**
     * 榜单缓存过期时间（天）：过期后由查询懒重建恢复
     */
    private static final long RANK_CACHE_TTL_DAYS = 1;

    /**
     * 榜单就绪标志 key（双榜均写入完成后置位）
     */
    private static final String READY_KEY_PREFIX = "competition:rank:ready:";

    /**
     * 实时榜 Zset key
     */
    private static final String REALTIME_ZSET_PREFIX = "competition:rank:realtime:";

    /**
     * 正式榜 Zset key
     */
    private static final String FORMAL_ZSET_PREFIX = "competition:rank:formal:";

    /**
     * 实时榜详情 Hash key
     */
    private static final String REALTIME_DETAIL_PREFIX = "competition:rank:realtime:detail:";

    /**
     * 正式榜详情 Hash key
     */
    private static final String FORMAL_DETAIL_PREFIX = "competition:rank:formal:detail:";

    /**
     * 重建锁 key
     */
    private static final String REBUILD_LOCK_PREFIX = "competition:rank:rebuild:lock:";

    /**
     * 重建锁超时（秒）：防止重建进程异常退出导致锁永久残留
     */
    private static final long REBUILD_LOCK_EXPIRE_SECONDS = 60L;

    /**
     * score 编码权重：需大于最大可能罚时（比赛秒数 + 失败次数 × 20 分钟），
     * 保证通过数多者 score 恒更小；double 精度 53 位足以精确覆盖实际取值范围
     */
    private static final long SCORE_WEIGHT = 1_000_000_000_000L;

    /**
     * userId 零填充位数（雪花 id 19 位，填充后同分按 userId 升序）
     */
    private static final int MEMBER_PADDING = 20;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public boolean hasRank(Long competitionId) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(READY_KEY_PREFIX + competitionId));
    }

    @Override
    public List<CompetitionRankItemVO> getRankList(Long competitionId, boolean realTime) {
        String zsetKey = zsetKey(competitionId, realTime);
        String detailKey = detailKey(competitionId, realTime);
        Set<String> members = stringRedisTemplate.opsForZSet().range(zsetKey, 0, -1);
        if (CollectionUtils.isEmpty(members)) {
            // 就绪的空榜返回空列表；未就绪返回 null 触发重建
            return hasRank(competitionId) ? Collections.emptyList() : null;
        }
        List<Object> hashKeys = new ArrayList<>(members);
        List<Object> detailValues = stringRedisTemplate.opsForHash().multiGet(detailKey, hashKeys);
        List<CompetitionRankItemVO> rankList = new ArrayList<>(hashKeys.size());
        for (Object detailValue : detailValues) {
            if (detailValue == null || StringUtils.isBlank(String.valueOf(detailValue))) {
                // 详情缺失视为缓存损坏，返回 null 触发重建
                return null;
            }
            rankList.add(GSON.fromJson(String.valueOf(detailValue), CompetitionRankItemVO.class));
        }
        return rankList;
    }

    @Override
    public Page<CompetitionRankItemVO> getRankPage(Long competitionId, boolean realTime, long pageNum, long pageSize) {
        String zsetKey = zsetKey(competitionId, realTime);
        String detailKey = detailKey(competitionId, realTime);
        Long total = stringRedisTemplate.opsForZSet().zCard(zsetKey);
        if (total == null || total == 0) {
            // 就绪的空榜返回空页；未就绪返回 null 触发重建
            return hasRank(competitionId) ? new Page<>(pageNum, pageSize, 0) : null;
        }
        long start = (pageNum - 1) * pageSize;
        long stop = start + pageSize - 1;
        if (start > total - 1) {
            // 页码超出榜单范围：返回空记录但保留总数
            return new Page<>(pageNum, pageSize, total);
        }
        // ZRANGE 按索引范围只取当前页成员，避免全量拉取
        Set<String> members = stringRedisTemplate.opsForZSet().range(zsetKey, start, stop);
        if (CollectionUtils.isEmpty(members)) {
            return hasRank(competitionId) ? new Page<>(pageNum, pageSize, total) : null;
        }
        List<Object> hashKeys = new ArrayList<>(members);
        List<Object> detailValues = stringRedisTemplate.opsForHash().multiGet(detailKey, hashKeys);
        List<CompetitionRankItemVO> rankList = new ArrayList<>(hashKeys.size());
        for (Object detailValue : detailValues) {
            if (detailValue == null || StringUtils.isBlank(String.valueOf(detailValue))) {
                // 详情缺失视为缓存损坏，返回 null 触发重建
                return null;
            }
            rankList.add(GSON.fromJson(String.valueOf(detailValue), CompetitionRankItemVO.class));
        }
        Page<CompetitionRankItemVO> page = new Page<>(pageNum, pageSize, total);
        page.setRecords(rankList);
        return page;
    }

    @Override
    public long getTiedRank(Long competitionId, boolean realTime, Long userId) {
        String zsetKey = zsetKey(competitionId, realTime);
        String member = memberOf(userId);
        Double score = stringRedisTemplate.opsForZSet().score(zsetKey, member);
        if (score == null) {
            return 0;
        }
        // 并列名次 = 分数严格小于该成员的成员数 + 1（ZCOUNT 一次命令，O(logN)）。
        // opsForZSet().count 只支持闭区间，用 Math.nextDown 取比 score 小一个 ULP 的上界，
        // double 的离散性保证 (nextDown(score), score) 内不存在任何成员分数，等价于开区间 (-inf, score)
        Long lowerCount = stringRedisTemplate.opsForZSet().count(zsetKey,
                Double.NEGATIVE_INFINITY, Math.nextDown(score));
        return lowerCount == null ? 0 : lowerCount + 1;
    }

    @Override
    public void saveRankList(Long competitionId, boolean realTime, List<CompetitionRankItemVO> rankList) {
        String zsetKey = zsetKey(competitionId, realTime);
        String detailKey = detailKey(competitionId, realTime);
        // 先清空旧数据再写入，避免参赛用户减少时残留过期成员
        stringRedisTemplate.delete(zsetKey);
        stringRedisTemplate.delete(detailKey);
        if (CollectionUtils.isEmpty(rankList)) {
            return;
        }
        Map<String, String> detailMap = new HashMap<>(rankList.size());
        for (CompetitionRankItemVO itemVO : rankList) {
            String member = memberOf(itemVO.getUserId());
            stringRedisTemplate.opsForZSet().add(zsetKey, member, scoreOf(itemVO));
            detailMap.put(member, GSON.toJson(itemVO));
        }
        stringRedisTemplate.opsForHash().putAll(detailKey, detailMap);
        stringRedisTemplate.expire(zsetKey, RANK_CACHE_TTL_DAYS, TimeUnit.DAYS);
        stringRedisTemplate.expire(detailKey, RANK_CACHE_TTL_DAYS, TimeUnit.DAYS);
    }

    @Override
    public void markReady(Long competitionId) {
        String readyKey = READY_KEY_PREFIX + competitionId;
        stringRedisTemplate.opsForValue().set(readyKey, "1");
        stringRedisTemplate.expire(readyKey, RANK_CACHE_TTL_DAYS, TimeUnit.DAYS);
    }

    @Override
    public void updateUserItem(Long competitionId, boolean realTime, CompetitionRankItemVO itemVO) {
        String member = memberOf(itemVO.getUserId());
        String zsetKey = zsetKey(competitionId, realTime);
        String detailKey = detailKey(competitionId, realTime);
        stringRedisTemplate.opsForZSet().add(zsetKey, member, scoreOf(itemVO));
        stringRedisTemplate.opsForHash().put(detailKey, member, GSON.toJson(itemVO));
        // 滑动过期：活跃竞赛的榜单随提交不断续期，1 天无提交后整体过期
        stringRedisTemplate.expire(zsetKey, RANK_CACHE_TTL_DAYS, TimeUnit.DAYS);
        stringRedisTemplate.expire(detailKey, RANK_CACHE_TTL_DAYS, TimeUnit.DAYS);
        stringRedisTemplate.expire(READY_KEY_PREFIX + competitionId, RANK_CACHE_TTL_DAYS, TimeUnit.DAYS);
    }

    @Override
    public void evict(Long competitionId) {
        stringRedisTemplate.delete(READY_KEY_PREFIX + competitionId);
        stringRedisTemplate.delete(REALTIME_ZSET_PREFIX + competitionId);
        stringRedisTemplate.delete(FORMAL_ZSET_PREFIX + competitionId);
        stringRedisTemplate.delete(REALTIME_DETAIL_PREFIX + competitionId);
        stringRedisTemplate.delete(FORMAL_DETAIL_PREFIX + competitionId);
    }

    @Override
    public boolean tryLockRebuild(Long competitionId) {
        return Boolean.TRUE.equals(stringRedisTemplate.opsForValue()
                .setIfAbsent(REBUILD_LOCK_PREFIX + competitionId, "1",
                        REBUILD_LOCK_EXPIRE_SECONDS, TimeUnit.SECONDS));
    }

    @Override
    public void unlockRebuild(Long competitionId) {
        stringRedisTemplate.delete(REBUILD_LOCK_PREFIX + competitionId);
    }

    /**
     * 榜单 Zset key
     */
    private String zsetKey(Long competitionId, boolean realTime) {
        return (realTime ? REALTIME_ZSET_PREFIX : FORMAL_ZSET_PREFIX) + competitionId;
    }

    /**
     * 榜单详情 Hash key
     */
    private String detailKey(Long competitionId, boolean realTime) {
        return (realTime ? REALTIME_DETAIL_PREFIX : FORMAL_DETAIL_PREFIX) + competitionId;
    }

    /**
     * Zset member：零填充 userId，同分时字典序升序即 userId 升序
     */
    private String memberOf(Long userId) {
        return String.format("%0" + MEMBER_PADDING + "d", userId);
    }

    /**
     * 三维排序（通过数降序、罚时升序、userId 升序）编码为单 score：
     * ZRANGE 升序取即排名从前到后，member 负责第三维
     */
    private double scoreOf(CompetitionRankItemVO itemVO) {
        return (double) (itemVO.getPenaltyTime() - itemVO.getAcceptedCount() * SCORE_WEIGHT);
    }
}
