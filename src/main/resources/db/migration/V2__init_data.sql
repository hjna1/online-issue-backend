-- 网上问题管理系统 · 初始数据（管理员、角色菜单、字典、字段库、默认流程与模板）
-- 初始管理员：admin / Admin@123（BCrypt，$2b$10$，首次登录应强制改密）

INSERT INTO sys_dept (id, name, code, sort_no) VALUES (1, '研发中心', 'RD', 1);

INSERT INTO sys_user (id, username, display_name, dept_id, status, password_hash)
VALUES (1, 'admin', '系统管理员', 1, 'ACTIVE', '$2b$10$MAsLNE4JodMjhrUH1PmRcebicfSatHVEiPZrl4T4hlAnfxfSqZqWK');

INSERT INTO sys_user_auth (user_id, provider, identifier, credential)
VALUES (1, 'PASSWORD', 'admin', '$2b$10$MAsLNE4JodMjhrUH1PmRcebicfSatHVEiPZrl4T4hlAnfxfSqZqWK');

INSERT INTO sys_role (id, code, name, description, data_scope) VALUES
  (1, 'ADMIN', '管理员', '全部配置与全部数据权限', 'ALL'),
  (2, 'HANDLER', '处理人', '处理分配给自己及本部门的单据', 'DEPT_AND_CHILD'),
  (3, 'MEMBER', '普通成员', '仅查看本人相关单据', 'SELF');

INSERT INTO sys_user_role (user_id, role_id) VALUES (1, 1);

INSERT INTO sys_menu (id, parent_id, name, type, path, permission, sort_no) VALUES
  (1, NULL, '网上问题', 'MENU', '/issues', 'issue:view', 1),
  (2, 1, '新建问题', 'BUTTON', NULL, 'issue:create', 1),
  (3, 1, '流转处理', 'BUTTON', NULL, 'issue:transition', 2),
  (4, 1, '退回', 'BUTTON', NULL, 'issue:reject', 3),
  (5, 1, '转派', 'BUTTON', NULL, 'issue:transfer', 4),
  (6, NULL, '网上问题配置', 'MENU', '/config', 'config:view', 2),
  (7, 6, '字段库管理', 'BUTTON', NULL, 'config:field:edit', 1),
  (8, 6, '流程编排', 'BUTTON', NULL, 'config:flow:edit', 2),
  (9, 6, '模板管理', 'BUTTON', NULL, 'config:template:edit', 3),
  (10, NULL, '分析看板', 'MENU', '/dashboard', 'dashboard:view', 3),
  (11, NULL, '系统管理', 'MENU', '/system', 'system:user:view', 4),
  (12, 11, '用户管理', 'BUTTON', NULL, 'system:user:edit', 1),
  (13, 11, '角色权限', 'BUTTON', NULL, 'system:role:edit', 2);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 1, id FROM sys_menu;
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 2, id FROM sys_menu WHERE permission IN
  ('issue:view', 'issue:create', 'issue:transition', 'issue:reject', 'issue:transfer', 'dashboard:view');
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 3, id FROM sys_menu WHERE permission IN ('issue:view', 'issue:create', 'dashboard:view');

INSERT INTO cfg_dict (id, code, name) VALUES
  (1, 'PRODUCT', '产品'),
  (2, 'ISSUE_TYPE', '问题类型'),
  (3, 'PRIORITY', '优先级'),
  (4, 'SYNC_METHOD', '同步方式'),
  (5, 'SYNC_RESULT', '用户确认结果');

INSERT INTO cfg_dict_item (dict_id, code, label, sort_no, extra) VALUES
  (1, 'PRODUCT_A', '产品 A', 1, '{}'),
  (1, 'PRODUCT_B', '产品 B', 2, '{}'),
  (2, 'BUG', '缺陷', 1, '{}'),
  (2, 'CONSULT', '咨询', 2, '{}'),
  (3, 'P0', 'P0 紧急', 1, '{"color":"#d93025"}'),
  (3, 'P1', 'P1 高', 2, '{"color":"#f29900"}'),
  (3, 'P2', 'P2 中', 3, '{"color":"#1a73e8"}'),
  (3, 'P3', 'P3 低', 4, '{"color":"#5f6368"}'),
  (4, 'PHONE', '电话', 1, '{}'),
  (4, 'OFFLINE', '线下', 2, '{}'),
  (4, 'OTHER', '其他', 3, '{}'),
  (5, 'ACCEPTED', '已确认', 1, '{}'),
  (5, 'OBJECTION', '有异议', 2, '{}');

INSERT INTO cfg_field (field_key, label, widget_type, dict_code, validation) VALUES
  ('title', '问题标题', 'TEXT', NULL, '{"required":true,"max":300}'),
  ('description', '问题描述', 'TEXTAREA', NULL, '{"required":true}'),
  ('product_code', '所属产品', 'SELECT', 'PRODUCT', '{"required":true}'),
  ('issue_type_code', '问题类型', 'SELECT', 'ISSUE_TYPE', '{"required":true}'),
  ('priority', '优先级', 'SELECT', 'PRIORITY', '{"required":true}'),
  ('sync_method', '同步方式', 'SELECT', 'SYNC_METHOD', '{"required":true}'),
  ('sync_time', '同步时间', 'DATETIME', NULL, '{"required":true}'),
  ('sync_contact', '同步对象', 'TEXT', NULL, '{"required":true}'),
  ('sync_summary', '沟通纪要', 'TEXTAREA', NULL, '{"required":true}'),
  ('sync_result', '用户确认结果', 'SELECT', 'SYNC_RESULT', '{"required":true}');

-- 默认已发布流程 v1（不可变版本快照）
INSERT INTO cfg_flow_definition (id, code, name, version, status, start_node, description, published_by, published_at)
VALUES (1, 'ONLINE_ISSUE', '网上问题标准流程', 1, 'PUBLISHED', 'submit',
        '录入→受理→多人处理(或签)→复核→同步用户→关闭', 1, now());

INSERT INTO cfg_flow_node
  (flow_id, node_key, name, node_type, node_category, assignee_policy, allowed_roles,
   multi_instance, field_permissions, allow_reject, sla_hours, sort_no)
VALUES
  (1, 'submit', '问题录入', 'START', NULL, '{"type":"CREATOR"}', '["ADMIN","HANDLER","MEMBER"]',
   NULL, '[{"fieldKey":"title","permission":"RW","required":true},{"fieldKey":"description","permission":"RW","required":true},{"fieldKey":"product_code","permission":"RW","required":true},{"fieldKey":"issue_type_code","permission":"RW","required":true},{"fieldKey":"priority","permission":"RW","required":true}]',
   false, NULL, 1),
  (1, 'accept', '受理', 'TASK', 'NORMAL', '{"type":"ROLE","roles":["HANDLER"]}', '["ADMIN","HANDLER"]',
   NULL, '[{"fieldKey":"description","permission":"R"}]', true, 4, 2),
  (1, 'handle', '多人处理', 'TASK', 'NORMAL', '{"type":"ROLE","roles":["HANDLER"]}', '["ADMIN","HANDLER"]',
   '{"enabled":true,"joinType":"OR"}', '[{"fieldKey":"description","permission":"RW"}]', true, 24, 3),
  (1, 'review', '复核', 'TASK', 'NORMAL', '{"type":"ROLE","roles":["ADMIN"]}', '["ADMIN"]',
   NULL, '[{"fieldKey":"description","permission":"R"}]', true, 8, 4),
  (1, 'sync_user', '同步用户', 'TASK', 'SYNC_USER', '{"type":"ROLE","roles":["HANDLER"]}', '["ADMIN","HANDLER"]',
   NULL, '[{"fieldKey":"sync_method","permission":"RW","required":true},{"fieldKey":"sync_time","permission":"RW","required":true},{"fieldKey":"sync_contact","permission":"RW","required":true},{"fieldKey":"sync_summary","permission":"RW","required":true},{"fieldKey":"sync_result","permission":"RW","required":true}]',
   true, 8, 5),
  (1, 'closed', '已关闭', 'END', NULL, '{"type":"NONE"}', '[]',
   NULL, '[]', false, NULL, 6);

INSERT INTO cfg_flow_edge (flow_id, from_node_key, to_node_key, condition_expr, button_label, is_reject, sort_no) VALUES
  (1, 'submit', 'accept', NULL, '提交受理', false, 1),
  (1, 'accept', 'handle', NULL, '受理并分派', false, 1),
  (1, 'handle', 'review', NULL, '提交复核', false, 1),
  (1, 'review', 'sync_user', NULL, '去同步用户', false, 1),
  (1, 'review', 'handle', NULL, '退回处理', true, 2),
  (1, 'sync_user', 'closed', 'sync_result == ''ACCEPTED''', '确认并关闭', false, 1),
  (1, 'sync_user', 'handle', 'sync_result == ''OBJECTION''', '有异议退回', true, 2);

INSERT INTO cfg_template (id, code, name, flow_code, flow_version, issue_type_code)
VALUES (1, 'DEFAULT', '默认问题模板', 'ONLINE_ISSUE', 1, 'BUG');

INSERT INTO cfg_template_field (template_id, field_key, default_value, required, sort_no) VALUES
  (1, 'priority', '"P2"', true, 1),
  (1, 'product_code', '"PRODUCT_A"', true, 2);

INSERT INTO sys_config (config_key, config_value, description) VALUES
  ('issue_no_prefix', '"WT"', '单据编号前缀'),
  ('dashboard_scope_default', '"ALL_RELATED"', '看板默认口径（D-07）');
