package com.oj.xojcompetitionservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oj.model.entity.CompetitionQuestion;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

public interface CompetitionQuestionMapper extends BaseMapper<CompetitionQuestion> {

    /**
     * 通过数 +1 并 CAS 更新首杀（提交时间更早才替换）
     */
    @Update("UPDATE competition_question SET acceptedNum = acceptedNum + 1, "
            + "firstAcceptedUserId = CASE WHEN firstAcceptedTime IS NULL OR firstAcceptedTime > #{acceptTime} THEN #{userId} ELSE firstAcceptedUserId END, "
            + "firstAcceptedTime = CASE WHEN firstAcceptedTime IS NULL OR firstAcceptedTime > #{acceptTime} THEN #{acceptTime} ELSE firstAcceptedTime END "
            + "WHERE competitionId = #{competitionId} AND questionId = #{questionId}")
    int updateAcceptNum(@Param("competitionId") long competitionId, @Param("questionId") long questionId,
                        @Param("userId") long userId, @Param("acceptTime") Date acceptTime);
}
