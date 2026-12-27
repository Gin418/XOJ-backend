# 数据库初始化

-- 创建库
create database if not exists yuoj;

-- 切换库
use yuoj;

-- 用户表
create table if not exists user
(
    id           bigint auto_increment comment 'id' primary key,
    userAccount  varchar(256)                           not null comment '账号',
    userPassword varchar(512)                           not null comment '密码',
    phone        varchar(32)                            null comment '手机号',
    email        varchar(52)                            null comment '邮箱',
    unionId      varchar(256)                           null comment '微信开放平台id',
    mpOpenId     varchar(256)                           null comment '公众号openId',
    userName     varchar(256)                           null comment '用户昵称',
    userAvatar   varchar(1024)                          null comment '用户头像',
    userProfile  varchar(512)                           null comment '用户简介',
    userRole     varchar(256) default 'user'            not null comment '用户角色：user/admin/ban',
    createTime   datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint      default 0                 not null comment '是否删除',
    index idx_unionId (unionId)
) comment '用户' collate = utf8mb4_unicode_ci;

-- 题目表
create table if not exists question
(
    id          bigint auto_increment comment 'id' primary key,
    customId    varchar(52) default ''             not null comment '题号',
    title       varchar(512)                       null comment '标题',
    content     text                               null comment '内容',
    tags        varchar(1024)                      null comment '标签列表（json 数组）',
    description text                               null comment '题目说明',
    inputFormat text                               null comment '输入格式',
    outputFormat text                              null comment '输出格式',
    submitNum   int      default 0                 not null comment '题目提交数',
    acceptedNum int      default 0                 not null comment '题目通过数',
    judgeCase   text                               null comment '判题用例（json 数组）',
    judgeConfig text                               null comment '判题配置（json 对象）',
    inOutPath   varchar(512)                       null comment '用例文件路径',
    thumbNum    int      default 0                 not null comment '点赞数',
    favourNum   int      default 0                 not null comment '收藏数',
    userId      bigint                             not null comment '创建用户 id',
    createTime  datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime  datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete    tinyint  default 0                 not null comment '是否删除',
    index idx_userId (userId)
) comment '题目' collate = utf8mb4_unicode_ci;

-- 题目提交表
create table if not exists question_submit
(
    id         bigint auto_increment comment 'id' primary key,
    language   varchar(128)                       not null comment '编程语言',
    code       text                               not null comment '用户代码',
    judgeInfo  text                               null comment '判题信息（json 对象）',
    caseResults text                              null comment '逐用例执行结果（json 数组，元素结构 JudgeCaseResult）',
    codeSize   int      default 0                 not null comment '代码大小',
    questionId bigint                             not null comment '题目 id',
    competitionId bigint                          null comment '竞赛 id（null 表示题库提交）',
    status     varchar(52) default ''             not null comment '判题状态',
    userId     bigint                             not null comment '创建用户 id',
    createTime datetime(3) default CURRENT_TIMESTAMP(3) not null comment '创建时间（毫秒精度，首杀/罚时按提交先后判定）',
    updateTime datetime(3) default CURRENT_TIMESTAMP(3) not null on update CURRENT_TIMESTAMP(3) comment '更新时间',
    isDelete   tinyint  default 0                 not null comment '是否删除',
    index idx_questionId (questionId),
    index idx_competitionId (competitionId),
    index idx_userId (userId)
) comment '题目提交（题库/竞赛共用）';

-- 讨论表
create table if not exists discussion
(
    id         bigint auto_increment comment 'id' primary key,
    title      varchar(512)                       null comment '标题',
    content    text                               null comment '内容',
    questionId bigint                             null comment '题目 id',
    parentId   bigint                             null comment '父评论 id（null 表示一级评论/主贴，回复指向父级）',
    replyUserId bigint                            null comment '被回复用户 id（回复时冗余父评论作者，null 表示一级评论）',
    thumbNum   int      default 0                 not null comment '点赞数',
    favourNum  int      default 0                 not null comment '收藏数',
    userId     bigint                             not null comment '创建用户 id',
    createTime datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete   tinyint  default 0                 not null comment '是否删除',
    index idx_userId (userId),
    index idx_questionId (questionId),
    index idx_parentId (parentId)
) comment '讨论' collate = utf8mb4_unicode_ci;

-- 讨论点赞表（硬删除）
create table if not exists discussion_thumb
(
    id           bigint auto_increment comment 'id' primary key,
    discussionId bigint                             not null comment '讨论 id',
    userId       bigint                             not null comment '创建用户 id',
    createTime   datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    index idx_discussionId (discussionId),
    index idx_userId (userId)
) comment '讨论点赞';

-- 讨论收藏表（硬删除）
create table if not exists discussion_favour
(
    id           bigint auto_increment comment 'id' primary key,
    discussionId bigint                             not null comment '讨论 id',
    userId       bigint                             not null comment '创建用户 id',
    createTime   datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    index idx_discussionId (discussionId),
    index idx_userId (userId)
) comment '讨论收藏';

-- 竞赛表
create table if not exists competition
(
    id               bigint auto_increment comment 'id' primary key,
    competitionTitle varchar(256)                       null comment '竞赛标题',
    description      text                               null comment '描述',
    startTime        datetime                           null comment '开始时间',
    endTime          datetime                           null comment '结束时间',
    freezeTime       datetime                           null comment '封榜时间（封榜后排名不再更新）',
    allowSubmitAfterEnd tinyint  default 0             not null comment '是否允许赛后提交（0 不允许、1 允许）',
    isRevealed       tinyint  default 0                 not null comment '是否揭榜（0 未揭榜、1 已揭榜）',
    isFrozen         tinyint  default 0                 not null comment '封榜状态（0 未封榜、1 已封榜）',
    questionIds      varchar(1024)                      null comment '题目 id 列表（英文逗号分隔）',
    status           varchar(52)  default ''            not null comment '状态',
    ruleType         varchar(32)  default 'ACM'         not null comment '竞赛规则类型（ACM 赛制 / OI 赛制）',
    userId           bigint                             null comment '创建用户 id',
    organizationId   bigint                             null comment '组织 id（null 表示不属于任何组织的个人竞赛）',
    createTime       datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime       datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete         tinyint  default 0                 not null comment '是否删除',
    index idx_organizationId (organizationId)
) comment '竞赛' collate = utf8mb4_unicode_ci;

-- 用户竞赛关系表（用户参加了哪些竞赛，硬删除）
create table if not exists user_competition
(
    id            bigint auto_increment comment 'id' primary key,
    competitionId bigint                             not null comment '竞赛 id',
    userId        bigint                             not null comment '用户 id',
    penaltyTime   bigint   default 0                 not null comment '罚时',
    createTime    datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime    datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    index idx_competitionId (competitionId),
    index idx_userId (userId),
    unique key uk_user_competition (usenerId, competitionId)
) comment '用户竞赛关系' collate = utf8mb4_unicode_ci;

-- 竞赛题目关系表（竞赛包含哪些题目，硬删除）
create table if not exists competition_question
(
    id            bigint auto_increment comment 'id' primary key,
    competitionId bigint                             not null comment '竞赛 id',
    questionId    bigint                             not null comment '题目 id',
    questionOrder  int      default 1                 not null comment '题目顺序（题号 A、B、C……）',
    submitNum           int      default 0           not null comment '提交数',
    acceptedNum         int      default 0           not null comment '通过数',
    firstAcceptedUserId bigint                       null comment '第一个通过的用户 id',
    firstAcceptedTime   datetime(3)                  null comment '首个通过用户的提交时间（毫秒精度）',
    createTime    datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime    datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    index idx_competitionId (competitionId),
    index idx_questionId (questionId),
    unique key uk_competition_question (competitionId, questionId)
) comment '竞赛题目关系' collate = utf8mb4_unicode_ci;

-- 存量库升级：用户表新增手机号字段
alter table user
    add column phone varchar(32) null comment '手机号' after userPassword;

-- 存量库升级：用户表新增邮箱字段
alter table user
    add column email varchar(256) null comment '邮箱' after phone;

-- 存量库升级：竞赛表新增封榜时间字段
alter table competition
    add column freezeTime varchar(52) null comment '封榜时间（封榜后排名不再更新）' after endTime;

-- 存量库升级：竞赛表新增是否允许赛后提交字段
alter table competition
    add column allowSubmitAfterEnd tinyint default 0 not null comment '是否允许赛后提交（0 不允许、1 允许）' after freezeTime;

-- 存量库升级：帖子表重命名为讨论表（须先执行，后续升级语句均作用于讨论表）
rename table post to discussion;
rename table post_thumb to discussion_thumb;
rename table post_favour to discussion_favour;

-- 存量库升级：讨论点赞表 postId 字段重命名为 discussionId
alter table discussion_thumb
    change column postId discussionId bigint not null comment '讨论 id';
alter table discussion_thumb
    drop index idx_postId,
    add index idx_discussionId (discussionId);

-- 存量库升级：讨论收藏表 postId 字段重命名为 discussionId
alter table discussion_favour
    change column postId discussionId bigint not null comment '讨论 id';
alter table discussion_favour
    drop index idx_postId,
    add index idx_discussionId (discussionId);

-- 存量库升级：讨论表新增题目 id 字段及索引
alter table discussion
    add column questionId bigint null comment '题目 id' after content;
alter table discussion
    add index idx_questionId (questionId);

-- 存量库升级：讨论表新增父评论 id 字段及索引（回复功能，两级楼中楼）
alter table discussion
    add column parentId bigint null comment '父评论 id（null 表示一级评论/主贴，回复指向父级）' after questionId;
alter table discussion
    add index idx_parentId (parentId);

-- 存量库升级：讨论表新增被回复用户 id 字段（回复展示“回复 @xxx”用）
alter table discussion
    add column replyUserId bigint null comment '被回复用户 id（回复时冗余父评论作者，null 表示一级评论）' after parentId;

-- 存量库升级：讨论表删除标签字段
alter table discussion
    drop column tags;

-- 存量库升级：题目提交表新增逐用例执行结果字段
alter table question_submit
    add column caseResults text null comment '逐用例执行结果（json 数组，元素结构 JudgeCaseResult）' after judgeInfo;

-- 存量库升级：题目表新增输入格式、输出格式字段
alter table question
    add column inputFormat text null comment '输入格式' after description;

alter table question
    add column outputFormat text null comment '输出格式' after inputFormat;

-- 消息表（系统通知 / 私信）
create table if not exists message
(
    id         bigint auto_increment comment 'id' primary key,
    type       tinyint   default 0                 not null comment '消息类型：0 系统通知、1 私信',
    title      varchar(256)                        null comment '标题（系统通知使用）',
    content    text                                not null comment '内容',
    senderId   bigint                              null comment '发送用户 id（私信使用，通知为 null）',
    receiverId bigint                              null comment '接收用户 id（广播通知为 null，不落库）',
    isRead     tinyint   default 0                 not null comment '是否已读：0 未读、1 已读',
    createTime datetime  default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime datetime  default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete   tinyint   default 0                 not null comment '是否删除',
    index idx_receiverId (receiverId),
    index idx_senderId (senderId),
    index idx_type (type)
) comment '消息（系统通知/私信）' collate = utf8mb4_unicode_ci;

-- 私信会话表（每个用户与一位好友一条会话记录，发送私信或打开会话时创建/更新）
create table if not exists conversation
(
    id            bigint                             not null comment 'id' primary key,
    userId        bigint                             not null comment '会话所属用户 id',
    friendId      bigint                             not null comment '对方用户 id',
    lastMessageId bigint                             null comment '最后一条消息 id（冗余，发送私信时更新）',
    createTime    datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime    datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete      tinyint  default 0                 not null comment '是否删除',
    unique index uk_user_friend (userId, friendId),
    index idx_userId (userId)
) comment '私信会话' collate = utf8mb4_unicode_ci;

-- 存量库升级：竞赛表新增是否揭榜字段
alter table competition
    add column isRevealed tinyint default 0 not null comment '是否揭榜（0 未揭榜、1 已揭榜）' after allowSubmitAfterEnd;

-- 存量库升级：竞赛表新增封榜状态字段（封榜时间到达后由定时任务自动置为已封榜）
alter table competition
    add column isFrozen tinyint default 0 not null comment '封榜状态（0 未封榜、1 已封榜）' after isRevealed;

-- 存量库升级：竞赛表新增规则类型字段（存量数据默认为 ACM 赛制）
alter table competition
    add column ruleType varchar(32) default 'ACM' not null comment '竞赛规则类型（ACM 赛制 / OI 赛制）' after status;

-- 组织表（所有者信息存于 user_organization 关联表 role=owner）
create table if not exists organization
(
    organizationId   bigint auto_increment comment '组织 id' primary key,
    organizationName varchar(256)                       not null comment '组织名称',
    description      varchar(512)                       null comment '组织简介',
    avatar           varchar(1024)                      null comment '组织头像',
    createTime       datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime       datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete         tinyint  default 0                 not null comment '是否删除'
) comment '组织' collate = utf8mb4_unicode_ci;

-- 存量库升级：组织表字段改名（id -> organizationId、name -> organizationName）
alter table organization
    change column id organizationId bigint auto_increment comment '组织 id',
    change column name organizationName varchar(256) not null comment '组织名称';

-- 存量库升级：组织表删除 userId 列（所有者信息改为从 user_organization 关联表按 role=owner 查询）
alter table organization
    drop column userId;

-- 用户组织关系表（用户加入了哪些组织，硬删除）
create table if not exists user_organization
(
    id             bigint auto_increment comment 'id' primary key,
    organizationId bigint                             not null comment '组织 id',
    userId         bigint                             not null comment '用户 id',
    role           varchar(32) default 'member'       not null comment '角色：owner 所有者、admin 管理员、member 普通成员',
    createTime     datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime     datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    unique key uk_user_organization (userId, organizationId),
    index idx_organizationId (organizationId),
    index idx_userId (userId)
) comment '用户组织关系' collate = utf8mb4_unicode_ci;

-- 存量库升级：用户组织关系表新增角色字段
alter table user_organization
    add column role varchar(32) default 'member' not null comment '角色：owner 所有者、admin 管理员、member 普通成员' after userId;

-- 组织加入申请表（硬删除，撤销申请时删除记录；被拒绝后重新申请时重置状态）
create table if not exists organization_apply
(
    id             bigint auto_increment comment 'id' primary key,
    organizationId bigint                             not null comment '组织 id',
    userId         bigint                             not null comment '申请用户 id',
    status         varchar(32) default 'pending'      not null comment '申请状态：pending 待审核、approved 已同意、rejected 已拒绝',
    createTime     datetime default CURRENT_TIMESTAMP not null comment '申请时间',
    updateTime     datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    unique key uk_user_organization_apply (userId, organizationId),
    index idx_organizationId (organizationId),
    index idx_userId (userId)
) comment '组织加入申请' collate = utf8mb4_unicode_ci;

-- 存量库升级：竞赛表时间字段改为 datetime（空字符串先置空，避免转换失败）
update competition set startTime = null where startTime = '';
update competition set endTime = null where endTime = '';
update competition set freezeTime = null where freezeTime = '';

alter table competition
    modify column startTime datetime null comment '开始时间',
    modify column endTime datetime null comment '结束时间',
    modify column freezeTime datetime null comment '封榜时间（封榜后排名不再更新）';

-- 存量库升级：题目提交表时间列改为毫秒精度 datetime(3)（首杀/罚时按提交先后判定）
alter table question_submit
    modify column createTime datetime(3) default CURRENT_TIMESTAMP(3) not null comment '创建时间（毫秒精度，首杀/罚时按提交先后判定）',
    modify column updateTime datetime(3) default CURRENT_TIMESTAMP(3) not null on update CURRENT_TIMESTAMP(3) comment '更新时间';

-- 存量库升级：竞赛题目关系表首杀时间列改为毫秒精度 datetime(3)
alter table competition_question
    modify column firstAcceptedTime datetime(3) null comment '首个通过用户的提交时间（毫秒精度）';

-- 存量库升级：竞赛表新增组织 id 字段及索引（null 表示不属于任何组织的个人竞赛）
alter table competition
    add column organizationId bigint null comment '组织 id（null 表示不属于任何组织的个人竞赛）' after userId,
    add index idx_organizationId (organizationId);

