package com.oj.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 用户组织关系
 *
 * @TableName user_organization
 */
@TableName(value = "user_organization")
@Data
public class UserOrganization implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 组织 id
     */
    private Long organizationId;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 角色：owner 所有者、admin 管理员、member 普通成员
     */
    private String role;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1L;
}
