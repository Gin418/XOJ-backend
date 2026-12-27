package com.oj.xojcompetitionservice.controller;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oj.xojcompetitionservice.service.CompetitionService;
import com.oj.xojcompetitionservice.service.UserCompetitionService;
import com.oj.xojcompetitionservice.service.CompetitionQuestionService;
import com.oj.common.common.BaseResponse;
import com.oj.common.common.ErrorCode;
import com.oj.common.common.ResultUtils;
import com.oj.common.constant.UserConstant;
import com.oj.common.exception.BusinessException;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.model.dto.competition.CompetitionAddRequest;
import com.oj.model.dto.competition.CompetitionJoinRequest;
import com.oj.model.dto.competition.CompetitionQueryRequest;
import com.oj.model.dto.competition.CompetitionRankQueryRequest;
import com.oj.model.dto.competition.CompetitionSwitchUpdateRequest;
import com.oj.model.dto.competition.CompetitionUpdateRequest;
import com.oj.model.entity.Competition;
import com.oj.model.entity.CompetitionQuestion;
import com.oj.model.entity.Question;
import com.oj.model.enums.QuestionStatusEnum;
import com.oj.model.enums.RuleTypeEnum;
import com.oj.model.vo.CompetitionDetailVO;
import com.oj.model.vo.CompetitionPageVO;
import com.oj.model.vo.CompetitionParticipatedVO;
import com.oj.model.vo.CompetitionQuestionDetailVO;
import com.oj.model.vo.CompetitionQuestionSimpleVO;
import com.oj.model.vo.CompetitionQuestionVO;
import com.oj.model.vo.CompetitionRankItemVO;
import com.oj.model.vo.CompetitionRankQuestionInfoVO;
import com.oj.model.vo.CompetitionVO;
import com.oj.model.vo.CompetitionWeekStatsVO;
import com.oj.model.vo.QuestionVO;
import com.oj.model.vo.UserVO;
import com.oj.xojserviceclient.service.OrganizationFeignClient;
import com.oj.xojserviceclient.service.QuestionFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/")
@Slf4j
public class CompetitionController {

    @Resource
    private CompetitionService competitionService;

    @Resource
    private UserCompetitionService userCompetitionService;

    @Resource
    private CompetitionQuestionService competitionQuestionService;

    @Resource
    private QuestionFeignClient questionFeignClient;

    @Resource
    private OrganizationFeignClient organizationFeignClient;

    /**
     * 参加竞赛
     *
     * @param competitionJoinRequest
     * @return
     */
    @PostMapping("/join")
    public BaseResponse<Long> joinCompetition(@RequestBody CompetitionJoinRequest competitionJoinRequest) {
        if (competitionJoinRequest == null || competitionJoinRequest.getCompetitionId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("joinCompetition request: {}", competitionJoinRequest);
        Long id = userCompetitionService.joinCompetition(competitionJoinRequest.getCompetitionId(), userId);
        return ResultUtils.success(id);
    }

    /**
     * 查询当前用户是否已参加竞赛
     *
     * @param competitionId 竞赛 id
     */
    @GetMapping("/join/status/{competitionId}")
    public BaseResponse<Boolean> getJoinStatus(@PathVariable Long competitionId) {
        if (competitionId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("getJoinStatus request, competitionId = {}", competitionId);
        return ResultUtils.success(userCompetitionService.hasJoined(competitionId, userId));
    }

    /**
     * 查询本周竞赛统计（总数、未开始、进行中）
     */
    @GetMapping("/week/stats")
    public BaseResponse<CompetitionWeekStatsVO> getWeekStats() {
        log.info("getWeekStats request");
        return ResultUtils.success(competitionService.getWeekStats());
    }

    /**
     * 查询用户参加的个人竞赛列表（按参加时间倒序），含参加人数，可选附带正式榜排名
     *
     * @param userId   用户 id
     * @param limit    返回条数上限（不传默认 10）
     * @param withRank 是否附带用户在正式榜单中的排名（默认 false）
     */
    @GetMapping("/participated/{userId}")
    public BaseResponse<List<CompetitionParticipatedVO>> listParticipatedCompetitions(
            @PathVariable Long userId,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Boolean withRank) {
        ThrowUtils.throwIf(userId == null || userId <= 0, ErrorCode.PARAMS_ERROR);
        log.info("listParticipatedCompetitions request, userId = {}, limit = {}, withRank = {}", userId, limit, withRank);
        return ResultUtils.success(userCompetitionService.listParticipatedCompetitions(
                userId, limit, Boolean.TRUE.equals(withRank)));
    }

    @PostMapping("/add")
    public BaseResponse<Long> addCompetition(@RequestBody CompetitionAddRequest competitionAddRequest) {
        if (competitionAddRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        // 基本参数校验
        ThrowUtils.throwIf(StringUtils.isBlank(competitionAddRequest.getCompetitionTitle()),
                ErrorCode.PARAMS_ERROR, "竞赛标题不能为空");
        ThrowUtils.throwIf(competitionAddRequest.getStartTime() == null,
                ErrorCode.PARAMS_ERROR, "开始时间不能为空");
        ThrowUtils.throwIf(competitionAddRequest.getEndTime() == null,
                ErrorCode.PARAMS_ERROR, "结束时间不能为空");
        // 规则类型不传默认 ACM 赛制，传入时校验合法性
        String ruleType = StringUtils.isBlank(competitionAddRequest.getRuleType())
                ? RuleTypeEnum.ACM.getValue() : competitionAddRequest.getRuleType();
        ThrowUtils.throwIf(RuleTypeEnum.getEnumByValue(ruleType) == null, ErrorCode.PARAMS_ERROR, "规则类型不合法");
        competitionAddRequest.setRuleType(ruleType);
        Long userId = GatewayHeaderUtil.getUserId();
        // 创建组织内竞赛需校验用户拥有该组织管理权限（平台管理员豁免）
        Long organizationId = competitionAddRequest.getOrganizationId();
        if (organizationId != null) {
            if (!UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())
                    && !organizationFeignClient.hasAdminPermission(organizationId, userId)) {
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "无该组织的管理权限");
            }
        }
        log.info("addCompetition request: {}", competitionAddRequest);
        Competition competition = new Competition();
        BeanUtil.copyProperties(competitionAddRequest, competition);
        competition.setIsRevealed(0);
        competition.setAllowSubmitAfterEnd(0);
        competition.setUserId(userId);
        Long id = competitionService.addCompetition(competition, competitionAddRequest.getQuestionIds());
        return ResultUtils.success(id);
    }

    @PostMapping("/update")
    public BaseResponse<Boolean> updateCompetition(@RequestBody CompetitionUpdateRequest updateRequest) {
        if (updateRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        // 基本参数校验
        ThrowUtils.throwIf(StringUtils.isBlank(updateRequest.getCompetitionTitle()),
                ErrorCode.PARAMS_ERROR, "竞赛标题不能为空");
        ThrowUtils.throwIf(updateRequest.getStartTime() == null,
                ErrorCode.PARAMS_ERROR, "开始时间不能为空");
        ThrowUtils.throwIf(updateRequest.getEndTime() == null,
                ErrorCode.PARAMS_ERROR, "结束时间不能为空");
        // 规则类型传入时校验合法性（不传则不修改，保持原值）
        ThrowUtils.throwIf(StringUtils.isNotBlank(updateRequest.getRuleType())
                        && RuleTypeEnum.getEnumByValue(updateRequest.getRuleType()) == null,
                ErrorCode.PARAMS_ERROR, "规则类型不合法");
        log.info("updateCompetition request: {}", updateRequest);
        Competition competition = new Competition();
        BeanUtil.copyProperties(updateRequest, competition);
        competition.setIsRevealed(0);
        competition.setAllowSubmitAfterEnd(0);
        boolean bool = competitionService.updateCompetition(competition, updateRequest.getQuestionIds());
        return ResultUtils.success(bool);
    }

    /**
     * 修改竞赛开关（是否允许赛后提交、是否揭榜、封榜状态）
     *
     * @param updateRequest 更新请求
     */
    @PostMapping("/update/switch")
    public BaseResponse<Boolean> updateCompetitionSwitch(@RequestBody CompetitionSwitchUpdateRequest updateRequest) {
        if (updateRequest == null || updateRequest.getId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("updateCompetitionSwitch request: {}", updateRequest);
        boolean bool = competitionService.updateCompetitionSwitch(updateRequest);
        return ResultUtils.success(bool);
    }

    @GetMapping("/delete/{id}")
    public BaseResponse<Boolean> deleteCompetition(@PathVariable Long id) {
        if (!UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        boolean bool = competitionService.deleteCompetition(id);
        return ResultUtils.success(bool);
    }

    @GetMapping("/{id}")
    public BaseResponse<CompetitionVO> getCompetition(@PathVariable Long id) {
        Competition competition = competitionService.getById(id);
        ThrowUtils.throwIf(competition == null, ErrorCode.NOT_FOUND_ERROR);
        // 组织竞赛仅该组织成员可访问（平台管理员豁免）
        if (competition.getOrganizationId() != null) {
            Long userId = GatewayHeaderUtil.getUserId();
            if (!UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())
                    && (userId == null || userId <= 0
                    || !organizationFeignClient.hasJoined(competition.getOrganizationId(), userId))) {
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "无法访问该竞赛");
            }
        }
        return ResultUtils.success(CompetitionVO.objToVo(competition));
    }

    /**
     * 获取竞赛详情（竞赛全部信息 + 关联题目 id 列表）
     *
     * @param id 竞赛 id
     */
    @GetMapping("/detail/{id}")
    public BaseResponse<CompetitionDetailVO> getCompetitionDetail(@PathVariable Long id) {
        if (id == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("getCompetitionDetail request, id = {}", id);
        return ResultUtils.success(competitionService.getCompetitionDetail(id));
    }

    /**
     * 根据竞赛 id 查询题目列表（按题号顺序 A、B、C……返回，含竞赛内统计）
     *
     * @param competitionId 竞赛 id
     */
    @GetMapping("/questions/{competitionId}")
    public BaseResponse<List<CompetitionQuestionVO>> listCompetitionQuestions(@PathVariable Long competitionId) {
        if (competitionId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("listCompetitionQuestions request, competitionId = {}", competitionId);
        List<CompetitionQuestion> relationList = competitionQuestionService.listByCompetitionId(competitionId);
        // 当前用户在竞赛中各题的提交情况（未提交 / 提交未通过 / 通过）
        List<Long> questionIds = relationList.stream()
                .map(CompetitionQuestion::getQuestionId)
                .collect(Collectors.toList());
        Map<Long, Integer> questionStatusMap = competitionService.getQuestionStatusMap(
                competitionId, GatewayHeaderUtil.getUserId(), questionIds);
        // 各题首杀用户信息
        Map<Long, UserVO> firstAcceptedUserVOMap = competitionService.getFirstAcceptedUserVOMap(relationList);
        List<CompetitionQuestionVO> questionVOList = relationList.stream().map(relation -> {
            CompetitionQuestionVO competitionQuestionVO = new CompetitionQuestionVO();
            BeanUtil.copyProperties(relation, competitionQuestionVO);
            competitionQuestionVO.setCustomId(competitionQuestionService.convertToQuestionNo(relation.getQuestionOrder()));
            Question question = questionFeignClient.getQuestionById(relation.getQuestionId());
            if (question != null) {
                competitionQuestionVO.setTitle(question.getTitle());
            }
            competitionQuestionVO.setQuestionStatus(questionStatusMap.getOrDefault(
                    relation.getQuestionId(), QuestionStatusEnum.NOT_SUBMITTED.getValue()));
            Long firstAcceptedUserId = relation.getFirstAcceptedUserId();
            if (firstAcceptedUserId != null) {
                competitionQuestionVO.setFirstAcceptedUserVO(firstAcceptedUserVOMap.get(firstAcceptedUserId));
            }
            return competitionQuestionVO;
        }).collect(Collectors.toList());
        return ResultUtils.success(questionVOList);
    }

    /**
     * 根据竞赛 id 查询题目精简列表（仅题号、题目标题、题目 id）
     *
     * @param competitionId 竞赛 id
     */
    @GetMapping("/simpleQuestions/{competitionId}")
    public BaseResponse<List<CompetitionQuestionSimpleVO>> listCompetitionSimpleQuestions(@PathVariable Long competitionId) {
        if (competitionId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("listCompetitionSimpleQuestions request, competitionId = {}", competitionId);
        List<CompetitionQuestion> relationList = competitionQuestionService.listByCompetitionId(competitionId);
        List<CompetitionQuestionSimpleVO> voList = relationList.stream().map(relation -> {
            CompetitionQuestionSimpleVO simpleVO = new CompetitionQuestionSimpleVO();
            simpleVO.setQuestionId(relation.getQuestionId());
            String customId = competitionQuestionService.convertToQuestionNo(relation.getQuestionOrder());
            Question question = questionFeignClient.getQuestionById(relation.getQuestionId());
            if (question != null) {
                simpleVO.setLabel(customId + " " + question.getTitle());
            }
            return simpleVO;
        }).collect(Collectors.toList());
        return ResultUtils.success(voList);
    }

    /**
     * 通过竞赛 id 和题号（customId，如 A、B、C）查询题目详情
     *
     * @param competitionId 竞赛 id
     * @param customId      题号（A、B、C……Z、AA、AB……或数字）
     */
    @GetMapping("/questions/{competitionId}/{customId}")
    public BaseResponse<CompetitionQuestionDetailVO> getCompetitionQuestionDetail(@PathVariable Long competitionId,
                                                                                  @PathVariable String customId) {
        if (competitionId == null || StringUtils.isBlank(customId)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("getCompetitionQuestionDetail request, competitionId = {}, customId = {}", competitionId, customId);
        Integer questionOrder = competitionQuestionService.convertToQuestionOrder(customId);
        ThrowUtils.throwIf(questionOrder == null, ErrorCode.PARAMS_ERROR, "题号格式错误");
        CompetitionQuestion relation = competitionQuestionService.getByCompetitionIdAndOrder(competitionId, questionOrder);
        ThrowUtils.throwIf(relation == null, ErrorCode.NOT_FOUND_ERROR, "题目不存在");
        Question question = questionFeignClient.getQuestionById(relation.getQuestionId());
        ThrowUtils.throwIf(question == null, ErrorCode.NOT_FOUND_ERROR, "题目不存在");
        // 组装详情
        CompetitionQuestionDetailVO detailVO = new CompetitionQuestionDetailVO();
        BeanUtil.copyProperties(relation, detailVO);
        detailVO.setCustomId(competitionQuestionService.convertToQuestionNo(relation.getQuestionOrder()));
        QuestionVO questionVO = QuestionVO.objToVo(question);
        detailVO.setQuestionVO(questionVO);
        return ResultUtils.success(detailVO);
    }

    /**
     * 根据竞赛 id 查询排名页题目统计（题目 id、题号、标题、提交数、通过数）
     *
     * @param competitionId 竞赛 id
     */
    @GetMapping("/rank/questions/{competitionId}")
    public BaseResponse<List<CompetitionRankQuestionInfoVO>> getRankQuestionInfoList(@PathVariable Long competitionId) {
        if (competitionId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("getRankQuestionInfoList request, competitionId = {}", competitionId);
        return ResultUtils.success(competitionService.getRankQuestionInfoList(competitionId));
    }

    /**
     * 根据竞赛 id 分页查询排名（通过数、罚时、每题情况、用户信息）
     *
     * @param competitionId 竞赛 id
     */
    @PostMapping("/rank/{competitionId}")
    public BaseResponse<Page<CompetitionRankItemVO>> getCompetitionRank(@PathVariable Long competitionId,
                                                                        @RequestBody CompetitionRankQueryRequest rankQueryRequest) {
        if (competitionId == null || rankQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        boolean realTime = Boolean.TRUE.equals(rankQueryRequest.getRealTime());
        log.info("getCompetitionRank request, competitionId = {}, current = {}, pageSize = {}, realTime = {}",
                competitionId, rankQueryRequest.getCurrent(), rankQueryRequest.getPageSize(), realTime);
        return ResultUtils.success(competitionService.getRankPage(
                competitionId, rankQueryRequest.getCurrent(), rankQueryRequest.getPageSize(), realTime));
    }

    @PostMapping("/page")
    public BaseResponse<Page<CompetitionPageVO>> listCompetition(@RequestBody CompetitionQueryRequest competitionQueryRequest) {
        if (competitionQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("listCompetition request: {}", competitionQueryRequest);
        return ResultUtils.success(competitionService.getCompetitionPage(competitionQueryRequest));
    }
}
