package com.oj.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 组织加入申请
 *
 * @TableName organization_apply
 */
@TableName(value = "organization_apply")
@Data
public class OrganizationApply implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 组织 id
     */
    private Long organizationId;

    /**
     * 申请用户 id
     */
    private Long userId;

    /**
     * 申请状态：pending 待审核、approved 已同意、rejected 已拒绝
     */
    private String status;

    /**
     * 申请时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1L;
}
