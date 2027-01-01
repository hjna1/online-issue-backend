# online-issue-backend · 网上问题管理系统后端

Java 25 + Spring Boot 4.2.1 + PostgreSQL 18 + Flyway，独立仓库、独立部署到 Render Free Docker。

## 本地启动

```bash
# 1. 准备 PostgreSQL 18，创建数据库 online_issue
# 2. 配置环境变量（不要提交 .env；application.yml 有本地默认值，仅供开发，改密后必须覆盖）
export DATABASE_URL=jdbc:postgresql://localhost:5432/online_issue
export DB_USERNAME=postgres
export DB_PASSWORD=你的密码
export JWT_SECRET=至少32位的随机字符串
export APP_CORS_ALLOWED_ORIGINS=http://localhost:5173,https://online-issue.pages.dev

# 3. 运行（需要 JDK 25 + Maven 3.9+）
mvn verify
mvn spring-boot:run
```

Flyway 在启动时自动执行 `src/main/resources/db/migration/` 下的迁移脚本。

## 质量门禁

```bash
mvn spotless:apply   # 自动格式化
mvn verify           # Spotless + Checkstyle + 单测 + JaCoCo + SpotBugs
```

实测（2027-01-01，JDK 25.0.2 + Maven 3.9.11）：`mvn verify` **BUILD SUCCESS** —— 53 个 JUnit 6 单测全绿、Checkstyle 0 违规、SpotBugs 0 告警、JaCoCo 行覆盖 41%（一期门槛 30%）。

### 本机没有 JDK 25 / Maven 时

仓库不依赖系统安装，可用便携工具链（示例路径）：

```bash
export JAVA_HOME=C:/Users/Administrator/.workbuddy/tools/jdk-25.0.2
C:/Users/Administrator/.workbuddy/tools/apache-maven-3.9.11/bin/mvn -B -ntp verify
```

### 配置里两处不能删

- **Surefire `argLine`**：`@{argLine} -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true`。JDK 21+ 默认禁止运行时挂 Agent，缺了 Mockito 5 会报 `Could not initialize inline Byte Buddy mock maker`；`@{argLine}` 还必须保留，否则 JaCoCo agent 参数被覆盖。
- **`spotbugs-exclude.xml`**：只按类族精确排除（Spring 注入的 Bean 协作者 / `@ConfigurationProperties` / 模型 record），每条带原因与复核日期，禁止整包排除。

## 已实现范围（首版）

- 认证：`JwtService`（HMAC-SHA256 自实现，零第三方 JWT）、账号密码登录（一期启用）、短信/微信登录为预留接口（`SmsSender`/`WeChatOAuthClient`，未启用返回 `50101`）
- 三层权限：权限码（`PermissionService`）+ 行级数据范围（`@DataScope` + `DataScopeSql`）+ 节点处理人/角色/字段读写必填（`NodePermissionValidator`）
- 流程引擎：元数据驱动、不可变流程版本快照；`FlowRepository` 加载/草稿复制/草稿保存、`FlowValidator` 发布校验、`ExpressionEvaluator` 受限表达式（仅 `field ==/!= 'value'`，fail-closed）
- 业务接口：问题（建单/列表/详情/流转/退回/转派/字段值）、配置（字段库/字典/流程/模板）、看板、系统、元数据（`/api/meta/form`、`/api/meta/users`）
- 统一返回 `{ code, message, data, traceId }`；`GlobalExceptionHandler` 统一异常映射

## 尚未验证

- 本机无 PostgreSQL / Docker，**未做真库启动与接口冒烟**。有库环境请按下面顺序冒烟：
  1. `createdb online_issue`，配好 `DATABASE_URL/DB_USERNAME/DB_PASSWORD/JWT_SECRET`
  2. `mvn spring-boot:run`，确认 Flyway 迁移与 `/actuator/health` 正常
  3. `POST /api/auth/password/login` 取 token → `GET /api/meta/form` → `POST /api/issues` → `GET /api/issues/{id}` → `POST /api/issues/{id}/transition`
- DB 集成测试（Testcontainers）未落地，覆盖率门槛暂按 30%，补齐后上调至 60%（`security`/`workflow` ≥ 80%）
- 附件上传/下载、导出 Excel、站内信、评论、操作日志、流程版本 diff 为骨架或未接通

## 接口与文档

- 统一返回：`{ code, message, data, traceId }`
- OpenAPI：`/v3/api-docs`（如启用 springdoc）
- 详细设计见工作区 `网上问题管理系统-详细需求与技术设计文档.md` 第 7 章（接口清单）、第 13.4 节（落地情况）

CI 配置见 `.github/workflows/ci.yml`，规则见 `checkstyle.xml`、`spotbugs-exclude.xml`、`pom-quality-plugins.xml`。
