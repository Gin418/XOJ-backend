package com.oj.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 组织成员视图（含成员角色与脱敏用户信息）
 */
@Data
public class OrganizationMemberVO implements Serializable {

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 是否已加入组织
     */
    private Boolean joined;

    /**
     * 角色：owner 所有者、admin 管理员、member 普通成员（未加入时为 null）
     */
    private String role;

    /**
     * 加入时间（未加入时为 null）
     */
    private Date joinTime;

    /**
     * 用户信息（脱敏）
     */
    private UserVO userVO;

    private static final long serialVersionUID = 1L;
}
