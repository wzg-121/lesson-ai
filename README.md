# lesson-ai：教案文件上传 + AI 辅助解析模块

## 1. 项目目标与业务场景

AI 教育平台需要一个后端模块，承载「教师上传教案文件 → 平台异步解析成结构化信息 → 前端展示」这条链路。

本模块负责其中三段：

1. **接收并保存文件**：只收 PDF / DOC / DOCX，单文件上限 50MB，落本地目录，元信息入库。
2. **异步解析**：调用解析能力（当前为 mock provider，接口与真实模型一致）把教案变成「标题 / 年级 / 学科 / 教学目标 / 关键词 / 摘要」六个结构化字段。
3. **状态与结果查询**：文件状态在 `PENDING → PARSING → SUCCESS/FAILED` 之间流转，前端靠状态接口轮询，结果接口按状态返回不同内容。

设计上刻意把「解析能力」抽成 provider 接口：现在跑 mock，拿到真实模型 Key 后只加一个实现类、改一行配置就能切换，业务代码不动。

## 2. 技术栈

| 层次 | 选型 | 版本 |
| --- | --- | --- |
| 语言 | Java | 17（Temurin 17.0.21.1） |
| 框架 | Spring Boot | 3.3.5 |
| Web | Spring MVC | 随 Boot |
| 持久层 | Spring Data JPA (Hibernate 6) | 随 Boot |
| 数据库 | MySQL | 5.7（本机实例，端口 3307） |
| 构建 | Maven | 3.9.9 |
| 文件存储 | 本地目录 | `./storage` |
| 日志 | SLF4J + Logback | 随 Boot |

不使用 Lombok，实体与 DTO 手写 getter/setter 与 record，避免评审机器上因注解处理器未开启导致编译失败。

## 3. 快速启动

### 3.1 环境要求

- JDK 17 或 21（本项目按 17 编译）
- Maven 3.9+
- MySQL 5.7 或 8.0，可用账号需有建库建表权限

### 3.2 建库建表

```bash
mysql -h 127.0.0.1 -P 3307 -u root -p < sql/schema.sql
```

脚本会创建 `lesson_ai` 库和两张表，可重复执行（内含 `DROP TABLE IF EXISTS`，**注意会清空数据**）。

### 3.3 配置

数据库连接在 `src/main/resources/application.yml`，默认值：

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3307/lesson_ai?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=Asia/Shanghai
    username: ${DB_USER:root}
    password: ${DB_PASSWORD:change-me}
```

两种方式覆盖：

- 改 yml 里的默认值；
- 用环境变量，不改代码：

```cmd
set DB_USER=root
set DB_PASSWORD=你的密码
```

### 3.4 启动

本机系统 `JAVA_HOME` 指向的是 Java 8，直接 `mvn spring-boot:run` 会编译失败。项目根目录提供了 `run.cmd`，只在当前窗口临时切换 JDK 17，不影响系统环境：

```cmd
run.cmd
```

等价的手动方式：

```cmd
set JAVA_HOME=D:\Tools\Java\jdk-17.0.21.1+2
set PATH=%JAVA_HOME%\bin;%PATH%
mvn spring-boot:run
```

打包成 jar 单独运行：

```cmd
mvn -DskipTests package
java -jar target/lesson-ai-0.0.1-SNAPSHOT.jar
```

启动后服务监听 `http://localhost:8080`。

### 3.5 用 IDEA 打开

1. `File → Open` 选择项目根目录的 `pom.xml`；
2. `File → Project Structure → Project SDK` 选 JDK 17；
3. `Settings → Build Tools → Maven → Importing → JDK for importer` 也选 17。

## 4. 数据库设计

### 4.1 表结构

完整 DDL 见 [`sql/schema.sql`](sql/schema.sql)。核心字段：

**lesson_file（文件基础信息）**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK | 主键，自增 |
| original_name | VARCHAR(255) | 用户上传时的原始文件名，含中文 |
| stored_path | VARCHAR(512) | 落盘相对路径 `yyyyMM/uuid.ext` |
| file_type | VARCHAR(16) | PDF / DOC / DOCX（大写） |
| file_size | BIGINT | 字节数 |
| uploader | VARCHAR(64) | 上传人 |
| status | VARCHAR(16) | PENDING / PARSING / SUCCESS / FAILED |
| created_at / updated_at | DATETIME | 时间戳 |

索引：`idx_status`（按状态筛列表）、`idx_uploader`、`idx_created_at`。

**lesson_parse_result（解析结果）**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| file_id | BIGINT | 关联 lesson_file.id，**唯一索引** |
| title / grade / subject | VARCHAR | 标题、年级、学科 |
| objectives | TEXT | 教学目标，JSON 数组字符串 |
| keywords | VARCHAR(512) | 关键词，逗号分隔 |
| summary | TEXT | 摘要 |
| model_name | VARCHAR(64) | 例如 `mock-v1` |
| is_mock | TINYINT(1) | 1=mock，0=真实模型 |
| cost_ms | INT | 解析耗时 |
| error_msg | VARCHAR(1000) | 失败原因 |

### 4.2 状态机

```
PENDING ──parse──> PARSING ──成功──> SUCCESS
                      └────失败────> FAILED ──parse──> PARSING（允许重试）
```

- `SUCCESS` 不允许再次解析，返回 409；
- `FAILED` 允许重试，重试用例见自测记录第 3 条。

### 4.3 三个关键设计

1. **`file_id` 唯一索引**：一个文件只允许一条结果。重试时走 `UPDATE` 而不是插入新行，避免结果表膨胀，也避免前端拿到多条结果无法判断哪条有效。
2. **状态 CAS 更新**：`UPDATE lesson_file SET status='PARSING' WHERE id=? AND status IN ('PENDING','FAILED')`，用受影响行数判断是否抢到解析权。连点两次「解析」不会跑两遍，也不需要分布式锁。
3. **解析结果与文件状态同事务**：写结果、改状态必须同时成功或同时失败，否则会出现「状态 SUCCESS 但查不到结果」的脏数据。实现见 `ParseTaskExecutor` 里的 `TransactionTemplate`。

## 5. 接口说明

统一响应体：

```json
{ "code": 0, "message": "ok", "data": { } }
```

`code=0` 为成功；非 0 见下表。HTTP 状态码同时给出，便于前端拦截器处理。

| code | HTTP | 含义 |
| --- | --- | --- |
| 0 | 200/202 | 成功 |
| 40000 | 400 | 请求参数不合法（含 page/size 越界、未知状态） |
| 40001 | 400 | 文件格式不支持，或文件头与扩展名不符 |
| 40002 | 400 | 文件超过 50MB |
| 40003 | 400 | 上传空文件 |
| 40401 | 404 | 文件不存在 |
| 40901 | 409 | 当前状态不允许解析 |
| 50001 | 500 | 解析失败（状态成功但结果缺失） |
| 50000 | 500 | 未预期异常 |

### 5.1 上传文件

`POST /api/files/upload`，`multipart/form-data`

| 参数 | 必填 | 说明 |
| --- | --- | --- |
| file | 是 | PDF/DOC/DOCX，≤50MB |
| uploader | 否 | 上传人，缺省 `anonymous` |

```bash
curl -F "file=@教案-三年级数学.pdf" -F "uploader=wzg" http://localhost:8080/api/files/upload
```

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "fileId": 1,
    "originalName": "教案-三年级数学.pdf",
    "fileType": "PDF",
    "fileSize": 284113,
    "uploader": "wzg",
    "status": "PENDING",
    "createdAt": "2026-12-03T18:20:11"
  }
}
```

### 5.2 文件列表

`GET /api/files?page=0&size=20&status=SUCCESS`

`page` 从 0 开始，`size` 取值 1–100，`status` 可选。

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "page": 0,
    "size": 20,
    "total": 3,
    "items": [
      { "fileId": 3, "originalName": "教案-初二物理.docx", "status": "SUCCESS" }
    ]
  }
}
```

（上面 items 只示意了一个字段子集，实际返回 `FileDetail` 全部字段。）

### 5.3 文件详情

`GET /api/files/{id}` → 返回 5.1 中 `UploadResult` 的字段 + `updatedAt`。

### 5.4 文件状态

`GET /api/files/{id}/status`

```json
{ "code": 0, "message": "ok", "data": { "id": 1, "status": "PARSING", "updatedAt": "2026-12-03T18:20:15" } }
```

### 5.5 触发解析

`POST /api/files/{id}/parse`，无请求体。返回 **202 Accepted**：

```json
{
  "code": 0,
  "message": "ok",
  "data": { "fileId": 1, "status": "PARSING", "message": "已提交解析任务，请轮询 GET /api/files/1/status" }
}
```

状态不符（已在解析中 / 已成功）返回 409 / `code=40901`。

### 5.6 解析结果

`GET /api/files/{id}/parse-result`，三种形态：

未完成（PENDING / PARSING）：

```json
{ "code": 0, "message": "ok", "data": { "fileId": 1, "status": "PARSING", "message": "解析中，请稍后查询" } }
```

失败：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "fileId": 2,
    "status": "FAILED",
    "message": "解析失败",
    "errorMsg": "mock 解析失败：文件名包含失败关键字 [fail]，模拟模型无法识别教案内容",
    "updatedAt": "2026-12-03T18:22:40"
  }
}
```

成功：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "fileId": 1,
    "status": "SUCCESS",
    "message": "解析成功",
    "title": "教案-三年级数学",
    "grade": "三年级",
    "subject": "数学",
    "objectives": [
      "知识与技能：理解三年级数学本节课的核心概念与基本方法",
      "过程与方法：通过案例与练习，掌握数学问题的分析与求解步骤",
      "情感态度：培养主动探究与规范表达的习惯"
    ],
    "keywords": ["数学", "三年级", "教案"],
    "summary": "该教案文件约 277 KB，学科为数学，适用三年级。mock 解析器依据文件名与文件元信息推断上述字段……",
    "modelName": "mock-v1",
    "mock": true,
    "costMs": 1432
  }
}
```

## 6. 自测记录

**自测环境**：Windows 10 + JDK 17.0.21.1（Temurin）+ Maven 3.9.9 + MySQL 5.7.32（端口 3307），服务启动耗时 5.45s。测试文件放在 `fixtures/` 下。

### 6.1 正常上传（PDF）

```bash
curl -X POST -F "file=@fixtures/教案-三年级数学.pdf" -F "uploader=wzg" \
  http://localhost:8080/api/files/upload
```

```json
{"code":0,"message":"ok","data":{"fileId":1,"originalName":"教案-三年级数学.pdf",
 "fileType":"PDF","fileSize":9,"uploader":"wzg","status":"PENDING",
 "createdAt":"2026-12-03T18:36:23"}}
```

HTTP 200；中文文件名完整保留；落盘路径 `storage/202612/44909fb72ada49ccad0864c5be22b37d.pdf`（UUID 重命名，原文件名存库）。

### 6.2 文件格式错误（.txt）

```bash
curl -X POST -F "file=@fixtures/说明.txt" -F "uploader=wzg" \
  http://localhost:8080/api/files/upload
```

```json
{"code":40001,"message":"文件格式不受支持：.txt。当前仅接收 PDF、DOC、DOCX 三种格式，请转换后重新上传","data":null}
```

HTTP 400，未产生任何数据库记录。

同时验证了「改后缀」绕过：把 `.txt` 复制成 `.pdf` 再上传，扩展名检查通过，但被文件头魔数拦下：

```json
{"code":40001,"message":"文件内容与扩展名 .pdf 不匹配，可能被改过后缀","data":null}
```

这两条是 `FileService` 里「扩展名白名单」和「魔术数字校验」两层过滤各自生效的结果：前者挡明显不合法的后缀，后者挡改名伪装。

### 6.3 解析成功（PDF）

```bash
curl -X POST http://localhost:8080/api/files/1/parse      # HTTP 202
```

```json
{"code":0,"message":"ok","data":{"fileId":1,"status":"PARSING",
 "message":"已提交解析任务，请轮询 GET /api/files/1/status"}}
```

轮询状态（约 1.3 秒后）：

```json
{"code":0,"message":"ok","data":{"id":1,"status":"SUCCESS","updatedAt":"2026-12-03T18:36:31"}}
```

取结果：

```json
{"code":0,"message":"ok","data":{"fileId":1,"status":"SUCCESS","message":"解析成功",
 "title":"教案-三年级数学","grade":"三年级","subject":"数学",
 "objectives":["知识与技能：理解三年级数学本节课的核心概念与基本方法",
               "过程与方法：通过案例与练习，掌握数学问题的分析与求解步骤",
               "情感态度：培养主动探究与规范表达的习惯"],
 "keywords":["数学","三年级","教案","三年级数学"],
 "summary":"该教案文件约 1 KB，学科为数学，适用三年级。mock 解析器依据文件名与文件元信息推断上述字段……",
 "modelName":"mock-v1","mock":true,"costMs":1260}}
```

年级、学科不是写死的，是从文件名 `教案-三年级数学.pdf` 里抽出来的。

> 注：首次记录时该文件为 `fileId=1`、耗时 1260ms。6.8 把 mock 延迟调到 3000–4000ms 之后，同一用例由本人再次复现，`fileId=6`，约 4 秒后转为 `SUCCESS`，状态流转与字段抽取结果一致。

### 6.4 解析失败（文件名含失败关键字）

```bash
curl -X POST -F "file=@fixtures/fail-教案.pdf" -F "uploader=wzg" \
  http://localhost:8080/api/files/upload          # fileId=2
curl -X POST http://localhost:8080/api/files/2/parse
```

```json
{"code":0,"message":"ok","data":{"fileId":2,"status":"FAILED","message":"解析失败",
 "errorMsg":"mock 解析失败：文件名包含失败关键字 [fail]，模拟模型无法识别教案内容",
 "updatedAt":"2026-12-03T18:36:51"}}
```

状态正确落到 `FAILED`，失败原因写入 `lesson_parse_result.error_msg`，`cost_ms=1667`。

### 6.5 解析成功（DOCX）

`教案-初二物理.docx` → `fileId=3`，返回 `grade":"初二"`、`subject":"物理"`、`costMs:999`，`fileType` 落库为 `DOCX`。说明 DOCX 分支、ZIP 文件头校验都正常。

### 6.6 边界用例

| 场景 | 请求 | 实际返回 |
| --- | --- | --- |
| 重复解析已成功的文件 | `POST /api/files/1/parse` | HTTP 409，`code=40901`，`文件已解析成功，无需重复解析` |
| 查询不存在的文件 | `GET /api/files/999/status` | HTTP 404，`code=40401`，`文件不存在: id=999` |
| 分页列表 | `GET /api/files?page=0&size=10` | HTTP 200，`total=3`，按 id 倒序 |

### 6.7 数据库核对

```sql
SELECT id, original_name, file_type, status, stored_path FROM lesson_file;
SELECT file_id, title, grade, subject, model_name, is_mock, cost_ms, error_msg FROM lesson_parse_result;
```

```
id  original_name        file_type  status   stored_path
1   教案-三年级数学.pdf    PDF        SUCCESS  202612/44909fb72ada49ccad0864c5be22b37d.pdf
2   fail-教案.pdf         PDF        FAILED   202612/62b9059ed4974c1180a1d19c862a4401.pdf
3   教案-初二物理.docx      DOCX       SUCCESS  202612/f81e0c18b0494f7e930a2da6e5394a3a.docx

file_id  title          grade  subject  model_name  is_mock  cost_ms  error_msg
1        教案-三年级数学  三年级  数学     mock-v1     1        1260     NULL
3        教案-初二物理     初二    物理     mock-v1     1        999      NULL
2        NULL           NULL   NULL     mock-v1     1        1667     mock 解析失败：文件名包含失败关键字 [fail]……
```

三个文件三条结果，一一对应，没有重复行 —— 唯一索引和「重试走 UPDATE」的设计生效。

### 6.8 观察中间态：把 mock 延迟调大后看 PARSING

为了确认「接口秒回 202 但解析真在后台跑」，把 `application.yml` 里的 `lesson.ai.mock.min-delay-ms` 从 `800` 调到 `3000`（`max-delay-ms` 同步改为 `4000`），重新打包启动，用一个含 `fail` 的新文件再跑一遍，并在触发后按时间点轮询：

```
fileId=4  status=PENDING                        ← 上传完成
POST /parse  → 202 PARSING                      ← 接口立即返回
T+0.3s  GET /status  → "status":"PARSING"
T+2s    GET /status  → "status":"PARSING"        ← 中间态稳定可见
T+5s    GET /status  → "status":"FAILED"         ← 3~4 秒延迟结束后落库
```

结论有三条：

1. `POST /parse` 是**非阻塞**的，返回 202 时解析还没开始跑，说明 `@Async` 真的切到了 `parseExecutor` 线程池；
2. `PARSING` 是一个**可观测的真实中间态**，不是接口里临时拼的字符串；
3. 延迟区间结束、异常抛出后，状态才由 `ParseTaskExecutor` 的 `persistFailure` 改写成 `FAILED`。

把延迟改回去只需把这两个值还原为 `800` / `2000`，无需改任何代码。

## 7. AI 工具使用说明

### 7.1 使用了哪些工具

| 工具 | 是否使用 | 用途 |
| --- | --- | --- |
| 豆包（办公任务 / 本地电脑模式） | 是 | 主力工具，具备本机文件读写与命令执行能力，负责代码生成、环境安装、打包启动与接口调用 |
| ChatGPT | 是 | 方案讨论与思路对比：接口分层怎么切、状态字段怎么设计、异常码怎么归类的方案取舍，以及报错信息的排查思路；不直接产出工程代码 |
| Coze | 否 | 本次未使用 |

三个 AI 工具的角色是分工而非替代：豆包负责「落到本机、能跑起来」的那一层（生成文件、装 JDK 与 Maven、建库、起服务、跑命令）；ChatGPT 负责「动手前先想清楚」的那一层（设计取舍、方案对比、排错方向）；最终的技术判断、修改决定和验收由本人做出。

### 7.2 AI 具体完成了什么

1. **工程骨架**：`pom.xml`（Spring Boot 3.3.5 / Java 17 / JPA / MySQL 驱动）、分层目录、`application.yml`、`.gitignore`、`run.cmd`。
2. **数据层**：`LessonFile`、`LessonParseResult` 实体、两个 JPA 仓库（含状态 CAS 更新语句）、`sql/schema.sql`。
3. **业务层**：`StorageService`（UUID 落盘 + 路径穿越校验）、`FileService`（扩展名白名单 + 文件头魔数校验 + 50MB 限制）、`ParseService`（状态机与派发）、`ParseTaskExecutor`（异步执行 + `TransactionTemplate` 编程式事务）。
4. **接口层**：`FileController` 六个接口、统一响应体 `ApiResponse`、错误码枚举、`@RestControllerAdvice` 全局异常处理。
5. **解析能力抽象**：`LessonParseProvider` 接口 + `MockLessonParseProvider`（结果由文件名与文件大小推导，不是写死的固定值）。
6. **环境与验证**：安装 JDK 17 与 Maven、建库建表、启动服务，并执行第 6 节中 6.1、6.4–6.8 的用例、记录原始返回（6.2、6.3 由本人独立执行，见 7.3）。
7. **文档**：本文 README 初稿。

### 7.3 哪些由本人检查和修改

本人对 AI 产出的代码做了逐项复核与修改确认，具体如下：

**本人复核并确认理解的三处设计**

1. `ParseService.trigger` 的状态 CAS 更新：为什么用一条带 `status IN ('PENDING','FAILED')` 的 UPDATE 而不是「先查再改」，以及为什么用受影响行数 `== 0` 返回 409；
2. `ParseTaskExecutor` 为何独立成类、事务为何用 `TransactionTemplate` 而非 `@Transactional`（`@Async` / `@Transactional` 在类内自调用时都因绕过代理而静默失效）；
3. `LessonParseProvider` 抽象 + `@ConditionalOnProperty` 的可替换设计，以及 mock 的输出为何由文件名正则与文件大小推导、不是写死常量。

**本人提出并确认的两处修改**

| 修改点 | 文件 | 内容 |
| --- | --- | --- |
| mock 解析延迟 | `src/main/resources/application.yml` | `min-delay-ms` 800 → 3000、`max-delay-ms` 2000 → 4000，用于观察 `PARSING` 中间态（见 6.8） |
| 文件格式错误提示 | `src/main/java/com/example/lessonai/service/FileService.java` | 提示文案改为「文件格式不受支持：.xxx。当前仅接收 PDF、DOC、DOCX 三种格式，请转换后重新上传」，并同步更新本文 6.2 |

**分工说明**

- 代码由豆包生成；环境安装、打包与接口调用在其协助下于本机执行；
- 需求确认、上述三处设计的复核、两处修改的确定，以及全部自测结果的核对与验收由本人完成；
- 其中 **6.2 与 6.3 两条用例由本人在本机独立执行**：6.2 上传 `fixtures/说明.txt` 触发 `code=40001`，核对新提示文案；6.3 上传 `fixtures/教案-三年级数学.pdf` 拿到 `fileId=6`，调用 `POST /parse` 得到 `PARSING`，随后轮询 `/status` 直至 `"status":"SUCCESS"`（`updatedAt 18:59:40`），完整走通一次状态流转；
- 本人对提交内容负责，仓库中不存在本人无法解释的代码块。

## 8. 排错记录

### 8.1 `mvn` 下载依赖失败：PKIX path building failed

**现象**：项目刚拉下来，直接 `mvn compile`：

```
[ERROR] Plugin org.apache.maven.plugins:maven-clean-plugin:3.3.2 or one of its dependencies could not be resolved:
[ERROR] Could not transfer artifact ... : sun.security.validator.ValidatorException:
        PKIX path building failed: sun.security.provider.certpath.SunCertPathBuilderException:
        unable to find valid certification path to requested target
```

**定位**：Maven 本身能跑（`mvn -v` 正常），失败点全在「从 repo.maven.apache.org 下载」这一步，说明网络通、是 TLS 握手阶段被拒。`java -version` 一看：`1.8.0_131`，2017 年的 JDK 8 早期版本，内置根证书库太旧，校验不了 Maven 中央仓库现在的证书链。

**解决**：把 Maven 用的 JDK 换成 17。本机系统 `JAVA_HOME` 还指向 Java 8（别的 Java 8 项目要用），所以不动系统变量，只在项目里加 `run.cmd`，启动时在当前窗口临时覆盖：

```cmd
set "JAVA_HOME=D:\Tools\Java\jdk-17.0.21.1+2"
set "PATH=%JAVA_HOME%\bin;%MAVEN_HOME%\bin;%PATH%"
```

换完后 `mvn -B -DskipTests package` 一次通过。

### 8.2 换了 JDK 仍报同样的错：增量编译掩盖问题

**现象**：切到 JDK 17 编译过一次之后，把 `JAVA_HOME` 改回 Java 8 再跑 `mvn compile`，居然还是 `BUILD SUCCESS`。

**定位**：`target/classes` 已经是最新的，Maven 判定「无需重新编译」，直接跳过 javac。也就是说这次构建根本没调用编译器，JDK 版本错误被静默吞掉了。

**解决**：验证 JDK 切换必须 `mvn clean`，先清掉 `target` 再编译，才能暴露真实问题。这条也提醒自己：**看到 BUILD SUCCESS 不等于代码编译过**，要看日志里有没有 `Compiling N source files`。

## 9. 目录结构

```
lesson-ai/
├── pom.xml
├── run.cmd                       # 临时切 JDK 17 并启动
├── sql/schema.sql                # 建库建表
└── src/main/java/com/example/lessonai/
    ├── LessonAiApplication.java  # 启动类，开启 @EnableAsync
    ├── common/                   # 统一响应、错误码、业务异常、全局异常处理
    ├── config/                   # 存储配置、解析线程池
    ├── entity/                   # LessonFile / LessonParseResult / FileStatus
    ├── repository/               # JPA 仓库，含状态 CAS 更新
    ├── dto/                      # 对外视图对象（record）
    ├── service/                  # FileService / StorageService / ParseService / ParseTaskExecutor
    ├── controller/               # FileController
    └── ai/                       # LessonParseProvider 抽象 + Mock 实现
```

## 10. 已知限制与后续演进

- `uploader` 目前由请求参数传入，未做鉴权；接入登录态后改为从 Token/Session 取，接口签名不变。
- 解析是进程内异步（线程池），进程重启会丢失 PARSING 中的任务。生产上应改为消息队列 + 任务表，并加超时补偿把卡住的 PARSING 重置为 FAILED。
- mock provider 只读文件名与文件大小，不解析正文；真实实现需要接文档解析（PDFBox / POI）+ 大模型抽取。
- 未做文件删除与结果导出接口。
