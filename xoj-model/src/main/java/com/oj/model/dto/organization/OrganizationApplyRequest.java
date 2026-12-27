package com.oj.model.dto.organization;

import lombok.Data;

import java.io.Serializable;

/**
 * 发起/撤销加入组织申请请求
 */
@Data
public class OrganizationApplyRequest implements Serializable {

    /**
     * 组织 id
     */
    private Long organizationId;

    private static final long serialVersionUID = 1L;
}
