package com.oj.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 题目提交
 * @TableName question_submit
 */
@TableName(value ="question_submit")
@Data
public class QuestionSubmit implements Serializable {
    /**
     * id
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 编程语言
     */
    private String language;

    /**
     * 用户代码
     */
    private String code;

    /**
     * 判题信息（json 对象）
     */
    private String judgeInfo;

    /**
     * 逐用例执行结果（json 数组，元素结构 JudgeCaseResult：testCaseName/time/memory/status/orderNo）
     */
    private String caseResults;

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 竞赛 id（null 表示题库提交）
     */
    private Long competitionId;

    /**
     * 判题状态（判题结果由该字段承载，取值 JudgeInfoMessageEnum）
     */
    private String status;

    /**
     * 创建用户 id
     */
    private Long userId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 代码文件大小（字节）
     */
    private Long codeSize;

    /**
     * 是否删除
     */
    @TableLogic
    private Integer isDelete;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}