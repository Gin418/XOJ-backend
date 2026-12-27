package com.oj.xojorganizationservice.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.oj.model.entity.OrganizationApply;
import com.oj.model.vo.OrganizationApplyVO;

public interface OrganizationApplyService extends IService<OrganizationApply> {

    /**
     * 发起加入组织申请（已拒绝的申请重新发起时重置为待审核）
     *
     * @param organizationId 组织 id
     * @param userId         申请用户 id
     * @return 申请记录 id
     */
    Long apply(Long organizationId, Long userId);

    /**
     * 撤销加入组织申请（仅待审核可撤销，撤销后删除记录）
     *
     * @param organizationId 组织 id
     * @param userId         申请用户 id
     * @return 是否成功
     */
    boolean cancelApply(Long organizationId, Long userId);

    /**
     * 查询当前用户的申请状态
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 申请状态（pending/approved/rejected），未申请时返回 null
     */
    String getApplyStatus(Long organizationId, Long userId);

    /**
     * 分页查询组织申请列表（仅系统管理员、组织所有者或组织管理员可查看，按申请时间倒序）
     *
     * @param organizationId 组织 id
     * @param status         申请状态（可选，空表示全部）
     * @param current        当前页
     * @param pageSize       每页条数
     * @return 申请 VO 分页
     */
    Page<OrganizationApplyVO> listApplyPage(Long organizationId, String status, long current, long pageSize);

    /**
     * 审核加入组织申请（同意后申请人自动成为组织成员；仅系统管理员、组织所有者或组织管理员可审核）
     *
     * @param applyId 申请记录 id
     * @param approve 是否同意（true 同意、false 拒绝）
     * @return 是否成功
     */
    boolean auditApply(Long applyId, boolean approve);
}
