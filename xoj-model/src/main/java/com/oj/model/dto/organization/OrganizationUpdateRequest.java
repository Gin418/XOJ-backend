package com.oj.model.dto.organization;

import lombok.Data;

@Data
public class OrganizationUpdateRequest {

    /**
     * 组织 id
     */
    private Long organizationId;

    /**
     * 组织名称
     */
    private String organizationName;

    /**
     * 组织简介
     */
    private String description;

    /**
     * 组织头像
     */
    private String avatar;
}
