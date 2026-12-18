# 教师管理模块说明

> 范围：`studentmanager` 教师管理模块，包含 REST 接口 `/api/teachers/**`、旧版页面链路 `/teacher/**`、
> `s_teacher` 相关数据与缓存失效、`TeacherApiTests` 回归测试。
> 角色编码：`1` 管理员、`2` 学生、`3` 教师。

## 1. 模块结构

教师模块保留两条链路：前端页面仍走旧版 Controller（EasyUI/H-ui 风格的 `teacherList.html` 已改写为原生 JS），
新功能（筛选组合、授课课程、导入导出）由 REST 接口提供，两条链路共用同一张表与同一套业务规则。

| 层次 | REST 实现（主路径） | 旧版页面实现（兼容路径） |
|---|---|---|
| Controller | `api/teacher/controller/TeacherApiController` | `controller/TeacherController` |
| Service | `api/teacher/service/TeacherApiService(Impl)` | `service/TeacherService`、`service/Impl/TeacherServiceImpl` |
| Mapper | `TeacherApiMapper` + `mapper/TeacherApiMapper.xml` | `TeacherMapper` + `mapper/TeacherMapper.xml` |
| DTO / VO | `TeacherCreateRequest`、`TeacherUpdateRequest`、`TeacherVO`、`TeacherCourseVO`、`TeacherImportResult` | `domain/Teacher` |
| 页面 | - | `templates/teacher/teacherList.html`（列表、新增/编辑抽屉、删除、课程弹窗、导入导出） |
| 缓存 | `ClazzDetailCache`、`CourseDetailCache` | `ClazzDetailCache` |

REST 控制器类上标注 `@RequireRole({"1", "3"})`，由 `common/AuthInterceptor` 统一校验登录态与角色，
未登录写 401、角色不符写 403，均返回 `ApiResponse` JSON。

## 2. 数据模型

### 2.1 主表 `s_teacher`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | int，自增 | 主键（与 `sn` 组成复合主键） |
| `sn` | varchar(32) | 工号，新增时由 `SnGenerateUtil`/服务端按时间戳生成 |
| `username` | varchar(32) | 姓名，同时作为登录账号 |
| `password` | varchar(32) | 登录密码，明文（历史设计） |
| `college_id` | int | 所属学院，外键 → `s_college.id` |
| `sex` | varchar(5) | 性别，默认「男」 |
| `mobile` | varchar(12) | 电话，教师列表页限制 11 位手机号 |
| `qq` | varchar(18) | QQ |
| `title` | varchar(16) | 职称：助教 / 讲师 / 副教授 / 教授 |
| `education` | varchar(16) | 学历：专科 / 本科 / 硕士 / 博士 |
| `photo` | varchar(255) | 头像文件名，文件存放在上传目录 |

### 2.2 关联关系

- `s_college`：`s_teacher.college_id` → `s_college.id`（`teacher_college_foreign`），学院删除受外键限制。
- `s_clazz.head_teacher_id` → `s_teacher.id`（`fk_clazz_head_teacher`，`ON DELETE SET NULL`），
  且 `uk_clazz_head_teacher` 唯一键保证「一个班级只有一个班主任」。
- `s_course.teacher_id` → `s_teacher.id`（`course_teacher_foreign`），教师删除前必须先处理授课课程。

## 3. 接口清单

### 3.1 REST 接口（`/api/teachers`）

| 方法 | 路径 | 角色 | 说明 |
|---|---|---|---|
| GET | `/api/teachers` | 1/3 | 分页列表，支持 `page`、`size`、`name`（姓名模糊）、`collegeId`、`title`、`education`；`size` 上限 100 |
| GET | `/api/teachers/{id}` | 1/3 | 教师详情，含学院名、班主任班级、`courseCount` |
| POST | `/api/teachers` | 1/3 | 新增，校验学院存在、职称/学历字典；返回 201 |
| PUT | `/api/teachers/{id}` | 1/3 | 修改，密码留空表示不修改；驱逐班级详情缓存 |
| DELETE | `/api/teachers/{id}?force=` | 1 | 删除；存在授课课程时需 `force=true` 级联清理，返回 204 |
| PUT | `/api/teachers/{id}/head-class?clazzId=` | 1 | 设置班主任，校验同学院、一师一班、一班一师 |
| DELETE | `/api/teachers/{id}/head-class` | 1 | 解除班主任 |
| GET | `/api/teachers/{id}/courses` | 1/3 | 该教师授课课程，含实际选课人数 `studentCount` |
| GET | `/api/teachers/export` | 1 | 按列表同款条件导出 xlsx（8 列） |
| POST | `/api/teachers/import` | 1 | 上传 xlsx 批量导入，逐行校验并返回失败明细 |

### 3.2 旧版页面接口（`/teacher`）

| 方法 | 路径 | 角色 | 说明 |
|---|---|---|---|
| GET | `/teacher/teacher_list` | 1/3 | 渲染 `teacher/teacherList` |
| POST | `/teacher/getTeacherList` | 1/3 | 列表数据 `{total, rows}`，教师仅可见本人 |
| POST | `/teacher/addTeacher` | 1 | 新增教师（含照片上传），校验学院存在与职称/学历字典 |
| POST | `/teacher/editTeacher` | 1 | 修改教师（含照片替换），任用同款校验 |
| POST | `/teacher/deleteTeacher` | 1 | 批量删除，先删照片文件再删记录 |

## 4. 业务规则

1. **学院必填且必须存在**：`collegeId <= 0` 视为未选择；REST 层 `countCollegeById` 与旧版 Controller 均在写库前校验，
   不存在时返回「所属学院不存在」（旧版为 `AjaxResult.success=false`）。
2. **工号唯一**：新增时按毫秒时间戳生成 `T` 前缀工号，同毫秒冲突则追加序号；
   导入填写工号时逐行校验重复（提示「工号已存在」），存量库另有唯一键迁移脚本。
3. **职称/学历字典**：职称仅 助教/讲师/副教授/教授，学历仅 专科/本科/硕士/博士；空值放行，
   非法值分别提示「职称不合法」「学历不合法」（REST 层文案为「职称只能为助教、讲师、副教授或教授」等）。
4. **班主任一师一班且必须同学院**：设置前校验班级存在、教师与班级的 `college_id` 一致（否则 409），
   教师已带其他班级、或班级已有其他班主任时均拒绝。
5. **删除保护**：存在授课课程时非 `force` 删除返回 409；`force=true` 在同一事务内依次删除
   成绩 → 选课 → 考勤 → 课程，再删教师；班主任字段由外键 `ON DELETE SET NULL` 置空。
6. **导入逐行校验**：姓名必填、学院必须存在、职称/学历字典、电话 ≤ 12 位、QQ ≤ 18 位、工号不重复，
   失败行不入库，最多回显 20 条明细（`第N行：原因`，行号与 Excel 一致）；性别非「女」统一按「男」入库，密码默认 123456。
7. **分页收敛**：`page < 1` 归一为 1，`size` 收敛到 1–100，默认 10，`countPage` 与 `queryPage` 复用同一段 `<if>` 条件。

## 5. 缓存失效点

| 触发操作 | 驱逐内容 | 原因 |
|---|---|---|
| 修改教师（REST `PUT` / 旧版 `editTeacher`） | 班级详情（REST 精确驱逐该教师所带班级；旧版整体清空） | 班级详情含 `headTeacherName`，教师姓名/信息变化需同步 |
| 删除教师（REST / 旧版批量删除） | 班级详情 | 外键置空班主任，班级详情中的班主任信息失效 |
| `force` 删除教师 | 课程详情全量（`CourseDetailCache.evictAll`） | 级联删除了该教师的课程 |
| 设置/解除班主任 | 对应班级详情 | 班级详情的 `headTeacherName`/`headTeacherId` 变化 |
| 其余教师字段（电话、QQ、职称、学历等） | 无需驱逐 | 列表与详情未走缓存 |

缓存失效统一收口在 `ClazzDetailCache` / `CourseDetailCache`：先立即驱逐一次（保证同事务可见），
若处于事务中再注册 `afterCommit` 驱逐一次，缓存异常只记录告警（Redis 故障降级）。

## 6. 测试覆盖

`TeacherApiTests`（`@SpringBootTest` + MockMvc + `@Transactional` 回滚，测试数据带时间戳后缀）现有 12 个用例：

| # | 用例 | 覆盖点 |
|---|---|---|
| 1 | 列表组合筛选 | 姓名 + 学院 + 职称 + 学历同时生效 |
| 2 | 组合筛选无匹配 | 返回 `total=0`、空数组 |
| 3 | 筛选分页 | `countPage` 与 `queryPage` 条件一致，翻页稳定 |
| 4 | 非法职称/学历筛选 | 返回空列表而不是 500 |
| 5 | 旧版列表筛选 | `/teacher/getTeacherList` 支持职称与学历 |
| 6 | 授课课程列表 | `studentCount` 与 `s_selected_course` 实际条数一致 |
| 7 | 教师不存在 | `/courses` 返回 404「教师不存在」 |
| 8 | 导出 xlsx | 表头 8 列、筛选结果正确 |
| 9 | 导出无数据 | 仅输出表头 |
| 10 | 导入合法行 | 空行跳过、非法性别按「男」、自动生成工号 |
| 11 | 导入逐行报错 | 7 类错误带行号且失败行不入库 |
| 12 | 权限矩阵 | 未登录 401；教师可查不可删/导入/导出（403） |

本轮交付继续追加 4 个用例：旧版新增学院不存在被拒、旧版职称非法被拒、旧版编辑学院不存在被拒、
详情 `courseCount` 与 `s_course` 实际条数一致，合计 16 个用例。

## 7. 已知限制

- 密码仍为明文存储，与历史登录逻辑保持一致，未在本轮改造。
- 旧版 `addTeacher` 末尾存在历史遗留的 `ajaxResult.setSuccess(true)`，与新增校验结果无冲突但会掩盖异常分支返回值，
  后续统一旧版返回结构时一并清理。
- 工号唯一性在应用层「先查后写」，存量库需执行 `docs/sql/teacher-module-migration.sql` 增加数据库唯一键兜底。
