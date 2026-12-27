package com.oj.xojorganizationservice.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oj.common.common.ErrorCode;
import com.oj.common.exception.ThrowUtils;
import com.oj.model.entity.Organization;
import com.oj.model.entity.User;
import com.oj.model.entity.UserOrganization;
import com.oj.model.enums.OrganizationRoleEnum;
import com.oj.model.vo.OrganizationMemberVO;
import com.oj.model.vo.OrganizationVO;
import com.oj.model.vo.UserVO;
import com.oj.xojorganizationservice.mapper.OrganizationMapper;
import com.oj.xojorganizationservice.mapper.UserOrganizationMapper;
import com.oj.xojorganizationservice.service.UserOrganizationService;
import com.oj.xojserviceclient.service.UserFeignClient;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class UserOrganizationServiceImpl extends ServiceImpl<UserOrganizationMapper, UserOrganization> implements UserOrganizationService {

    @Resource
    private OrganizationMapper organizationMapper;

    @Resource
    private UserFeignClient userFeignClient;

    @Override
    public long countByOrganizationId(Long organizationId) {
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        return this.count(queryWrapper);
    }

    @Override
    public Long joinOrganization(Long organizationId, Long userId) {
        // 校验组织存在
        Organization organization = organizationMapper.selectById(organizationId);
        ThrowUtils.throwIf(organization == null, ErrorCode.NOT_FOUND_ERROR, "组织不存在");
        // 校验用户未重复加入
        ThrowUtils.throwIf(this.hasJoined(organizationId, userId), ErrorCode.OPERATION_ERROR, "已加入该组织");
        // 新增加入记录（普通成员）
        UserOrganization userOrganization = new UserOrganization();
        userOrganization.setOrganizationId(organizationId);
        userOrganization.setUserId(userId);
        userOrganization.setRole(OrganizationRoleEnum.MEMBER.getValue());
        boolean save = this.save(userOrganization);
        ThrowUtils.throwIf(!save, ErrorCode.OPERATION_ERROR);
        return userOrganization.getId();
    }

    @Override
    public void saveOwner(Long organizationId, Long userId) {
        // 创建组织时创建者自动加入并成为所有者
        UserOrganization userOrganization = new UserOrganization();
        userOrganization.setOrganizationId(organizationId);
        userOrganization.setUserId(userId);
        userOrganization.setRole(OrganizationRoleEnum.OWNER.getValue());
        boolean save = this.save(userOrganization);
        ThrowUtils.throwIf(!save, ErrorCode.OPERATION_ERROR);
    }

    @Override
    public Long getOwnerUserId(Long organizationId) {
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq("role", OrganizationRoleEnum.OWNER.getValue());
        UserOrganization owner = this.getOne(queryWrapper);
        return owner == null ? null : owner.getUserId();
    }

    @Override
    public boolean hasJoined(Long organizationId, Long userId) {
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq("userId", userId);
        return this.count(queryWrapper) > 0;
    }

    @Override
    public String getRole(Long organizationId, Long userId) {
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq("userId", userId);
        UserOrganization relation = this.getOne(queryWrapper);
        return relation == null ? null : relation.getRole();
    }

    @Override
    public boolean isOwner(Long organizationId, Long userId) {
        return OrganizationRoleEnum.OWNER.getValue().equals(this.getRole(organizationId, userId));
    }

    @Override
    public boolean hasAdminPermission(Long organizationId, Long userId) {
        String role = this.getRole(organizationId, userId);
        return OrganizationRoleEnum.OWNER.getValue().equals(role)
                || OrganizationRoleEnum.ADMIN.getValue().equals(role);
    }

    @Override
    public OrganizationMemberVO getUserOrganizationDetail(Long organizationId, Long userId) {
        OrganizationMemberVO memberVO = new OrganizationMemberVO();
        memberVO.setUserId(userId);
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq("userId", userId);
        UserOrganization relation = this.getOne(queryWrapper);
        if (relation == null) {
            // 未加入：只返回用户信息
            memberVO.setJoined(false);
            User user = userFeignClient.getById(userId);
            memberVO.setUserVO(userFeignClient.getUserVO(user));
            return memberVO;
        }
        memberVO.setJoined(true);
        memberVO.setRole(relation.getRole());
        memberVO.setJoinTime(relation.getCreateTime());
        User user = userFeignClient.getById(relation.getUserId());
        memberVO.setUserVO(userFeignClient.getUserVO(user));
        return memberVO;
    }

    @Override
    public boolean quitOrganization(Long organizationId, Long userId) {
        // 校验已加入
        ThrowUtils.throwIf(!this.hasJoined(organizationId, userId), ErrorCode.OPERATION_ERROR, "未加入该组织");
        // 组织所有者不能退出
        ThrowUtils.throwIf(this.isOwner(organizationId, userId),
                ErrorCode.OPERATION_ERROR, "组织所有者不能退出组织");
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq("userId", userId);
        return this.remove(queryWrapper);
    }

    @Override
    public void removeByOrganizationId(Long organizationId) {
        if (organizationId == null) {
            return;
        }
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        this.remove(queryWrapper);
    }

    @Override
    public Page<OrganizationVO> listMyOrganizationsPage(Long userId, long current, long pageSize) {
        // 分页查询用户加入的组织关系（按加入时间倒序）
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("userId", userId);
        queryWrapper.orderByDesc("createTime");
        Page<UserOrganization> relationPage = this.page(new Page<>(current, pageSize), queryWrapper);
        List<UserOrganization> relationList = relationPage.getRecords();
        Page<OrganizationVO> organizationVOPage = new Page<>(relationPage.getCurrent(), relationPage.getSize(), relationPage.getTotal());
        if (CollectionUtils.isEmpty(relationList)) {
            return organizationVOPage;
        }
        // 批量查询组织信息，避免 N+1
        List<Long> organizationIds = relationList.stream()
                .map(UserOrganization::getOrganizationId)
                .collect(Collectors.toList());
        Map<Long, Organization> organizationMap = organizationMapper.selectBatchIds(organizationIds).stream()
                .collect(Collectors.toMap(Organization::getOrganizationId, organization -> organization, (a, b) -> a));
        // 按加入时间倒序组装 VO
        List<OrganizationVO> organizationVOList = relationList.stream()
                .map(relation -> OrganizationVO.objToVo(organizationMap.get(relation.getOrganizationId())))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        organizationVOPage.setRecords(organizationVOList);
        return organizationVOPage;
    }

    @Override
    public Page<OrganizationMemberVO> listMembersPage(Long organizationId, long current, long pageSize) {
        // 分页查询组织成员关系（所有者和管理员在前，普通成员按加入时间正序）
        QueryWrapper<UserOrganization> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        // role 优先级：owner(1) > admin(2) > member(0)，降序使 owner/admin 排前
        queryWrapper.orderByDesc("FIELD(role, 'owner', 'admin')");
        queryWrapper.orderByAsc("createTime");
        Page<UserOrganization> relationPage = this.page(new Page<>(current, pageSize), queryWrapper);
        List<UserOrganization> relationList = relationPage.getRecords();
        Page<OrganizationMemberVO> memberVOPage = new Page<>(relationPage.getCurrent(), relationPage.getSize(), relationPage.getTotal());
        if (CollectionUtils.isEmpty(relationList)) {
            return memberVOPage;
        }
        // 批量查询用户信息，避免 N+1
        List<Long> userIds = relationList.stream()
                .map(UserOrganization::getUserId)
                .collect(Collectors.toList());
        Map<Long, User> userMap = userFeignClient.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, user -> user, (a, b) -> a));
        // 组装成员 VO（角色 + 脱敏用户信息）
        List<OrganizationMemberVO> memberVOList = relationList.stream()
                .map(relation -> {
                    OrganizationMemberVO memberVO = new OrganizationMemberVO();
                    memberVO.setUserId(relation.getUserId());
                    memberVO.setJoined(true);
                    memberVO.setRole(relation.getRole());
                    memberVO.setJoinTime(relation.getCreateTime());
                    UserVO userVO = userFeignClient.getUserVO(userMap.get(relation.getUserId()));
                    memberVO.setUserVO(userVO);
                    return memberVO;
                })
                .filter(memberVO -> memberVO.getUserVO() != null)
                .collect(Collectors.toList());
        memberVOPage.setRecords(memberVOList);
        return memberVOPage;
    }
}
