package com.oj.model.dto.competition;

import com.oj.common.common.PageRequest;
import lombok.Data;

@Data
public class CompetitionQueryRequest extends PageRequest {

    private String competitionTitle;

    private String status;

    /**
     * 组织 id（传了查询该组织竞赛，不传默认查询个人竞赛）
     */
    private Long organizationId;
}
