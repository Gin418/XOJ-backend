package com.oj.xojorganizationservice.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oj.common.common.ErrorCode;
import com.oj.common.constant.UserConstant;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.model.entity.Organization;
import com.oj.model.entity.OrganizationApply;
import com.oj.model.entity.User;
import com.oj.model.enums.OrganizationApplyStatusEnum;
import com.oj.model.vo.OrganizationApplyVO;
import com.oj.xojorganizationservice.mapper.OrganizationApplyMapper;
import com.oj.xojorganizationservice.service.OrganizationApplyService;
import com.oj.xojorganizationservice.service.OrganizationService;
import com.oj.xojorganizationservice.service.UserOrganizationService;
import com.oj.xojserviceclient.service.UserFeignClient;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class OrganizationApplyServiceImpl extends ServiceImpl<OrganizationApplyMapper, OrganizationApply> implements OrganizationApplyService {

    @Resource
    private OrganizationService organizationService;

    @Resource
    private UserOrganizationService userOrganizationService;

    @Resource
    private UserFeignClient userFeignClient;

    @Override
    public Long apply(Long organizationId, Long userId) {
        // 校验组织存在
        Organization organization = organizationService.getById(organizationId);
        ThrowUtils.throwIf(organization == null, ErrorCode.NOT_FOUND_ERROR, "组织不存在");
        // 校验未加入组织
        ThrowUtils.throwIf(userOrganizationService.hasJoined(organizationId, userId),
                ErrorCode.OPERATION_ERROR, "已加入该组织");
        OrganizationApply dbApply = getByUserAndOrganization(organizationId, userId);
        if (dbApply != null) {
            // 已拒绝的申请可重新发起（重置为待审核），待审核/已同意的不可重复申请
            ThrowUtils.throwIf(!OrganizationApplyStatusEnum.REJECTED.getValue().equals(dbApply.getStatus()),
                    ErrorCode.OPERATION_ERROR, "已提交过申请，请等待审核");
            OrganizationApply update = new OrganizationApply();
            update.setId(dbApply.getId());
            update.setStatus(OrganizationApplyStatusEnum.PENDING.getValue());
            ThrowUtils.throwIf(!this.updateById(update), ErrorCode.OPERATION_ERROR);
            return dbApply.getId();
        }
        // 新建申请（待审核）
        OrganizationApply apply = new OrganizationApply();
        apply.setOrganizationId(organizationId);
        apply.setUserId(userId);
        apply.setStatus(OrganizationApplyStatusEnum.PENDING.getValue());
        boolean save = this.save(apply);
        ThrowUtils.throwIf(!save, ErrorCode.OPERATION_ERROR);
        return apply.getId();
    }

    @Override
    public boolean cancelApply(Long organizationId, Long userId) {
        OrganizationApply dbApply = getByUserAndOrganization(organizationId, userId);
        ThrowUtils.throwIf(dbApply == null
                        || !OrganizationApplyStatusEnum.PENDING.getValue().equals(dbApply.getStatus()),
                ErrorCode.OPERATION_ERROR, "没有待审核的申请");
        return this.removeById(dbApply.getId());
    }

    @Override
    public String getApplyStatus(Long organizationId, Long userId) {
        OrganizationApply dbApply = getByUserAndOrganization(organizationId, userId);
        return dbApply == null ? null : dbApply.getStatus();
    }

    @Override
    public Page<OrganizationApplyVO> listApplyPage(Long organizationId, String status, long current, long pageSize) {
        // 仅系统管理员、组织所有者或组织管理员可查看申请列表
        checkOperatorPermission(organizationId);
        QueryWrapper<OrganizationApply> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq(StringUtils.isNotBlank(status), "status", status);
        queryWrapper.orderByDesc("createTime");
        Page<OrganizationApply> applyPage = this.page(new Page<>(current, pageSize), queryWrapper);
        List<OrganizationApply> applyList = applyPage.getRecords();
        Page<OrganizationApplyVO> voPage = new Page<>(applyPage.getCurrent(), applyPage.getSize(), applyPage.getTotal());
        if (CollectionUtils.isEmpty(applyList)) {
            return voPage;
        }
        // 组织名称（冗余展示）
        Organization organization = organizationService.getById(organizationId);
        // 批量查询申请人信息，避免 N+1
        List<Long> userIds = applyList.stream()
                .map(OrganizationApply::getUserId)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, User> userMap = userFeignClient.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, user -> user, (a, b) -> a));
        // 按申请时间倒序组装 VO
        List<OrganizationApplyVO> voList = applyList.stream()
                .map(apply -> {
                    OrganizationApplyVO applyVO = new OrganizationApplyVO();
                    applyVO.setId(apply.getId());
                    applyVO.setOrganizationId(apply.getOrganizationId());
                    applyVO.setOrganizationName(organization != null ? organization.getOrganizationName() : null);
                    applyVO.setStatus(apply.getStatus());
                    applyVO.setCreateTime(apply.getCreateTime());
                    applyVO.setUserVO(userFeignClient.getUserVO(userMap.get(apply.getUserId())));
                    return applyVO;
                })
                .filter(applyVO -> applyVO.getUserVO() != null)
                .collect(Collectors.toList());
        voPage.setRecords(voList);
        return voPage;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean auditApply(Long applyId, boolean approve) {
        OrganizationApply dbApply = this.getById(applyId);
        ThrowUtils.throwIf(dbApply == null, ErrorCode.NOT_FOUND_ERROR, "申请不存在");
        ThrowUtils.throwIf(!OrganizationApplyStatusEnum.PENDING.getValue().equals(dbApply.getStatus()),
                ErrorCode.OPERATION_ERROR, "该申请已处理");
        // 仅系统管理员、组织所有者或组织管理员可审核
        checkOperatorPermission(dbApply.getOrganizationId());
        OrganizationApply update = new OrganizationApply();
        update.setId(applyId);
        if (approve) {
            // 同意：申请人自动加入组织（普通成员）
            userOrganizationService.joinOrganization(dbApply.getOrganizationId(), dbApply.getUserId());
            update.setStatus(OrganizationApplyStatusEnum.APPROVED.getValue());
        } else {
            update.setStatus(OrganizationApplyStatusEnum.REJECTED.getValue());
        }
        ThrowUtils.throwIf(!this.updateById(update), ErrorCode.OPERATION_ERROR);
        return true;
    }

    /**
     * 查询用户在组织的申请记录（唯一键保证最多一条）
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 申请记录，未申请时返回 null
     */
    private OrganizationApply getByUserAndOrganization(Long organizationId, Long userId) {
        QueryWrapper<OrganizationApply> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("organizationId", organizationId);
        queryWrapper.eq("userId", userId);
        return this.getOne(queryWrapper);
    }

    /**
     * 校验当前用户是否为系统管理员、组织所有者或组织管理员
     *
     * @param organizationId 组织 id
     */
    private void checkOperatorPermission(Long organizationId) {
        Long userId = GatewayHeaderUtil.getUserId();
        if (UserConstant.ADMIN_ROLE.equals(GatewayHeaderUtil.getUserRole())) {
            return;
        }
        ThrowUtils.throwIf(userId == null || userId <= 0, ErrorCode.NO_AUTH_ERROR);
        ThrowUtils.throwIf(!userOrganizationService.hasAdminPermission(organizationId, userId),
                ErrorCode.NO_AUTH_ERROR);
    }
}
