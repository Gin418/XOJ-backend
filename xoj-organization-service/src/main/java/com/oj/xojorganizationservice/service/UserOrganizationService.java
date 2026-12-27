package com.oj.xojorganizationservice.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.oj.model.entity.UserOrganization;
import com.oj.model.vo.OrganizationMemberVO;
import com.oj.model.vo.OrganizationVO;

public interface UserOrganizationService extends IService<UserOrganization> {

    /**
     * 统计组织人数
     *
     * @param organizationId 组织 id
     * @return 成员数量
     */
    long countByOrganizationId(Long organizationId);

    /**
     * 用户加入组织（角色为普通成员）
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 关系记录 id
     */
    Long joinOrganization(Long organizationId, Long userId);

    /**
     * 保存组织所有者关系（创建组织时调用，创建者自动加入并成为所有者）
     *
     * @param organizationId 组织 id
     * @param userId         创建用户 id
     */
    void saveOwner(Long organizationId, Long userId);

    /**
     * 查询组织所有者的用户 id（role=owner），不存在时返回 null
     *
     * @param organizationId 组织 id
     * @return 所有者用户 id
     */
    Long getOwnerUserId(Long organizationId);

    /**
     * 查询用户是否已加入组织
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 是否已加入
     */
    boolean hasJoined(Long organizationId, Long userId);

    /**
     * 查询用户在组织中的角色
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 角色（owner 所有者、admin 管理员、member 普通成员），未加入时返回 null
     */
    String getRole(Long organizationId, Long userId);

    /**
     * 查询用户是否为组织所有者
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 是否为所有者
     */
    boolean isOwner(Long organizationId, Long userId);

    /**
     * 查询用户是否拥有组织管理权限（所有者或管理员）
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 是否拥有管理权限
     */
    boolean hasAdminPermission(Long organizationId, Long userId);

    /**
     * 查询用户在组织中的详细信息（是否加入、角色、加入时间、脱敏用户信息），未加入时仅返回用户信息
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 成员详情 VO
     */
    OrganizationMemberVO getUserOrganizationDetail(Long organizationId, Long userId);

    /**
     * 用户退出组织（组织所有者不能退出）
     *
     * @param organizationId 组织 id
     * @param userId         用户 id
     * @return 是否成功
     */
    boolean quitOrganization(Long organizationId, Long userId);

    /**
     * 删除组织的全部成员关系（删除组织时调用）
     *
     * @param organizationId 组织 id
     */
    void removeByOrganizationId(Long organizationId);

    /**
     * 分页查询当前用户加入的组织列表（按加入时间倒序）
     *
     * @param userId   用户 id
     * @param current  当前页
     * @param pageSize 每页条数
     * @return 组织 VO 分页
     */
    Page<OrganizationVO> listMyOrganizationsPage(Long userId, long current, long pageSize);

    /**
     * 分页查询组织成员列表（按加入时间倒序，含角色与脱敏用户信息）
     *
     * @param organizationId 组织 id
     * @param current        当前页
     * @param pageSize       每页条数
     * @return 成员 VO 分页
     */
    Page<OrganizationMemberVO> listMembersPage(Long organizationId, long current, long pageSize);
}
