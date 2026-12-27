package com.oj.model.dto.organization;

import com.oj.common.common.PageRequest;
import lombok.Data;

@Data
public class OrganizationQueryRequest extends PageRequest {

    /**
     * 组织名称
     */
    private String organizationName;
}
