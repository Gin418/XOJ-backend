package com.oj.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 组织
 *
 * @TableName organization
 */
@TableName(value = "organization")
@Data
public class Organization implements Serializable {

    @TableId(type = IdType.AUTO)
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

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 是否删除
     */
    private Integer isDelete;

    private static final long serialVersionUID = 1L;
}
