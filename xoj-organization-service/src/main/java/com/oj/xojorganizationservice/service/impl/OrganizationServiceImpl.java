package com.oj.xojorganizationservice.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oj.common.common.ErrorCode;
import com.oj.common.constant.UserConstant;
import com.oj.common.exception.BusinessException;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.model.dto.organization.OrganizationQueryRequest;
import com.oj.model.entity.Organization;
import com.oj.model.entity.User;
import com.oj.model.entity.UserOrganization;
import com.oj.model.vo.OrganizationVO;
import com.oj.xojorganizationservice.mapper.OrganizationMapper;
import com.oj.xojorganizationservice.service.OrganizationService;
import com.oj.xojorganizationservice.service.UserOrganizationService;
import com.oj.xojserviceclient.service.UserFeignClient;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OrganizationServiceImpl extends ServiceImpl<OrganizationMapper, Organization> implements OrganizationService {

    @Resource
    private UserOrganizationService userOrganizationService;

    @Resource
    private UserFeignClient userFeignClient;

    @Override
    public QueryWrapper<Organization> queryWrapper(OrganizationQueryRequest organizationQueryRequest) {
        QueryWrapper<Organization> queryWrapper = new QueryWrapper<>();
        if (organizationQueryRequest == null) {
            return queryWrapper;
        }
        String name = organizationQueryRequest.getOrganizationName();

        queryWrapper.like(StringUtils.isNotBlank(name), "organizationName", name);

        queryWrapper.eq("isDelete", false);
        // 按创建时间倒序
        queryWrapper.orderByAsc("createTime");
        return queryWrapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long addOrganization(Organization organization) {
        boolean save = this.save(organization);
        ThrowUtils.throwIf(!save, ErrorCode.OPERATION_ERROR);
        // 创建者自动加入组织并成为所有者，拥有组织管理权限
        userOrganizationService.saveOwner(organization.getOrganizationId(), GatewayHeaderUtil.getUserId());
        return organization.getOrganizationId();
    }

    @Override
    public List<OrganizationVO> listOrganization(OrganizationQueryRequest organizationQueryRequest) {
        List<Organization> organizationList = this.list(this.queryWrapper(organizationQueryRequest));
        if (CollectionUtils.isEmpty(organizationList)) {
            return Collections.emptyList();
        }
        List<Long> organizationIds = organizationList.stream()
                .map(Organization::getOrganizationId)
                .collect(Collectors.toList());
        // 一次批量查询全部成员关系，统计各组织人数并判断当前用户是否加入，避免 N+1
        QueryWrapper<UserOrganization> relationQueryWrapper = new QueryWrapper<>();
        relationQueryWrapper.in("organizationId", organizationIds);
        relationQueryWrapper.select("organizationId", "userId");
        List<UserOrganization> relationList = userOrganizationService.list(relationQueryWrapper);
        Map<Long, Long> memberCountMap = relationList.stream()
                .collect(Collectors.groupingBy(UserOrganization::getOrganizationId, Collectors.counting()));
        Long currentUserId = GatewayHeaderUtil.getUserId();
        Set<Long> joinedOrganizationIds = relationList.stream()
                .filter(relation -> currentUserId > 0 && currentUserId.equals(relation.getUserId()))
                .map(UserOrganization::getOrganizationId)
                .collect(Collectors.toSet());
        return organizationList.stream()
                .map(organization -> {
                    OrganizationVO organizationVO = OrganizationVO.objToVo(organization);
                    organizationVO.setMemberCount(memberCountMap.getOrDefault(organization.getOrganizationId(), 0L));
                    organizationVO.setJoined(joinedOrganizationIds.contains(organization.getOrganizationId()));
                    return organizationVO;
                })
                .collect(Collectors.toList());
    }

    @Override
    public OrganizationVO getOrganizationDetail(Long organizationId) {
        Organization organization = this.getById(organizationId);
        ThrowUtils.throwIf(organization == null, ErrorCode.NOT_FOUND_ERROR, "组织不存在");
        OrganizationVO organizationVO = OrganizationVO.objToVo(organization);
        // 组织人数
        organizationVO.setMemberCount(userOrganizationService.countByOrganizationId(organizationId));
        // 所有者信息（脱敏）：从用户组织关联表查询 role=owner 的用户
        Long ownerUserId = userOrganizationService.getOwnerUserId(organizationId);
        if (ownerUserId != null) {
            organizationVO.setUserId(ownerUserId);
            User owner = userFeignClient.getById(ownerUserId);
            organizationVO.setUserVO(userFeignClient.getUserVO(owner));
        }
        return organizationVO;
    }

    @Override
    public Boolean updateOrganization(Organization organization) {
        Organization dbOrganization = this.getById(organization.getOrganizationId());
        ThrowUtils.throwIf(dbOrganization == null, ErrorCode.NOT_FOUND_ERROR, "组织不存在");
        // 仅系统管理员、组织所有者或组织管理员可修改
        checkAdminPermission(dbOrganization);
        boolean update = this.updateById(organization);
        ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteOrganization(Long organizationId) {
        Organization dbOrganization = this.getById(organizationId);
        ThrowUtils.throwIf(dbOrganization == null, ErrorCode.NOT_FOUND_ERROR, "组织不存在");
        // 仅系统管理员或组织所有者可删除
        checkOwnerPermission(dbOrganization);
        boolean remove = this.removeById(organizationId);
        ThrowUtils.throwIf(!remove, ErrorCode.OPERATION_ERROR);
        userOrganizationService.removeByOrganizationId(organizationId);
        return true;
    }

    /**
     * 校验当前用户是否拥有组织管理权限：系统管理员、组织所有者或组织管理员
     *
     * @param organization 组织
     */
    private void checkAdminPermission(Organization organization) {
        Long userId = GatewayHeaderUtil.getUserId();
        if (UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())) {
            return;
        }
        ThrowUtils.throwIf(userId == null || userId <= 0, ErrorCode.NO_AUTH_ERROR);
        boolean hasPermission = userOrganizationService.hasAdminPermission(organization.getOrganizationId(), userId);
        if (!hasPermission) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
    }

    /**
     * 校验当前用户是否为组织所有者：系统管理员或组织所有者
     *
     * @param organization 组织
     */
    private void checkOwnerPermission(Organization organization) {
        Long userId = GatewayHeaderUtil.getUserId();
        if (UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())) {
            return;
        }
        ThrowUtils.throwIf(userId == null || userId <= 0, ErrorCode.NO_AUTH_ERROR);
        boolean isOwner = userOrganizationService.isOwner(organization.getOrganizationId(), userId);
        if (!isOwner) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
    }
}
