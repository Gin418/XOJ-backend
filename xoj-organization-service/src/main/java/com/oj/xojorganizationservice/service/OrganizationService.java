package com.oj.xojorganizationservice.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.IService;
import com.oj.model.dto.organization.OrganizationQueryRequest;
import com.oj.model.entity.Organization;
import com.oj.model.vo.OrganizationVO;

import java.util.List;

public interface OrganizationService extends IService<Organization> {

    QueryWrapper<Organization> queryWrapper(OrganizationQueryRequest organizationQueryRequest);

    /**
     * 查询组织列表（含组织人数与当前用户是否加入）
     *
     * @param organizationQueryRequest 查询请求
     * @return 组织 VO 列表
     */
    List<OrganizationVO> listOrganization(OrganizationQueryRequest organizationQueryRequest);

    /**
     * 查询组织详情（含组织人数、创建时间、所有者信息）
     *
     * @param organizationId 组织 id
     * @return 组织详情 VO
     */
    OrganizationVO getOrganizationDetail(Long organizationId);

    /**
     * 新增组织
     *
     * @param organization 组织实体
     * @return 组织 id
     */
    Long addOrganization(Organization organization);

    /**
     * 修改组织（仅管理员或组织创建者可修改）
     *
     * @param organization 组织实体
     * @return 是否成功
     */
    Boolean updateOrganization(Organization organization);

    /**
     * 删除组织及其成员关系（仅管理员或组织创建者可删除）
     *
     * @param organizationId 组织 id
     * @return 是否成功
     */
    Boolean deleteOrganization(Long organizationId);
}
