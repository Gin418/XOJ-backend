package com.oj.xojquestionservice.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oj.common.common.ErrorCode;
import com.oj.common.constant.CommonConstant;
import com.oj.common.constant.RedisConstant;
import com.oj.common.exception.BusinessException;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.common.utils.SqlUtils;
import com.oj.model.dto.questionsubmit.QuestionSubmitAddRequest;
import com.oj.model.dto.questionsubmit.QuestionSubmitQueryRequest;
import com.oj.model.entity.Question;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.entity.User;
import com.oj.model.enums.JudgeInfoMessageEnum;
import com.oj.model.enums.QuestionStatusEnum;
import com.oj.model.enums.QuestionSubmitLanguageEnum;
import com.oj.model.enums.UserRoleEnum;
import com.oj.model.vo.DailyQuestionRankItemVO;
import com.oj.model.vo.DailySubmitStatsVO;
import com.oj.model.vo.MySubmitStatsVO;
import com.oj.model.vo.QuestionSubmitCountVo;
import com.oj.model.vo.QuestionSubmitVO;
import com.oj.model.vo.QuestionVO;
import com.oj.xojquestionservice.mapper.QuestionSubmitMapper;
import com.oj.xojquestionservice.rabbitmq.MyMessageProducer;
import com.oj.xojquestionservice.service.QuestionService;
import com.oj.xojquestionservice.service.QuestionSubmitService;
import com.oj.xojserviceclient.service.CompetitionFeignClient;
import com.oj.xojserviceclient.service.JudgeFeignClient;
import com.oj.xojserviceclient.service.UserFeignClient;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
* @author Gin
* @description 针对表【question_submit(题目提交)】的数据库操作Service实现
* @createDate 2023-08-07 20:58:53
*/
@Service
public class QuestionSubmitServiceImpl extends ServiceImpl<QuestionSubmitMapper, QuestionSubmit>
    implements QuestionSubmitService {
    
    @Resource
    private QuestionService questionService;

    @Resource
    private UserFeignClient userFeignClient;

    @Resource
    @Lazy
    private JudgeFeignClient judgeFeignClient;

    @Resource
    private CompetitionFeignClient competitionFeignClient;

    @Resource
    private MyMessageProducer myMessageProducer;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 提交限流 Lua 脚本（滑动窗口）：移除窗口外的记录后，窗口内次数达到上限则拒绝，否则记录本次提交。
     * 返回 1 表示允许提交，0 表示触发限流
     */
    private static final RedisScript<Long> SUBMIT_RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            "local key = KEYS[1] " +
            "local limit = tonumber(ARGV[1]) " +
            "local windowMs = tonumber(ARGV[2]) " +
            "local now = tonumber(ARGV[3]) " +
            "local member = ARGV[4] " +
            "redis.call('ZREMRANGEBYSCORE', key, 0, now - windowMs) " +
            "local count = redis.call('ZCARD', key) " +
            "if count >= limit then return 0 end " +
            "redis.call('ZADD', key, now, member) " +
            "redis.call('PEXPIRE', key, windowMs) " +
            "return 1", Long.class);

    /**
     * 提交题目
     *
     * @param questionSubmitAddRequest
     * @param userId
     * @return
     */
    @Override
    public long doQuestionSubmit(QuestionSubmitAddRequest questionSubmitAddRequest, Long userId) {
        // 校验编程语言是否合法
        Integer languageId = questionSubmitAddRequest.getLanguageId();
        QuestionSubmitLanguageEnum languageEnum = QuestionSubmitLanguageEnum.getEnumByValue(languageId);
        if (languageEnum == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "编程语言错误");
        }
        long questionId = questionSubmitAddRequest.getQuestionId();
        // 判断实体是否存在，根据类别获取实体
        Question question = questionService.getById(questionId);
        if (question == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        // 未登录不能提交
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        // 提交限流：同一用户 10 秒内最多提交 5 次（滑动窗口）
        checkSubmitRateLimit(userId);
        // 竞赛提交：记录所属竞赛（题库提交为空）；竞赛存在/结束时间等状态校验由竞赛提交接口统一负责
        Long competitionId = questionSubmitAddRequest.getCompetitionId();
        // 每个用户串行提交题目
        QuestionSubmit questionSubmit = new QuestionSubmit();
        questionSubmit.setUserId(userId);
        questionSubmit.setQuestionId(questionId);
        questionSubmit.setCode(questionSubmitAddRequest.getCode());
        questionSubmit.setLanguage(languageEnum.getLanguageTitle());
        // 竞赛提交：记录所属竞赛（题库提交为空）
        questionSubmit.setCompetitionId(questionSubmitAddRequest.getCompetitionId());
        // 设置初始状态（判题状态由 status 字段承载）
        questionSubmit.setStatus(JudgeInfoMessageEnum.WAITING_JUDGE.getValue());
        boolean save = this.save(questionSubmit);
        if (!save){
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "数据插入失败");
        }
        // 题目提交数 +1
        questionService.updateQuestionSubmitNum(questionId);
        // 竞赛提交：竞赛题目提交数 +1
        if (competitionId != null) {
            competitionFeignClient.updateCompetitionQuestionSubmitNum(competitionId, questionId);
        }
        Long questionSubmitId = questionSubmit.getId();
        // 发送消息
        myMessageProducer.sendMessage("code_exchange", "my_routingKey", String.valueOf(questionSubmitId));
        // 执行判题服务
//        CompletableFuture.runAsync(() -> {
//            judgeFeignClient.doJudge(questionSubmitId);
//        });
        return questionSubmitId;
    }

    /**
     * 重新判题（支持批量）：逐条恢复为等待判题并重发判题消息，失败项收集后统一抛出异常
     *
     * @param questionSubmitIds 提交记录 id 列表
     */
    @Override
    public void rejudgeQuestionSubmit(List<Long> questionSubmitIds) {
        ThrowUtils.throwIf(CollectionUtils.isEmpty(questionSubmitIds), ErrorCode.PARAMS_ERROR,
                "提交记录 id 列表不能为空");
        // 去重，避免同一提交被重复发送判题消息
        Set<Long> idSet = new LinkedHashSet<>(questionSubmitIds);
        // 逐条重判并收集失败明细，全部处理完后再统一抛出
        List<String> failMessages = new ArrayList<>();
        for (Long questionSubmitId : idSet) {
            if (questionSubmitId == null || questionSubmitId <= 0) {
                failMessages.add("提交记录 id 不合法: " + questionSubmitId);
                continue;
            }
            try {
                rejudgeSingle(questionSubmitId);
            } catch (Exception e) {
                failMessages.add("id=" + questionSubmitId + ": " + e.getMessage());
            }
        }
        ThrowUtils.throwIf(!failMessages.isEmpty(), ErrorCode.OPERATION_ERROR,
                "部分提交重新判题失败: " + String.join("; ", failMessages));
    }

    /**
     * 重新判题单条提交：校验提交状态后恢复为等待判题并重发判题消息，判题服务重新执行完整判题流程
     *
     * @param questionSubmitId 提交记录 id
     */
    private void rejudgeSingle(long questionSubmitId) {
        QuestionSubmit questionSubmit = this.getById(questionSubmitId);
        ThrowUtils.throwIf(questionSubmit == null, ErrorCode.NOT_FOUND_ERROR, "提交记录不存在");
        // 竞赛提交涉及竞赛榜单缓存与首杀等联动数据，重新判题会导致榜单数据不一致，不支持重判
        ThrowUtils.throwIf(questionSubmit.getCompetitionId() != null, ErrorCode.OPERATION_ERROR,
                "竞赛提交不支持重新判题");
        // 判题进行中（Redis 存在过程状态）时拒绝重判，避免同一提交被并发判题
        String processStatus = stringRedisTemplate.opsForValue()
                .get(RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + questionSubmitId);
        ThrowUtils.throwIf(StringUtils.isNotBlank(processStatus), ErrorCode.OPERATION_ERROR,
                "题目正在评测中，请稍后再试");
        // 原判题结果为通过时先回滚题目通过数，重判后若仍通过由判题服务重新 +1，保证计数不重复累加
        if (JudgeInfoMessageEnum.ACCEPTED.getValue().equals(questionSubmit.getStatus())) {
            questionService.decreaseQuestionAcceptNum(questionSubmit.getQuestionId());
        }
        // 清空旧判题结果并将状态恢复为等待判题（防止判题失败时残留旧结果与状态不一致）
        UpdateWrapper<QuestionSubmit> updateWrapper = new UpdateWrapper<>();
        updateWrapper.eq("id", questionSubmitId)
                .set("status", JudgeInfoMessageEnum.WAITING_JUDGE.getValue())
                .set("judgeInfo", null)
                .set("caseResults", null);
        boolean update = this.update(updateWrapper);
        ThrowUtils.throwIf(!update, ErrorCode.SYSTEM_ERROR, "提交状态更新失败");
        // 清除 Redis 中的判题过程状态，防止残留中间状态拦截重判
        stringRedisTemplate.delete(RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + questionSubmitId);
        // 重新发送判题消息，判题服务重新执行完整判题逻辑
        myMessageProducer.sendMessage("code_exchange", "my_routingKey", String.valueOf(questionSubmitId));
    }

    /**
     * 提交限流校验：同一用户 10 秒内最多提交 5 次（Redis ZSET 滑动窗口，Lua 脚本保证原子性）
     *
     * @param userId
     */
    private void checkSubmitRateLimit(Long userId) {
        long now = System.currentTimeMillis();
        String key = RedisConstant.SUBMIT_RATE_LIMIT_KEY_PREFIX + userId;
        // 同毫秒多次请求时用 UUID 后缀保证 member 唯一，避免 ZADD 覆盖导致计数偏小
        String member = now + "-" + IdUtil.simpleUUID();
        // stringRedisTemplate 的 StringRedisSerializer 只能序列化 String，Lua 脚本参数需转字符串（脚本内用 tonumber 还原）
        Long allowed = stringRedisTemplate.execute(SUBMIT_RATE_LIMIT_SCRIPT,
                Collections.singletonList(key),
                String.valueOf(RedisConstant.SUBMIT_RATE_LIMIT_MAX_COUNT),
                String.valueOf(RedisConstant.SUBMIT_RATE_LIMIT_WINDOW_MILLIS),
                String.valueOf(now),
                member);
        if (allowed == null || allowed == 0L) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUEST, "提交过于频繁，请稍后再试");
        }
    }


    /**
     * 获取查询包装类（用户根据哪些字段查询，根据前端传来的请求对象，得到 mybatis 框架支持的查询 QueryWrapper 类）
     *
     * @param questionSubmitQueryRequest
     * @return
     */
    @Override
    public QueryWrapper<QuestionSubmit> getQueryWrapper(QuestionSubmitQueryRequest questionSubmitQueryRequest) {
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        if (questionSubmitQueryRequest == null) {
            return queryWrapper;
        }
        Integer languageId = questionSubmitQueryRequest.getLanguageId();
        String language = "";
        if (languageId != null) {
            language = QuestionSubmitLanguageEnum.getEnumByValue(languageId).getLanguageTitle();
        }
        List<Long> questionIds = questionSubmitQueryRequest.getQuestionIds();
        Long userId = questionSubmitQueryRequest.getUserId();
        List<Long> userIds = questionSubmitQueryRequest.getUserIds();
        String sortField = questionSubmitQueryRequest.getSortField();
        String sortOrder = questionSubmitQueryRequest.getSortOrder();
        String status = questionSubmitQueryRequest.getStatus();

        // 拼接查询条件
        queryWrapper.eq(StringUtils.isNotBlank(language), "language", language);
        queryWrapper.eq(ObjectUtils.isNotEmpty(userId), "userId", userId);
        queryWrapper.in(CollectionUtils.isNotEmpty(userIds), "userId", userIds);
        queryWrapper.eq(StringUtils.isNotBlank(status), "status", status);
        queryWrapper.in(ObjectUtils.isNotEmpty(questionIds), "questionId", questionIds);
        queryWrapper.eq("isDelete", false);
        queryWrapper.orderBy(SqlUtils.validSortField(sortField), sortOrder.equals(CommonConstant.SORT_ORDER_ASC),
                sortField);
        return queryWrapper;
    }

    @Override
    public QuestionSubmit fillJudgeStatusFromRedis(QuestionSubmit questionSubmit) {
        if (questionSubmit == null) {
            return null;
        }
        String status = stringRedisTemplate.opsForValue()
                .get(RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + questionSubmit.getId());
        if (StringUtils.isNotBlank(status)) {
            questionSubmit.setStatus(status);
        }
        return questionSubmit;
    }

    @Override
    public void fillJudgeStatusFromRedis(List<QuestionSubmit> questionSubmitList) {
        if (CollectionUtils.isEmpty(questionSubmitList)) {
            return;
        }
        List<String> keys = questionSubmitList.stream()
                .map(submit -> RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + submit.getId())
                .collect(Collectors.toList());
        List<String> statusList = stringRedisTemplate.opsForValue().multiGet(keys);
        if (CollectionUtils.isEmpty(statusList)) {
            return;
        }
        for (int i = 0; i < questionSubmitList.size() && i < statusList.size(); i++) {
            String status = statusList.get(i);
            if (StringUtils.isNotBlank(status)) {
                questionSubmitList.get(i).setStatus(status);
            }
        }
    }

    @Override
    public QuestionSubmitVO getQuestionSubmitVO(QuestionSubmit questionSubmit) {
        return getQuestionSubmitVO(questionSubmit, getAcceptedQuestionIds(GatewayHeaderUtil.getUserId()));
    }

    /**
     * 封装提交记录（传入当前用户已通过的题目集合，避免逐条查询数据库）
     *
     * @param questionSubmit
     * @param acceptedQuestionIds 当前登录用户已通过的题目 id 集合
     * @return
     */
    private QuestionSubmitVO getQuestionSubmitVO(QuestionSubmit questionSubmit, Set<Long> acceptedQuestionIds) {
        QuestionSubmitVO questionSubmitVO = QuestionSubmitVO.objToVo(questionSubmit);
        // 脱敏：本人、管理员或已通过该题目的用户可见代码，未登录一律隐藏
        Long currentUserId = GatewayHeaderUtil.getUserId();
        if (!canViewCode(questionSubmit, currentUserId, acceptedQuestionIds)) {
            questionSubmitVO.setCode(null);
        }
        return questionSubmitVO;
    }

    /**
     * 判断当前用户是否可见该提交的代码：本人、管理员或已通过该题目
     *
     * @param questionSubmit
     * @param currentUserId
     * @param acceptedQuestionIds
     * @return
     */
    private boolean canViewCode(QuestionSubmit questionSubmit, Long currentUserId, Set<Long> acceptedQuestionIds) {
        // 未登录一律隐藏
        if (currentUserId == null || currentUserId <= 0) {
            return false;
        }
        // 本人提交的代码
        if (currentUserId.equals(questionSubmit.getUserId())) {
            return true;
        }
        // 管理员
        if (UserRoleEnum.ADMIN.getValue().equals(GatewayHeaderUtil.getUserRole())) {
            return true;
        }
        // 已通过该题目
        return acceptedQuestionIds.contains(questionSubmit.getQuestionId());
    }

    /**
     * 查询当前用户已通过（AC）的题目 id 集合
     *
     * @param userId
     * @return
     */
    private Set<Long> getAcceptedQuestionIds(Long userId) {
        if (userId == null || userId <= 0) {
            return Collections.emptySet();
        }
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.select("questionId");
        queryWrapper.eq("userId", userId);
        queryWrapper.eq("status", JudgeInfoMessageEnum.ACCEPTED.getValue());
        queryWrapper.eq("isDelete", false);
        return this.list(queryWrapper).stream()
                .map(QuestionSubmit::getQuestionId)
                .collect(Collectors.toSet());
    }

    @Override
    public Page<QuestionSubmitVO> getQuestionSubmitVOPage(Page<QuestionSubmit> questionSubmitPage, List<Question> questions) {
        List<QuestionSubmit> questionSubmitList = questionSubmitPage.getRecords();
        Page<QuestionSubmitVO> questionSubmitVOPage = new Page<>(questionSubmitPage.getCurrent(), questionSubmitPage.getSize(), questionSubmitPage.getTotal());
        if (CollectionUtils.isEmpty(questionSubmitList)) {
            return questionSubmitVOPage;
        }
        // 判题进行中的提交用 Redis 过程状态覆盖数据库中的等待判题状态
        fillJudgeStatusFromRedis(questionSubmitList);
        Map<Long, Question> questionMap = questions.stream().collect(Collectors.toMap(Question::getId, question -> question, (o1, o2) -> o1));
        // 批量查询提交用户信息
        Set<Long> userIdSet = questionSubmitList.stream().map(QuestionSubmit::getUserId).collect(Collectors.toSet());
        Map<Long, List<User>> userIdUserListMap = userFeignClient.listByIds(userIdSet).stream()
                .collect(Collectors.groupingBy(User::getId));
        List<QuestionSubmitVO> questionSubmitVOList = questionSubmitList.stream()
                .map(questionSubmit -> {
                    // 列表不返回用户代码：代码仅能通过提交详情接口查看（本人/管理员/已通过该题目）
                    QuestionSubmitVO questionSubmitVO = QuestionSubmitVO.objToVo(questionSubmit);
                    questionSubmitVO.setCode(null);
                    Long questionId = questionSubmit.getQuestionId();
                    Question question = questionMap.get(questionId);
                    if (question != null) {
                        questionSubmitVO.setQuestionVO(QuestionVO.objToVo(question));
                    }
                    Long userId = questionSubmit.getUserId();
                    User user = null;
                    if (userIdUserListMap.containsKey(userId)) {
                        user = userIdUserListMap.get(userId).get(0);
                    }
                    questionSubmitVO.setUserVO(userFeignClient.getUserVO(user));
                    return questionSubmitVO;
                })
                .collect(Collectors.toList());
        questionSubmitVOPage.setRecords(questionSubmitVOList);
        return questionSubmitVOPage;
    }

    @Override
    public QuestionSubmitVO getQuestionSubmitDetail(long questionSubmitId) {
        // 判题进行中的提交用 Redis 过程状态覆盖数据库中的等待判题状态
        QuestionSubmit questionSubmit = fillJudgeStatusFromRedis(this.getById(questionSubmitId));
        ThrowUtils.throwIf(questionSubmit == null, ErrorCode.NOT_FOUND_ERROR, "提交记录不存在");
        Long currentUserId = GatewayHeaderUtil.getUserId();
        Set<Long> acceptedQuestionIds = getAcceptedQuestionIds(currentUserId);
        // 代码参考权限：本人、管理员或已通过该题目的用户可查看详情（含代码），其余拒绝
        if (!canViewCode(questionSubmit, currentUserId, acceptedQuestionIds)) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "通过该题目后才能查看代码参考");
        }
        QuestionSubmitVO questionSubmitVO = getQuestionSubmitVO(questionSubmit, acceptedQuestionIds);
        // 组装题目信息
        Question question = questionService.getById(questionSubmit.getQuestionId());
        if (question != null) {
            questionSubmitVO.setQuestionVO(QuestionVO.objToVo(question));
        }
        // 组装提交用户信息
        Long userId = questionSubmit.getUserId();
        if (userId != null) {
            List<User> users = userFeignClient.listByIds(Collections.singleton(userId));
            if (CollectionUtils.isNotEmpty(users)) {
                questionSubmitVO.setUserVO(userFeignClient.getUserVO(users.get(0)));
            }
        }
        return questionSubmitVO;
    }

    @Override
    public QuestionSubmitCountVo getQuestionSubmitCount(long id) {
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("userId", id);
        queryWrapper.eq("isDelete", false);
        long count = this.count(queryWrapper);
        QuestionSubmitCountVo questionSubmitCountVo = new QuestionSubmitCountVo();
        questionSubmitCountVo.setTotal(count);
        return questionSubmitCountVo;
    }

    @Override
    public QuestionSubmitCountVo getQuestionSubmitStats(long id) {
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("userId", id);
        queryWrapper.eq("isDelete", false);
        queryWrapper.eq("status", JudgeInfoMessageEnum.ACCEPTED.getValue());
        List<QuestionSubmit> list = this.list(queryWrapper);
        long count = list.size();
        long passed = list.stream().map(QuestionSubmit::getQuestionId).distinct().count();
        QuestionSubmitCountVo questionSubmitCountVo = new QuestionSubmitCountVo();
        questionSubmitCountVo.setTotal(count);
        questionSubmitCountVo.setPassed(passed);
        return questionSubmitCountVo;
    }

    @Override
    public Map<Long, Integer> getQuestionStatusMap(Long userId, List<Long> questionIds) {
        if (userId == null || userId <= 0 || CollectionUtils.isEmpty(questionIds)) {
            return Collections.emptyMap();
        }
        // 查询当前用户对这批题目的提交记录（题目 id 和状态）
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.select("questionId", "status");
        queryWrapper.eq("userId", userId);
        queryWrapper.in("questionId", questionIds);
        queryWrapper.eq("isDelete", false);
        List<QuestionSubmit> submitList = this.list(queryWrapper);
        // 按题目聚合：任一提交通过即算通过，否则为提交未通过
        Map<Long, Boolean> questionPassedMap = new HashMap<>();
        for (QuestionSubmit submit : submitList) {
            boolean passed = JudgeInfoMessageEnum.ACCEPTED.getValue().equals(submit.getStatus());
            questionPassedMap.merge(submit.getQuestionId(), passed, (oldValue, newValue) -> oldValue || newValue);
        }
        return questionPassedMap.entrySet().stream().collect(Collectors.toMap(
                Map.Entry::getKey,
                entry -> entry.getValue() ? QuestionStatusEnum.PASSED.getValue() : QuestionStatusEnum.FAILED.getValue()));
    }

    @Override
    public List<Long> getQuestionIdsByStatus(Long userId, Integer questionStatus) {
        QuestionStatusEnum statusEnum = QuestionStatusEnum.getEnumByValue(questionStatus);
        if (statusEnum == null) {
            return Collections.emptyList();
        }
        // 查询当前用户提交过的题目及是否通过
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.select("questionId", "status");
        queryWrapper.eq("userId", userId);
        queryWrapper.eq("isDelete", false);
        List<QuestionSubmit> submitList = this.list(queryWrapper);
        Map<Long, Boolean> questionPassedMap = new HashMap<>();
        for (QuestionSubmit submit : submitList) {
            boolean passed = JudgeInfoMessageEnum.ACCEPTED.getValue().equals(submit.getStatus());
            questionPassedMap.merge(submit.getQuestionId(), passed, (oldValue, newValue) -> oldValue || newValue);
        }
        // 通过：任一提交 AC 的题目
        if (statusEnum == QuestionStatusEnum.PASSED) {
            return questionPassedMap.entrySet().stream()
                    .filter(Map.Entry::getValue)
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
        }
        // 提交未通过：提交过但从未 AC 的题目
        if (statusEnum == QuestionStatusEnum.FAILED) {
            return questionPassedMap.entrySet().stream()
                    .filter(entry -> !entry.getValue())
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
        }
        // 未提交：题库所有题目排除提交过的
        List<Long> allQuestionIds = questionService.lambdaQuery()
                .select(Question::getId)
                .list().stream()
                .map(Question::getId)
                .collect(Collectors.toList());
        allQuestionIds.removeAll(questionPassedMap.keySet());
        return allQuestionIds;
    }

    @Override
    public MySubmitStatsVO getMySubmitStats(long userId) {
        LocalDate today = LocalDate.now();
        // 今日零点
        LocalDateTime todayStart = today.atStartOfDay();
        // 本月 1 号零点
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();

        // 今日提交数
        QueryWrapper<QuestionSubmit> todayWrapper = new QueryWrapper<>();
        todayWrapper.eq("userId", userId);
        todayWrapper.eq("isDelete", false);
        todayWrapper.ge("createTime", todayStart);
        long todaySubmitCount = this.count(todayWrapper);

        // 本月提交数
        QueryWrapper<QuestionSubmit> monthWrapper = new QueryWrapper<>();
        monthWrapper.eq("userId", userId);
        monthWrapper.eq("isDelete", false);
        monthWrapper.ge("createTime", monthStart);
        long monthSubmitCount = this.count(monthWrapper);

        // 本月通过数
        QueryWrapper<QuestionSubmit> acceptedWrapper = new QueryWrapper<>();
        acceptedWrapper.eq("userId", userId);
        acceptedWrapper.eq("isDelete", false);
        acceptedWrapper.ge("createTime", monthStart);
        acceptedWrapper.eq("status", JudgeInfoMessageEnum.ACCEPTED.getValue());
        long monthAcceptedCount = this.count(acceptedWrapper);

        // 连续提交天数：统计所有提交日期，若今天已提交则从今天起算，否则从昨天起算
        QueryWrapper<QuestionSubmit> historyWrapper = new QueryWrapper<>();
        historyWrapper.select("createTime");
        historyWrapper.eq("userId", userId);
        historyWrapper.eq("isDelete", false);
        Set<LocalDate> submitDates = this.list(historyWrapper).stream()
                .map(QuestionSubmit::getCreateTime)
                .filter(Objects::nonNull)
                .map(date -> date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate())
                .collect(Collectors.toSet());
        long continuousSubmitDays = 0;
        LocalDate cursor = submitDates.contains(today) ? today : today.minusDays(1);
        while (submitDates.contains(cursor)) {
            continuousSubmitDays++;
            cursor = cursor.minusDays(1);
        }

        MySubmitStatsVO mySubmitStatsVO = new MySubmitStatsVO();
        mySubmitStatsVO.setTodaySubmitCount(todaySubmitCount);
        mySubmitStatsVO.setMonthSubmitCount(monthSubmitCount);
        mySubmitStatsVO.setContinuousSubmitDays(continuousSubmitDays);
        mySubmitStatsVO.setMonthAcceptedCount(monthAcceptedCount);
        return mySubmitStatsVO;
    }

    @Override
    public List<DailySubmitStatsVO> getRecentDailySubmitStats(long userId, int days) {
        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(days - 1);
        // 查询最近 N 天的提交时间和判题状态
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.select("createTime", "status");
        queryWrapper.eq("userId", userId);
        queryWrapper.eq("isDelete", false);
        queryWrapper.ge("createTime", startDate.atStartOfDay());
        List<QuestionSubmit> submitList = this.list(queryWrapper);
        // 按天聚合提交次数与 AC 次数
        Map<LocalDate, Long> submitCountMap = new HashMap<>();
        Map<LocalDate, Long> acceptedCountMap = new HashMap<>();
        for (QuestionSubmit submit : submitList) {
            if (submit.getCreateTime() == null) {
                continue;
            }
            LocalDate date = submit.getCreateTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            submitCountMap.merge(date, 1L, Long::sum);
            if (JudgeInfoMessageEnum.ACCEPTED.getValue().equals(submit.getStatus())) {
                acceptedCountMap.merge(date, 1L, Long::sum);
            }
        }
        // 按日期升序补齐每一天，无提交的日期补 0
        List<DailySubmitStatsVO> statsVOList = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate date = startDate.plusDays(i);
            DailySubmitStatsVO dailySubmitStatsVO = new DailySubmitStatsVO();
            dailySubmitStatsVO.setDate(date.toString());
            dailySubmitStatsVO.setSubmitCount(submitCountMap.getOrDefault(date, 0L));
            dailySubmitStatsVO.setAcceptedCount(acceptedCountMap.getOrDefault(date, 0L));
            statsVOList.add(dailySubmitStatsVO);
        }
        return statsVOList;
    }

    @Override
    public List<DailyQuestionRankItemVO> getDailyQuestionRank(int limit) {
        // 当天每日一题
        Question dailyQuestion = questionService.getDailyQuestion();
        if (dailyQuestion == null) {
            return Collections.emptyList();
        }
        // 查询当天在该题上的题库 AC 提交（排除竞赛提交，按通过时间升序）
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        QueryWrapper<QuestionSubmit> queryWrapper = new QueryWrapper<>();
        queryWrapper.select("userId", "createTime");
        queryWrapper.eq("questionId", dailyQuestion.getId());
        queryWrapper.isNull("competitionId");
        queryWrapper.eq("status", JudgeInfoMessageEnum.ACCEPTED.getValue());
        queryWrapper.eq("isDelete", false);
        queryWrapper.ge("createTime", todayStart);
        queryWrapper.lt("createTime", todayStart.plusDays(1));
        queryWrapper.orderByAsc("createTime");
        List<QuestionSubmit> submitList = this.list(queryWrapper);
        if (CollectionUtils.isEmpty(submitList)) {
            return Collections.emptyList();
        }
        // 同一用户保留最早通过的一次，按通过时间升序取前 limit 名
        Map<Long, Date> firstAcceptedTimeMap = new LinkedHashMap<>();
        for (QuestionSubmit submit : submitList) {
            if (submit.getUserId() == null || submit.getCreateTime() == null) {
                continue;
            }
            firstAcceptedTimeMap.putIfAbsent(submit.getUserId(), submit.getCreateTime());
        }
        List<Long> userIds = firstAcceptedTimeMap.keySet().stream().limit(limit).collect(Collectors.toList());
        if (CollectionUtils.isEmpty(userIds)) {
            return Collections.emptyList();
        }
        // 批量查询用户信息，避免 N+1
        Map<Long, User> userMap = userFeignClient.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        // 组装榜单（1 为最早通过）
        List<DailyQuestionRankItemVO> rankList = new ArrayList<>();
        int rank = 1;
        for (Long userId : userIds) {
            DailyQuestionRankItemVO itemVO = new DailyQuestionRankItemVO();
            itemVO.setRank(rank++);
            itemVO.setUserId(userId);
            itemVO.setUserVO(userFeignClient.getUserVO(userMap.get(userId)));
            itemVO.setAcceptedTime(firstAcceptedTimeMap.get(userId));
            rankList.add(itemVO);
        }
        return rankList;
    }


}




