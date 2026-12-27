package com.oj.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 组织加入申请视图（含申请人脱敏信息与组织名称）
 */
@Data
public class OrganizationApplyVO implements Serializable {

    /**
     * 申请记录 id
     */
    private Long id;

    /**
     * 组织 id
     */
    private Long organizationId;

    /**
     * 组织名称
     */
    private String organizationName;

    /**
     * 申请状态：pending 待审核、approved 已同意、rejected 已拒绝
     */
    private String status;

    /**
     * 申请时间
     */
    private Date createTime;

    /**
     * 申请人信息（脱敏）
     */
    private UserVO userVO;

    private static final long serialVersionUID = 1L;
}
