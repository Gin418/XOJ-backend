package com.oj.xojserviceclient.service;


import com.oj.model.dto.competition.CompetitionSubmitInnerQueryRequest;
import com.oj.model.dto.questionsubmit.QuestionSubmitAddRequest;
import com.oj.model.entity.Question;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.vo.InnerQuestionSubmitPageVO;
import com.oj.model.vo.QuestionSimpleVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
* @author Gin
* @description 针对表【question(题目)】的数据库操作Service
* @createDate 2023-08-07 20:58:00
*/
@FeignClient(name = "xoj-question-service", path = "/question/inner")
public interface QuestionFeignClient {

    @GetMapping("/get/id")
    Question getQuestionById(@RequestParam("questionId") long questionId);

    /**
     * 按题目 id 列表批量查询题目简信息（题目 id、题号、标题，按传入顺序返回）
     */
    @PostMapping("/question/simple/list")
    List<QuestionSimpleVO> listQuestionSimpleByIds(@RequestBody List<Long> questionIds);

    @GetMapping("/question_submit/get/id")
    QuestionSubmit getQuestionSubmitById(@RequestParam("questionId") long questionSubmitId);

    @PostMapping("/question_submit/update")
    boolean updateQuestionSubmitById(@RequestBody QuestionSubmit questionSubmit);

    @PostMapping("/question/update/submit_num")
    boolean updateQuestionSubmitNum(@RequestParam("questionId") long questionId);

    @PostMapping("/question/update/accept_num")
    boolean updateQuestionAcceptNum(@RequestParam("questionId") long questionId);

    @GetMapping("/downloadInOutFile")
    String downloadInOutFile(@RequestParam("rawUrl") String rawUrl, @RequestParam("questionId") Long questionId);

    /**
     * 分页查询竞赛提交记录
     */
    @PostMapping("/question_submit/competition/page")
    InnerQuestionSubmitPageVO listCompetitionSubmits(@RequestBody CompetitionSubmitInnerQueryRequest request);

    /**
     * 查询竞赛的全部提交记录（按提交时间升序）
     */
    @GetMapping("/question_submit/competition/list")
    List<QuestionSubmit> listCompetitionSubmitsAll(@RequestParam("competitionId") long competitionId);

    /**
     * 查询竞赛中指定用户列表的全部提交记录（按提交时间升序）
     */
    @PostMapping("/question_submit/competition/list/byUserIds")
    List<QuestionSubmit> listCompetitionSubmitsByUserIds(@RequestBody CompetitionSubmitInnerQueryRequest request);

    /**
     * 提交题目（内部调用）：保存提交记录、限流、计数、发送判题消息；
     * 限流与题库提交共用同一 Redis key，两个入口额度共享
     */
    @PostMapping("/question_submit/do")
    Long doQuestionSubmit(@RequestBody QuestionSubmitAddRequest request, @RequestParam("userId") long userId);

}
