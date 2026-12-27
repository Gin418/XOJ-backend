package com.oj.xojorganizationservice.controller;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oj.common.common.BaseResponse;
import com.oj.common.common.ErrorCode;
import com.oj.common.common.ResultUtils;
import com.oj.common.constant.GatewayConsts;
import com.oj.common.exception.BusinessException;
import com.oj.common.exception.ThrowUtils;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.model.dto.organization.OrganizationAddRequest;
import com.oj.model.dto.organization.OrganizationJoinRequest;
import com.oj.model.dto.organization.OrganizationQueryRequest;
import com.oj.model.dto.organization.OrganizationUpdateRequest;
import com.oj.model.entity.Organization;
import com.oj.model.vo.OrganizationMemberVO;
import com.oj.model.vo.OrganizationVO;
import com.oj.xojorganizationservice.service.OrganizationService;
import com.oj.xojorganizationservice.service.UserOrganizationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;

@RestController
@RequestMapping("/")
@Slf4j
public class OrganizationController {

    @Resource
    private OrganizationService organizationService;

    @Resource
    private UserOrganizationService userOrganizationService;

    /**
     * 创建组织
     *
     * @param organizationAddRequest
     * @return
     */
    @PostMapping("/add")
    public BaseResponse<Long> addOrganization(@RequestBody OrganizationAddRequest organizationAddRequest) {
        if (organizationAddRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("addOrganization request: {}", organizationAddRequest);
        Organization organization = new Organization();
        BeanUtil.copyProperties(organizationAddRequest, organization);
        Long id = organizationService.addOrganization(organization);
        return ResultUtils.success(id);
    }

    /**
     * 修改组织（仅管理员或组织创建者）
     *
     * @param updateRequest
     * @return
     */
    @PostMapping("/update")
    public BaseResponse<Boolean> updateOrganization(@RequestBody OrganizationUpdateRequest updateRequest) {
        if (updateRequest == null || updateRequest.getOrganizationId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("updateOrganization request: {}", updateRequest);
        Organization organization = new Organization();
        BeanUtil.copyProperties(updateRequest, organization);
        boolean bool = organizationService.updateOrganization(organization);
        return ResultUtils.success(bool);
    }

    /**
     * 删除组织（仅管理员或组织创建者）
     *
     * @param organizationId 组织 id
     * @return
     */
    @GetMapping("/delete/{organizationId}")
    public BaseResponse<Boolean> deleteOrganization(@PathVariable Long organizationId) {
        boolean bool = organizationService.deleteOrganization(organizationId);
        return ResultUtils.success(bool);
    }

    /**
     * 查询组织详情（含组织人数、创建时间、所有者信息）
     *
     * @param organizationId 组织 id
     */
    @GetMapping("/{organizationId}")
    public BaseResponse<OrganizationVO> getOrganization(@PathVariable Long organizationId) {
        if (organizationId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        return ResultUtils.success(organizationService.getOrganizationDetail(organizationId));
    }

    /**
     * 退出组织
     *
     * @param organizationJoinRequest
     * @return
     */
    @PostMapping("/quit")
    public BaseResponse<Boolean> quitOrganization(@RequestBody OrganizationJoinRequest organizationJoinRequest) {
        if (organizationJoinRequest == null || organizationJoinRequest.getOrganizationId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("quitOrganization request: {}", organizationJoinRequest);
        return ResultUtils.success(userOrganizationService.quitOrganization(
                organizationJoinRequest.getOrganizationId(), userId));
    }

    /**
     * 查询当前用户是否已加入组织
     *
     * @param organizationId 组织 id
     */
    @GetMapping("/join/status/{organizationId}")
    public BaseResponse<Boolean> getJoinStatus(@PathVariable Long organizationId) {
        if (organizationId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("getJoinStatus request, organizationId = {}", organizationId);
        return ResultUtils.success(userOrganizationService.hasJoined(organizationId, userId));
    }

    /**
     * 查询当前用户在组织中的详细信息（是否加入、角色、加入时间、脱敏用户信息），未加入时仅返回用户信息
     *
     * @param organizationId 组织 id
     */
    @GetMapping("member/{organizationId}/info")
    public BaseResponse<OrganizationMemberVO> getMemberInfo(@PathVariable Long organizationId) {
        if (organizationId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("getMemberInfo request, organizationId = {}", organizationId);
        return ResultUtils.success(userOrganizationService.getUserOrganizationDetail(organizationId, userId));
    }

    /**
     * 分页查询当前用户加入的组织列表（按加入时间倒序）
     */
    @GetMapping("/my/list")
    public BaseResponse<Page<OrganizationVO>> listMyOrganizations(@RequestParam(defaultValue = "1") long current,
                                                                  @RequestParam(defaultValue = "10") long pageSize) {
        Long userId = GatewayHeaderUtil.getUserId();
        ThrowUtils.throwIf(userId == null || userId <= 0
                        || GatewayConsts.NOT_LOGIN_USER_ID == userId,
                ErrorCode.NOT_LOGIN_ERROR);
        log.info("listMyOrganizations request, userId = {}, current = {}, pageSize = {}", userId, current, pageSize);
        return ResultUtils.success(userOrganizationService.listMyOrganizationsPage(userId, current, pageSize));
    }

    /**
     * 分页查询组织成员列表（按加入时间倒序，含角色与脱敏用户信息）
     *
     * @param organizationId 组织 id
     */
    @GetMapping("/members/page/{organizationId}")
    public BaseResponse<Page<OrganizationMemberVO>> listMembers(@PathVariable Long organizationId,
                                                                @RequestParam(defaultValue = "1") long current,
                                                                @RequestParam(defaultValue = "10") long pageSize) {
        if (organizationId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("listMembers request, organizationId = {}, current = {}, pageSize = {}", organizationId, current, pageSize);
        return ResultUtils.success(userOrganizationService.listMembersPage(organizationId, current, pageSize));
    }

    /**
     * 查询组织列表（含组织人数与当前用户是否加入）
     *
     * @param organizationQueryRequest 查询请求
     */
    @PostMapping("/list")
    public BaseResponse<List<OrganizationVO>> listOrganization(@RequestBody OrganizationQueryRequest organizationQueryRequest) {
        if (organizationQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        return ResultUtils.success(organizationService.listOrganization(organizationQueryRequest));
    }
}
