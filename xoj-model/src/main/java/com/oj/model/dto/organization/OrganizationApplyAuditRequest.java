package com.oj.model.dto.organization;

import lombok.Data;

import java.io.Serializable;

/**
 * 审核加入组织申请请求
 */
@Data
public class OrganizationApplyAuditRequest implements Serializable {

    /**
     * 申请记录 id
     */
    private Long applyId;

    /**
     * 是否同意（true 同意、false 拒绝）
     */
    private Boolean approve;

    private static final long serialVersionUID = 1L;
}
