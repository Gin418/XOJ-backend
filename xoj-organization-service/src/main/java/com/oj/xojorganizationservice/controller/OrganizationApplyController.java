package com.oj.xojorganizationservice.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oj.common.common.BaseResponse;
import com.oj.common.common.ErrorCode;
import com.oj.common.common.ResultUtils;
import com.oj.common.exception.BusinessException;
import com.oj.common.utils.GatewayHeaderUtil;
import com.oj.model.dto.organization.OrganizationApplyAuditRequest;
import com.oj.model.dto.organization.OrganizationApplyRequest;
import com.oj.model.vo.OrganizationApplyVO;
import com.oj.xojorganizationservice.service.OrganizationApplyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/")
@Slf4j
public class OrganizationApplyController {

    @Resource
    private OrganizationApplyService organizationApplyService;

    /**
     * 发起加入组织申请
     *
     * @param organizationApplyRequest
     * @return
     */
    @PostMapping("/apply")
    public BaseResponse<Long> apply(@RequestBody OrganizationApplyRequest organizationApplyRequest) {
        if (organizationApplyRequest == null || organizationApplyRequest.getOrganizationId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("apply request: {}", organizationApplyRequest);
        Long id = organizationApplyService.apply(organizationApplyRequest.getOrganizationId(), userId);
        return ResultUtils.success(id);
    }

    /**
     * 撤销加入组织申请
     *
     * @param organizationApplyRequest
     * @return
     */
    @PostMapping("/apply/cancel")
    public BaseResponse<Boolean> cancelApply(@RequestBody OrganizationApplyRequest organizationApplyRequest) {
        if (organizationApplyRequest == null || organizationApplyRequest.getOrganizationId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("cancelApply request: {}", organizationApplyRequest);
        return ResultUtils.success(organizationApplyService.cancelApply(
                organizationApplyRequest.getOrganizationId(), userId));
    }

    /**
     * 查询当前用户在组织的申请状态
     *
     * @param organizationId 组织 id
     */
    @GetMapping("/apply/status/{organizationId}")
    public BaseResponse<String> getApplyStatus(@PathVariable Long organizationId) {
        if (organizationId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Long userId = GatewayHeaderUtil.getUserId();
        if (userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        log.info("getApplyStatus request, organizationId = {}", organizationId);
        return ResultUtils.success(organizationApplyService.getApplyStatus(organizationId, userId));
    }

    /**
     * 分页查询组织申请列表（仅系统管理员、组织所有者或组织管理员，按申请时间倒序）
     *
     * @param organizationId 组织 id
     * @param status         申请状态（可选，空表示全部）
     */
    @GetMapping("/apply/list/{organizationId}")
    public BaseResponse<Page<OrganizationApplyVO>> listApplies(@PathVariable Long organizationId,
                                                               @RequestParam(required = false) String status,
                                                               @RequestParam(defaultValue = "1") long current,
                                                               @RequestParam(defaultValue = "10") long pageSize) {
        if (organizationId == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("listApplies request, organizationId = {}, status = {}, current = {}, pageSize = {}",
                organizationId, status, current, pageSize);
        return ResultUtils.success(organizationApplyService.listApplyPage(
                organizationId, status, current, pageSize));
    }

    /**
     * 审核加入组织申请（同意/拒绝）
     *
     * @param auditRequest
     * @return
     */
    @PostMapping("/apply/audit")
    public BaseResponse<Boolean> auditApply(@RequestBody OrganizationApplyAuditRequest auditRequest) {
        if (auditRequest == null || auditRequest.getApplyId() == null || auditRequest.getApprove() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        log.info("auditApply request: {}", auditRequest);
        return ResultUtils.success(organizationApplyService.auditApply(
                auditRequest.getApplyId(), auditRequest.getApprove()));
    }
}
