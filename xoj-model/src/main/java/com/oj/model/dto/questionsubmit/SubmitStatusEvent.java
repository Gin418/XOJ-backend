package com.oj.model.dto.questionsubmit;

import lombok.Data;

import java.io.Serializable;

/**
 * 提交状态变更事件：judge-service 在判题状态变化时广播，
 * user-service 消费后通过 SSE 推送给提交者
 */
@Data
public class SubmitStatusEvent implements Serializable {

    /**
     * 提交 id
     */
    private Long submitId;

    /**
     * 提交用户 id（SSE 推送目标）
     */
    private Long userId;

    /**
     * 最新状态（JudgeInfoMessageEnum 值，如 Compiling / Judging / Accepted / Internal_Error）
     */
    private String status;

    private static final long serialVersionUID = 1L;
}
