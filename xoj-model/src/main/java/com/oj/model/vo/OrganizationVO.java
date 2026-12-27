package com.oj.model.vo;

import com.oj.model.entity.Organization;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.util.Date;

@Data
public class OrganizationVO {

    /**
     * 组织 id
     */
    private Long organizationId;

    /**
     * 组织名称
     */
    private String organizationName;

    private String description;

    private String avatar;

    /**
     * 所有者用户 id（来自用户组织关联表 role=owner）
     */
    private Long userId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 组织人数
     */
    private Long memberCount;

    /**
     * 当前用户是否已加入该组织（列表查询场景返回）
     */
    private Boolean joined;

    /**
     * 所有者信息（脱敏）
     */
    private UserVO userVO;

    public static Organization voToObj(OrganizationVO organizationVO) {
        if (organizationVO == null) {
            return null;
        }
        Organization organization = new Organization();
        BeanUtils.copyProperties(organizationVO, organization);

        return organization;
    }

    public static OrganizationVO objToVo(Organization organization) {
        if (organization == null) {
            return null;
        }
        OrganizationVO organizationVO = new OrganizationVO();
        BeanUtils.copyProperties(organization, organizationVO);

        return organizationVO;
    }
}
