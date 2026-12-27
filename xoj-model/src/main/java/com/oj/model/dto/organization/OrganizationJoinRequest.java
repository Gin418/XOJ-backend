package com.oj.model.dto.organization;

import lombok.Data;

import java.io.Serializable;

/**
 * 加入/退出组织请求
 */
@Data
public class OrganizationJoinRequest implements Serializable {

    /**
     * 组织 id
     */
    private Long organizationId;

    private static final long serialVersionUID = 1L;
}
