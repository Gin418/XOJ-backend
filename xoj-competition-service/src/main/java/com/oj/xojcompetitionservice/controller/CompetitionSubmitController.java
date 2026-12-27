package com.oj.xojcompetitionservice.controller;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oj.xojcompetitionservice.service.CompetitionService;
import com.oj.xojcompetitionservice.service.CompetitionQuestionService;
import com.oj.common.common.BaseResponse;
import com.oj.common.common.ErrorCode;
import com.oj.common.common.ResultUtils;
import com.oj.common.constant.UserConstant;
import com.oj.common.exception.BusinessException;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.model.codesandbox.JudgeInfo;
import com.oj.model.dto.competition.CompetitionSubmitInnerQueryRequest;
import com.oj.model.dto.competition.CompetitionSubmitQueryRequest;
import com.oj.model.dto.questionsubmit.QuestionSubmitAddRequest;
import com.oj.model.entity.Competition;
import com.oj.model.entity.CompetitionQuestion;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.entity.User;
import com.oj.model.enums.JudgeInfoMessageEnum;
import com.oj.model.enums.QuestionSubmitLanguageEnum;
import com.oj.model.vo.CompetitionSubmitVO;
import com.oj.model.vo.InnerQuestionSubmitPageVO;
import com.oj.model.vo.JudgeCaseResult;
import com.oj.model.vo.QuestionSimpleVO;
import com.oj.xojcompetitionservice.rabbitmq.CompetitionRankEventProducer;
import com.oj.xojserviceclient.service.QuestionFeignClient;
import com.oj.xojserviceclient.service.UserFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 竞赛提交记录接口
 */
@RestController
@RequestMapping("/submit")
@Slf4j
public class CompetitionSubmitController {

    @Resource
    private CompetitionQuestionService competitionQuestionService;

    @Resource
    private CompetitionService competitionService;

    @Resource
    private QuestionFeignClient questionFeignClient;

    @Resource
    private UserFeignClient userFeignClient;

    @Resource
    private CompetitionRankEventProducer competitionRankEventProducer;

    /**
     * 竞赛题目提交：参考题库提交接口，竞赛侧校验后转发题目服务统一处理（保存记录、计数、发送判题消息），
     * 提交频率限流与题库提交共用同一 Redis key（submit:rate:{userId}），两个入口额度共享
     *
     * @param request 提交请求（含竞赛 id、题目 id、代码、语言）
     */
    @PostMapping("/do")
    public BaseResponse<Long> doCompetitionSubmit(@RequestBody QuestionSubmitAddRequest request) {
        if (request == null || request.getCompetitionId() == null || request.getQuestionId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("doCompetitionSubmit request, competitionId = {}, questionId = {}",
                request.getCompetitionId(), request.getQuestionId());
        // 登录才能提交
        Long userId = GatewayHeaderUtil.getUserId();
        ThrowUtils.throwIf(userId == null || userId <= 0, ErrorCode.NOT_LOGIN_ERROR);
        Long competitionId = request.getCompetitionId();
        // 竞赛必须存在
        Competition competition = competitionService.getById(competitionId);
        ThrowUtils.throwIf(competition == null, ErrorCode.NOT_FOUND_ERROR, "竞赛不存在");
        // 比赛结束后仅当竞赛允许赛后提交（allowSubmitAfterEnd = 1）时才能提交
        Date endTime = competition.getEndTime();
        ThrowUtils.throwIf(endTime != null && !endTime.after(new Date())
                        && !Integer.valueOf(1).equals(competition.getAllowSubmitAfterEnd()),
                ErrorCode.OPERATION_ERROR, "竞赛已结束，不允许提交");
        // 题目必须属于该竞赛
        CompetitionQuestion relation = competitionQuestionService
                .getByCompetitionIdAndQuestionId(competitionId, request.getQuestionId());
        ThrowUtils.throwIf(relation == null, ErrorCode.PARAMS_ERROR, "题目不在该竞赛中");
        // 转发题目服务统一处理：语言/题目校验、限流、保存提交记录、提交数 +1、发送判题消息
        long questionSubmitId = questionFeignClient.doQuestionSubmit(request, userId);
        // 提交成功后异步刷新榜单缓存（发 MQ 事件由消费者按用户重算，如实时榜出现该用户/提交次数变化），
        // 不阻塞提交响应；缓存未就绪时消费者跳过（查询时全量重建会包含本次提交）
        log.info("doCompetitionSubmit sendSubmitEvent, competitionId = {}, userId = {}, questionSubmitId = {}",
                competitionId, userId, questionSubmitId);
        competitionRankEventProducer.sendSubmitEvent(competitionId, userId, questionSubmitId);
        return ResultUtils.success(questionSubmitId);
    }

    /**
     * 分页查询竞赛的提交记录，搜索条件：题号、语言、测评状态、用户昵称、是否只看自己的提交
     *
     * @param request 查询请求
     */
    @PostMapping("/page")
    public BaseResponse<Page<CompetitionSubmitVO>> listCompetitionSubmits(@RequestBody CompetitionSubmitQueryRequest request) {
        if (request == null || request.getCompetitionId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("listCompetitionSubmits request: {}", request);
        Long competitionId = request.getCompetitionId();
        long current = request.getCurrent();
        long pageSize = request.getPageSize();
        Long questionId = request.getQuestionId();

        // 1）是否只看自己的提交：解析当前登录用户
        Long loginUserId = GatewayHeaderUtil.getUserId();
        boolean isAdmin = UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole());
        Long queryUserId = null;
        if (Boolean.TRUE.equals(request.getOnlyMine())) {
            ThrowUtils.throwIf(loginUserId == null || loginUserId <= 0, ErrorCode.NOT_LOGIN_ERROR);
            queryUserId = loginUserId;
        }

        // 3）用户昵称 → 用户 id 列表
        List<Long> userIds = null;
        if (StringUtils.isNotBlank(request.getUserName())) {
            List<User> users = userFeignClient.listByUserName(request.getUserName());
            if (CollectionUtils.isEmpty(users)) {
                return ResultUtils.success(new Page<>(current, pageSize, 0));
            }
            userIds = users.stream().map(User::getId).collect(Collectors.toList());
        }
        // 只看自己的提交：过滤为当前登录用户
        if (queryUserId != null) {
            if (userIds != null && !userIds.contains(queryUserId)) {
                return ResultUtils.success(new Page<>(current, pageSize, 0));
            }
            userIds = Collections.singletonList(queryUserId);
        }

        // 4）调用题目服务分页查询提交记录
        CompetitionSubmitInnerQueryRequest innerRequest = new CompetitionSubmitInnerQueryRequest();
        innerRequest.setCompetitionId(competitionId);
        innerRequest.setQuestionId(questionId);
        if (request.getLanguageId() != null) {
            innerRequest.setLanguage(QuestionSubmitLanguageEnum.getEnumByValue(request.getLanguageId()).getLanguageTitle());
        }
        innerRequest.setStatus(request.getStatus());
        innerRequest.setUserIds(userIds);
        innerRequest.setCurrent(current);
        innerRequest.setPageSize(pageSize);
        innerRequest.setSortField(request.getSortField());
        innerRequest.setSortOrder(request.getSortOrder());
        InnerQuestionSubmitPageVO innerPage = questionFeignClient.listCompetitionSubmits(innerRequest);
        List<QuestionSubmit> submitList = innerPage.getRecords();
        if (CollectionUtils.isEmpty(submitList)) {
            return ResultUtils.success(new Page<>(current, pageSize, 0));
        }

        // 5）竞赛封榜时间：封榜时间之后提交的测评结果对外统一显示为未知
        Competition competition = competitionService.getById(competitionId);
        Date freezeTime = competition != null ? competition.getFreezeTime() : null;

        // 6）组装 VO：题号、题目标题、用户信息
        Map<Long, Integer> questionIdOrderMap = competitionQuestionService.listByCompetitionId(competitionId).stream()
                .collect(Collectors.toMap(CompetitionQuestion::getQuestionId, CompetitionQuestion::getQuestionOrder, (o1, o2) -> o1));
        Set<Long> questionIdSet = submitList.stream().map(QuestionSubmit::getQuestionId).collect(Collectors.toSet());
        Map<Long, String> questionTitleMap = questionFeignClient.listQuestionSimpleByIds(new ArrayList<>(questionIdSet)).stream()
                .collect(Collectors.toMap(QuestionSimpleVO::getId, QuestionSimpleVO::getTitle, (t1, t2) -> t1));
        Map<Long, User> userMap = new HashMap<>();
        Set<Long> userIdSet = submitList.stream().map(QuestionSubmit::getUserId).collect(Collectors.toSet());
        if (CollectionUtils.isNotEmpty(userIdSet)) {
            userMap = userFeignClient.listByIds(userIdSet).stream()
                    .collect(Collectors.toMap(User::getId, user -> user, (u1, u2) -> u1));
        }

        Map<Long, User> finalUserMap = userMap;
        List<CompetitionSubmitVO> submitVOList = submitList.stream().map(submit -> {
            CompetitionSubmitVO submitVO = new CompetitionSubmitVO();
            submitVO.setId(submit.getId());
            submitVO.setQuestionId(submit.getQuestionId());
            submitVO.setCustomId(competitionQuestionService.convertToQuestionNo(questionIdOrderMap.get(submit.getQuestionId())));
            submitVO.setQuestionTitle(questionTitleMap.get(submit.getQuestionId()));
            submitVO.setLanguage(submit.getLanguage());
            // 封榜状态开启且封榜时间之后的提交隐藏真实测评结果，统一显示为未知；
            // 自己的提交与管理员的查看始终正常显示真实结果
            boolean isOwnSubmit = loginUserId != null && loginUserId > 0 && loginUserId.equals(submit.getUserId());
            boolean frozen = competition != null && Integer.valueOf(1).equals(competition.getIsFrozen());
            boolean frozenSubmit = frozen && freezeTime != null && submit.getCreateTime() != null
                    && submit.getCreateTime().after(freezeTime);
            submitVO.setJudgeInfo(JSONUtil.toBean(submit.getJudgeInfo(), JudgeInfo.class));
            if (frozenSubmit && !isOwnSubmit && !isAdmin) {
                submitVO.setStatus(JudgeInfoMessageEnum.UNKNOWN.getValue());
//                submitVO.setJudgeInfo(null);
            } else {
                submitVO.setStatus(submit.getStatus());
            }
            submitVO.setCodeSize(submit.getCodeSize());
            submitVO.setUserId(submit.getUserId());
            // 列表不返回代码，代码仅能通过提交详情接口查看
            submitVO.setUserVO(userFeignClient.getUserVO(finalUserMap.get(submit.getUserId())));
            submitVO.setCreateTime(submit.getCreateTime());
            return submitVO;
        }).collect(Collectors.toList());

        Page<CompetitionSubmitVO> resultPage = new Page<>(current, pageSize, innerPage.getTotal());
        resultPage.setRecords(submitVOList);
        return ResultUtils.success(resultPage);
    }

    /**
     * 获取竞赛提交详情（含代码）：
     * 管理员可查看所有人的代码，其他人仅可查看自己提交的代码
     *
     * @param submitId 提交记录 id
     */
    @GetMapping("/{submitId}/detail")
    public BaseResponse<CompetitionSubmitVO> getCompetitionSubmitDetail(@PathVariable("submitId") long submitId) {
        ThrowUtils.throwIf(submitId <= 0, ErrorCode.PARAMS_ERROR);
        QuestionSubmit submit = questionFeignClient.getQuestionSubmitById(submitId);
        ThrowUtils.throwIf(submit == null || submit.getCompetitionId() == null, ErrorCode.NOT_FOUND_ERROR, "提交记录不存在");
        Long loginUserId = GatewayHeaderUtil.getUserId();
        ThrowUtils.throwIf(loginUserId == null || loginUserId <= 0, ErrorCode.NOT_LOGIN_ERROR);
        boolean isAdmin = UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole());
        boolean isOwnSubmit = loginUserId.equals(submit.getUserId());
        // 只有管理员可以看别人的代码，其他人只能看自己的：无权限时接口正常返回，仅不返回代码
        boolean canViewCode = isAdmin || isOwnSubmit;

        // 竞赛封榜时间：未揭榜时，封榜时间之后的提交对外统一显示为未知（自己的提交正常显示）
        Long competitionId = submit.getCompetitionId();
        Competition competition = competitionService.getById(competitionId);
        Date freezeTime = competition != null ? competition.getFreezeTime() : null;

        // 组装 VO：题号、题目标题、用户信息
        CompetitionSubmitVO submitVO = new CompetitionSubmitVO();
        submitVO.setId(submit.getId());
        submitVO.setQuestionId(submit.getQuestionId());
        List<CompetitionQuestion> relationList = competitionQuestionService.listByCompetitionId(competitionId);
        for (CompetitionQuestion relation : relationList) {
            if (relation.getQuestionId().equals(submit.getQuestionId())) {
                submitVO.setCustomId(competitionQuestionService.convertToQuestionNo(relation.getQuestionOrder()));
                break;
            }
        }
        List<QuestionSimpleVO> questionSimpleVOList = questionFeignClient.listQuestionSimpleByIds(
                Collections.singletonList(submit.getQuestionId()));
        if (CollectionUtils.isNotEmpty(questionSimpleVOList)) {
            submitVO.setQuestionTitle(questionSimpleVOList.get(0).getTitle());
        }
        submitVO.setLanguage(submit.getLanguage());
        // 管理员可看所有人代码，其他人只能看自己的代码，无权限时不返回代码
        submitVO.setCode(canViewCode ? submit.getCode() : null);
        submitVO.setJudgeInfo(JSONUtil.toBean(submit.getJudgeInfo(), JudgeInfo.class));
        // 封榜状态开启且封榜时间之后的提交隐藏真实测评结果，统一显示为未知；
        // 自己的提交与管理员的查看始终正常显示真实结果与代码
        boolean frozen = competition != null && Integer.valueOf(1).equals(competition.getIsFrozen());
        boolean frozenSubmit = frozen && freezeTime != null && submit.getCreateTime() != null
                && submit.getCreateTime().after(freezeTime);
        if (frozenSubmit && !canViewCode) {
            submitVO.setStatus(JudgeInfoMessageEnum.UNKNOWN.getValue());
//            submitVO.setJudgeInfo(null);
            submitVO.setCaseResults(null);
            submitVO.setCode(null);
        } else {
            submitVO.setStatus(submit.getStatus());
//            submitVO.setJudgeInfo(JSONUtil.toBean(submit.getJudgeInfo(), JudgeInfo.class));
            // 逐用例执行结果
            if (StringUtils.isNotBlank(submit.getCaseResults())) {
                submitVO.setCaseResults(JSONUtil.toList(submit.getCaseResults(), JudgeCaseResult.class));
            }
        }
        submitVO.setCodeSize(submit.getCodeSize());
        submitVO.setUserId(submit.getUserId());
        // 管理员或本人可查看代码
        submitVO.setUserVO(userFeignClient.getUserVO(userFeignClient.getById(submit.getUserId())));
        submitVO.setCreateTime(submit.getCreateTime());
        return ResultUtils.success(submitVO);
    }
}
