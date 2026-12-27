package com.oj.xojquestionservice.service;


import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.oj.model.dto.questionsubmit.QuestionSubmitAddRequest;
import com.oj.model.dto.questionsubmit.QuestionSubmitQueryRequest;
import com.oj.model.entity.Question;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.vo.DailyQuestionRankItemVO;
import com.oj.model.vo.DailySubmitStatsVO;
import com.oj.model.vo.MySubmitStatsVO;
import com.oj.model.vo.QuestionSubmitCountVo;
import com.oj.model.vo.QuestionSubmitVO;

import java.util.List;
import java.util.Map;

/**
* @author Gin
* @description 针对表【question_submit(题目提交)】的数据库操作Service
* @createDate 2023-08-07 20:58:53
*/
public interface QuestionSubmitService extends IService<QuestionSubmit> {
    
    /**
     * 题目提交
     *
     * @param questionSubmitAddRequest 题目提交信息
     * @param userId
     * @return
     */
    long doQuestionSubmit(QuestionSubmitAddRequest questionSubmitAddRequest, Long userId);

    /**
     * 重新判题（仅管理员，支持批量）：将提交状态恢复为等待判题后重新发送判题消息，
     * 判题服务重新执行完整判题流程并覆盖旧的判题结果；存在失败项时抛异常并携带失败明细
     *
     * @param questionSubmitIds 提交记录 id 列表
     */
    void rejudgeQuestionSubmit(List<Long> questionSubmitIds);

    /**
     * 获取查询条件
     *
     * @param questionSubmitQueryRequest
     * @return
     */
    QueryWrapper<QuestionSubmit> getQueryWrapper(QuestionSubmitQueryRequest questionSubmitQueryRequest);

    /**
     * 用 Redis 中的判题过程状态覆盖提交记录状态（判题进行中时数据库仍为等待判题，中间状态仅存 Redis）
     *
     * @param questionSubmit 数据库中的提交记录
     * @return 覆盖后的提交记录（无过程状态缓存时原样返回）
     */
    QuestionSubmit fillJudgeStatusFromRedis(QuestionSubmit questionSubmit);

    /**
     * 批量用 Redis 中的判题过程状态覆盖提交记录状态
     *
     * @param questionSubmitList 数据库中的提交记录列表
     */
    void fillJudgeStatusFromRedis(List<QuestionSubmit> questionSubmitList);

    /**
     * 获取题目封装
     *
     * @param questionSubmit
     * @param loginUser
     * @return
     */
    QuestionSubmitVO getQuestionSubmitVO(QuestionSubmit questionSubmit);

    /**
     * 获取题目提交详情（含用户代码、判题信息与逐用例执行结果）；
     * 仅本人、管理员或已通过该题目的用户可查看（代码参考），其余抛无权限异常
     *
     * @param questionSubmitId 提交记录 id
     * @return 完整提交详情（含 code、judgeInfo、caseResults、题目与用户信息）
     */
    QuestionSubmitVO getQuestionSubmitDetail(long questionSubmitId);

    /**
     * 分页获取题目封装
     *
     * @param questionSubmitPage
     * @param loginUser
     * @return
     */
    Page<QuestionSubmitVO> getQuestionSubmitVOPage(Page<QuestionSubmit> questionSubmitPage, List<Question> questions);

    QuestionSubmitCountVo getQuestionSubmitCount(long id);

    QuestionSubmitCountVo getQuestionSubmitStats(long id);

    /**
     * 查询当前用户对指定题目的做题状态（QuestionStatusEnum 状态值）
     *
     * @param userId
     * @param questionIds
     * @return questionId -> 状态 value 的映射，未登录或无提交返回空 map
     */
    Map<Long, Integer> getQuestionStatusMap(Long userId, List<Long> questionIds);

    /**
     * 查询当前用户处于指定状态（通过 / 提交未通过 / 未提交）的题目 id 列表
     *
     * @param userId
     * @param questionStatus QuestionStatusEnum 状态值
     * @return 匹配的题目 id 列表；未登录时 PASSED/FAILED 返回空列表，NOT_SUBMITTED 返回全部题目
     */
    List<Long> getQuestionIdsByStatus(Long userId, Integer questionStatus);

    /**
     * 获取我的提交统计（今日提交数、本月提交数、连续提交天数、本月通过数）
     *
     * @param userId
     * @return
     */
    MySubmitStatsVO getMySubmitStats(long userId);

    /**
     * 获取最近 N 天的每日提交次数和 AC 次数（含今天，无提交的日期补 0）
     *
     * @param userId
     * @param days 统计天数（含今天）
     * @return 按日期升序的每日统计列表
     */
    List<DailySubmitStatsVO> getRecentDailySubmitStats(long userId, int days);

    /**
     * 获取每日一题解题榜（当天在每日一题上首次通过时间最早的前 N 名）
     *
     * @param limit 榜单人数
     * @return 按通过时间升序的榜单列表
     */
    List<DailyQuestionRankItemVO> getDailyQuestionRank(int limit);
}
