-- 网上问题管理系统 · PostgreSQL 18 初始化表结构
-- 对应《网上问题管理系统-详细需求与技术设计文档》6.2 节

CREATE SEQUENCE IF NOT EXISTS issue_no_seq START 1;

-- ========== 身份与权限 ==========
CREATE TABLE sys_dept (
  id            BIGSERIAL PRIMARY KEY,
  parent_id     BIGINT REFERENCES sys_dept(id),
  name          VARCHAR(100) NOT NULL,
  code          VARCHAR(50) NOT NULL UNIQUE,
  sort_no       INT DEFAULT 0,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sys_user (
  id              BIGSERIAL PRIMARY KEY,
  username        VARCHAR(64) UNIQUE,
  display_name    VARCHAR(100) NOT NULL,
  phone           VARCHAR(20) UNIQUE,
  email           VARCHAR(120),
  dept_id         BIGINT REFERENCES sys_dept(id),
  status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  password_hash   VARCHAR(200),
  failed_attempts INT NOT NULL DEFAULT 0,
  locked_until    TIMESTAMPTZ,
  last_login_at   TIMESTAMPTZ,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sys_user_auth (
  id            BIGSERIAL PRIMARY KEY,
  user_id       BIGINT NOT NULL REFERENCES sys_user(id) ON DELETE CASCADE,
  provider      VARCHAR(20) NOT NULL,
  identifier    VARCHAR(128) NOT NULL,
  credential    VARCHAR(200),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (provider, identifier)
);
CREATE INDEX idx_user_auth_user ON sys_user_auth(user_id);

CREATE TABLE sys_role (
  id          BIGSERIAL PRIMARY KEY,
  code        VARCHAR(50) NOT NULL UNIQUE,
  name        VARCHAR(100) NOT NULL,
  description VARCHAR(300),
  data_scope  VARCHAR(30) NOT NULL DEFAULT 'SELF',
  status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sys_menu (
  id          BIGSERIAL PRIMARY KEY,
  parent_id   BIGINT REFERENCES sys_menu(id),
  name        VARCHAR(100) NOT NULL,
  type        VARCHAR(20) NOT NULL,
  path        VARCHAR(200),
  permission  VARCHAR(100) UNIQUE,
  sort_no     INT DEFAULT 0
);

CREATE TABLE sys_user_role (
  user_id BIGINT NOT NULL REFERENCES sys_user(id) ON DELETE CASCADE,
  role_id BIGINT NOT NULL REFERENCES sys_role(id) ON DELETE CASCADE,
  PRIMARY KEY (user_id, role_id)
);

CREATE TABLE sys_role_menu (
  role_id BIGINT NOT NULL REFERENCES sys_role(id) ON DELETE CASCADE,
  menu_id BIGINT NOT NULL REFERENCES sys_menu(id) ON DELETE CASCADE,
  PRIMARY KEY (role_id, menu_id)
);

CREATE TABLE sys_role_data_scope (
  role_id       BIGINT NOT NULL REFERENCES sys_role(id) ON DELETE CASCADE,
  scope_type    VARCHAR(30) NOT NULL,
  ref_id        VARCHAR(64) NOT NULL,
  PRIMARY KEY (role_id, scope_type, ref_id)
);

-- ========== 配置元数据 ==========
CREATE TABLE cfg_dict (
  id          BIGSERIAL PRIMARY KEY,
  code        VARCHAR(64) NOT NULL UNIQUE,
  name        VARCHAR(100) NOT NULL,
  status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
);

CREATE TABLE cfg_dict_item (
  id          BIGSERIAL PRIMARY KEY,
  dict_id     BIGINT NOT NULL REFERENCES cfg_dict(id) ON DELETE CASCADE,
  code        VARCHAR(64) NOT NULL,
  label       VARCHAR(100) NOT NULL,
  sort_no     INT DEFAULT 0,
  extra       JSONB DEFAULT '{}'::jsonb,
  UNIQUE (dict_id, code)
);

CREATE TABLE cfg_field (
  id            BIGSERIAL PRIMARY KEY,
  field_key     VARCHAR(64) NOT NULL UNIQUE,
  label         VARCHAR(100) NOT NULL,
  widget_type   VARCHAR(30) NOT NULL,
  dict_code     VARCHAR(64),
  default_value JSONB,
  validation    JSONB DEFAULT '{}'::jsonb,
  visible_when  JSONB,
  status        VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cfg_flow_definition (
  id            BIGSERIAL PRIMARY KEY,
  code          VARCHAR(64) NOT NULL,
  name          VARCHAR(100) NOT NULL,
  version       INT NOT NULL,
  status        VARCHAR(20) NOT NULL,
  start_node    VARCHAR(64) NOT NULL,
  description   TEXT,
  published_by  BIGINT REFERENCES sys_user(id),
  published_at  TIMESTAMPTZ,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (code, version)
);

CREATE TABLE cfg_flow_node (
  id                BIGSERIAL PRIMARY KEY,
  flow_id           BIGINT NOT NULL REFERENCES cfg_flow_definition(id) ON DELETE CASCADE,
  node_key          VARCHAR(64) NOT NULL,
  name              VARCHAR(100) NOT NULL,
  node_type         VARCHAR(20) NOT NULL,
  node_category     VARCHAR(30),
  assignee_policy   JSONB NOT NULL,
  allowed_roles     JSONB DEFAULT '[]'::jsonb,
  multi_instance    JSONB,
  field_permissions JSONB NOT NULL DEFAULT '[]'::jsonb,
  allow_reject      BOOLEAN NOT NULL DEFAULT false,
  sla_hours         NUMERIC(8,2),
  sort_no           INT DEFAULT 0,
  UNIQUE (flow_id, node_key)
);

CREATE TABLE cfg_flow_edge (
  id             BIGSERIAL PRIMARY KEY,
  flow_id        BIGINT NOT NULL REFERENCES cfg_flow_definition(id) ON DELETE CASCADE,
  from_node_key  VARCHAR(64) NOT NULL,
  to_node_key    VARCHAR(64) NOT NULL,
  condition_expr TEXT,
  button_label   VARCHAR(50),
  is_reject      BOOLEAN NOT NULL DEFAULT false,
  allowed_roles  JSONB DEFAULT '[]'::jsonb,
  sort_no        INT DEFAULT 0
);
CREATE INDEX idx_edge_flow_from ON cfg_flow_edge(flow_id, from_node_key);

CREATE TABLE cfg_template (
  id              BIGSERIAL PRIMARY KEY,
  code            VARCHAR(64) NOT NULL UNIQUE,
  name            VARCHAR(100) NOT NULL,
  flow_code       VARCHAR(64) NOT NULL,
  flow_version    INT,
  issue_type_code VARCHAR(64),
  status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cfg_template_field (
  template_id   BIGINT NOT NULL REFERENCES cfg_template(id) ON DELETE CASCADE,
  field_key     VARCHAR(64) NOT NULL,
  default_value JSONB,
  required      BOOLEAN NOT NULL DEFAULT false,
  sort_no       INT DEFAULT 0,
  PRIMARY KEY (template_id, field_key)
);

-- ========== 业务运行 ==========
CREATE TABLE issue (
  id                 BIGSERIAL PRIMARY KEY,
  issue_no           VARCHAR(40) NOT NULL UNIQUE,
  title              VARCHAR(300) NOT NULL,
  template_id        BIGINT REFERENCES cfg_template(id),
  flow_definition_id BIGINT NOT NULL REFERENCES cfg_flow_definition(id),
  current_node_key   VARCHAR(64) NOT NULL,
  status             VARCHAR(20) NOT NULL,
  priority           VARCHAR(10) NOT NULL DEFAULT 'P2',
  product_code       VARCHAR(64),
  issue_type_code    VARCHAR(64),
  creator_id         BIGINT NOT NULL REFERENCES sys_user(id),
  creator_dept_id    BIGINT REFERENCES sys_dept(id),
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  closed_at          TIMESTAMPTZ,
  sla_due_at         TIMESTAMPTZ
);
CREATE INDEX idx_issue_creator ON issue(creator_id);
CREATE INDEX idx_issue_dept ON issue(creator_dept_id);
CREATE INDEX idx_issue_node ON issue(current_node_key, status);
CREATE INDEX idx_issue_created ON issue(created_at DESC);

CREATE TABLE issue_field_value (
  issue_id   BIGINT NOT NULL REFERENCES issue(id) ON DELETE CASCADE,
  field_key  VARCHAR(64) NOT NULL,
  value_json JSONB,
  updated_by BIGINT REFERENCES sys_user(id),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (issue_id, field_key)
);
CREATE INDEX idx_ifv_value ON issue_field_value USING GIN (value_json);

CREATE TABLE issue_task (
  id              BIGSERIAL PRIMARY KEY,
  issue_id        BIGINT NOT NULL REFERENCES issue(id) ON DELETE CASCADE,
  node_key        VARCHAR(64) NOT NULL,
  assignee_id     BIGINT NOT NULL REFERENCES sys_user(id),
  status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  join_type       VARCHAR(10) DEFAULT 'OR',
  claimed_at      TIMESTAMPTZ,
  completed_at    TIMESTAMPTZ,
  sla_due_at      TIMESTAMPTZ,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_task_assignee ON issue_task(assignee_id, status);
CREATE INDEX idx_task_issue ON issue_task(issue_id, status);

CREATE TABLE issue_transition_log (
  id            BIGSERIAL PRIMARY KEY,
  issue_id      BIGINT NOT NULL REFERENCES issue(id) ON DELETE CASCADE,
  from_node_key VARCHAR(64),
  to_node_key   VARCHAR(64) NOT NULL,
  action        VARCHAR(30) NOT NULL,
  operator_id   BIGINT NOT NULL REFERENCES sys_user(id),
  comment       TEXT,
  edge_id       BIGINT REFERENCES cfg_flow_edge(id),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_transition_issue ON issue_transition_log(issue_id, created_at);

CREATE TABLE issue_comment (
  id         BIGSERIAL PRIMARY KEY,
  issue_id   BIGINT NOT NULL REFERENCES issue(id) ON DELETE CASCADE,
  author_id  BIGINT NOT NULL REFERENCES sys_user(id),
  content    TEXT NOT NULL,
  mentions   JSONB DEFAULT '[]'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE issue_attachment (
  id          BIGSERIAL PRIMARY KEY,
  issue_id    BIGINT NOT NULL REFERENCES issue(id) ON DELETE CASCADE,
  uploader_id BIGINT NOT NULL REFERENCES sys_user(id),
  file_name   VARCHAR(255) NOT NULL,
  object_key  VARCHAR(500) NOT NULL,
  mime_type   VARCHAR(100),
  size_bytes  BIGINT NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE issue_audit_log (
  id          BIGSERIAL PRIMARY KEY,
  issue_id    BIGINT NOT NULL REFERENCES issue(id) ON DELETE CASCADE,
  operator_id BIGINT REFERENCES sys_user(id),
  action      VARCHAR(50) NOT NULL,
  detail      JSONB,
  ip          VARCHAR(64),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_issue ON issue_audit_log(issue_id, created_at DESC);

-- ========== 支撑 ==========
CREATE TABLE sys_notification (
  id         BIGSERIAL PRIMARY KEY,
  user_id    BIGINT NOT NULL REFERENCES sys_user(id) ON DELETE CASCADE,
  issue_id   BIGINT REFERENCES issue(id) ON DELETE CASCADE,
  title      VARCHAR(200) NOT NULL,
  content    TEXT,
  read_flag  BOOLEAN NOT NULL DEFAULT false,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_notify_user ON sys_notification(user_id, read_flag);

CREATE TABLE sms_code (
  id         BIGSERIAL PRIMARY KEY,
  phone      VARCHAR(20) NOT NULL,
  code_hash  VARCHAR(128) NOT NULL,
  expires_at TIMESTAMPTZ NOT NULL,
  attempts   INT NOT NULL DEFAULT 0,
  used       BOOLEAN NOT NULL DEFAULT false,
  ip         VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sms_phone ON sms_code(phone, created_at DESC);

CREATE TABLE sys_config (
  config_key   VARCHAR(64) PRIMARY KEY,
  config_value JSONB NOT NULL,
  description  VARCHAR(300),
  updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
