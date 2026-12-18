# 教师接口调用示例与常见错误码

> 适用于 `studentmanager` 教师模块 REST 接口 `/api/teachers/**`。
> 约定：服务地址 `http://localhost:8080`；请求体为 JSON；接口基于 Session Cookie 鉴权，
> 统一响应体为 `{"code":200,"message":"success","data":...,"timestamp":"..."}`。
> 角色：`1` 管理员、`2` 学生、`3` 教师。教师模块类级要求角色 1 或 3，删除/班主任/导入导出仅角色 1。

## 1. 登录并保存会话

先登录拿到 `JSESSIONID`，后续请求复用该 Cookie，否则返回 401。

```bash
# curl（-c 保存、-b 携带 cookie）
curl -s -c cookie.txt -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"123456","type":"1"}'
```

```powershell
# PowerShell 5.1 / 7（用 WebSession 保存会话）
$base = 'http://localhost:8080'
$login = Invoke-RestMethod -Method Post -Uri "$base/api/auth/login" `
  -ContentType 'application/json; charset=utf-8' `
  -Body (@{ username = 'admin'; password = '123456'; type = '1' } | ConvertTo-Json) `
  -SessionVariable session
$login.data.role      # 1=管理员 2=学生 3=教师
```

## 2. 列表（含学院、职称、学历筛选）

参数：`page`（默认 1）、`size`（默认 10，上限 100）、`name`（姓名模糊）、`collegeId`、`title`、`education`。

```bash
curl -s -b cookie.txt "http://localhost:8080/api/teachers?page=1&size=10&name=%E5%BC%A0&collegeId=1&title=%E8%AE%B2%E5%B8%88&education=%E7%A1%95%E5%A3%AB"
```

```powershell
$res = Invoke-RestMethod -Uri "$base/api/teachers?page=1&size=10&name=张&collegeId=1&title=讲师&education=硕士" -WebSession $session
$res.data.total
$res.data.records | Select-Object id, sn, username, collegeName, title, education, courseCount, headClazzName
```

## 3. 详情

```bash
curl -s -b cookie.txt http://localhost:8080/api/teachers/9
```

```powershell
Invoke-RestMethod -Uri "$base/api/teachers/9" -WebSession $session | ForEach-Object { $_.data }
```

返回字段包含 `collegeName`、`headClazzId`/`headClazzName`、`courseCount`（授课课程数）。

## 4. 新增

必填：`username`、`password`（6–32 位）、`collegeId`、`sex`；`title`/`education` 需命中字典。成功返回 201 与完整 VO。

```bash
curl -s -b cookie.txt -X POST http://localhost:8080/api/teachers \
  -H "Content-Type: application/json" \
  -d '{"username":"王老师","password":"123456","collegeId":1,"sex":"女","mobile":"13800001111","qq":"123456","title":"讲师","education":"硕士"}'
```

```powershell
$body = @{
  username = '王老师'; password = '123456'; collegeId = 1; sex = '女'
  mobile = '13800001111'; qq = '123456'; title = '讲师'; education = '硕士'
} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$base/api/teachers" -ContentType 'application/json; charset=utf-8' -Body $body -WebSession $session
```

工号 `sn` 由服务端按时间戳自动生成，无需传入。

## 5. 修改

`password` 留空表示不修改密码；`username`、`collegeId`、`sex` 仍为必填。

```bash
curl -s -b cookie.txt -X PUT http://localhost:8080/api/teachers/9 \
  -H "Content-Type: application/json" \
  -d '{"username":"王老师","password":"","collegeId":2,"sex":"女","mobile":"13800001111","qq":"123456","title":"副教授","education":"博士"}'
```

```powershell
$body = @{
  username = '王老师'; password = ''; collegeId = 2; sex = '女'
  mobile = '13800001111'; qq = '123456'; title = '副教授'; education = '博士'
} | ConvertTo-Json
Invoke-RestMethod -Method Put -Uri "$base/api/teachers/9" -ContentType 'application/json; charset=utf-8' -Body $body -WebSession $session
```

## 6. 设置 / 解除班主任

```bash
# 设置为 1 号班级的班主任（要求教师与班级同学院，且双方都没有其他班主任关系）
curl -s -b cookie.txt -X PUT "http://localhost:8080/api/teachers/9/head-class?clazzId=1"

# 解除班主任
curl -s -b cookie.txt -X DELETE "http://localhost:8080/api/teachers/9/head-class"
```

```powershell
Invoke-RestMethod -Method Put -Uri "$base/api/teachers/9/head-class?clazzId=1" -WebSession $session
Invoke-RestMethod -Method Delete -Uri "$base/api/teachers/9/head-class" -WebSession $session
```

两个接口都返回更新后的教师 VO（`headClazzId`、`headClazzName` 随之变化）。

## 7. 授课课程

```bash
curl -s -b cookie.txt http://localhost:8080/api/teachers/9/courses
```

```powershell
(Invoke-RestMethod -Uri "$base/api/teachers/9/courses" -WebSession $session).data |
  Select-Object id, name, courseDate, studentCount, maxNum
```

`studentCount` 为 `s_selected_course` 中的实际选课人数。

## 8. 导出

筛选参数与列表一致，导出 8 列（工号、姓名、所属学院、性别、电话、QQ、职称、学历）。

```bash
curl -s -b cookie.txt -o teachers.xlsx \
  "http://localhost:8080/api/teachers/export?collegeId=1&title=%E6%95%99%E6%8E%88"
```

```powershell
Invoke-WebRequest -Uri "$base/api/teachers/export?collegeId=1&title=教授" -WebSession $session -OutFile teachers.xlsx
```

## 9. 导入

上传 xlsx（首行为表头，列顺序：工号、姓名、所属学院、性别、电话、QQ、职称、学历），
逐行校验并返回 `successCount` / `failedCount` / `errors`（最多 20 条，形如「第3行：学院不存在」）。

```bash
curl -s -b cookie.txt -X POST http://localhost:8080/api/teachers/import \
  -F "file=@teachers.xlsx"
```

```powershell
# PowerShell 7+ 可用 -Form
Invoke-RestMethod -Method Post -Uri "$base/api/teachers/import" -WebSession $session -Form @{ file = Get-Item .\teachers.xlsx }

# PowerShell 5.1 不支持 -Form，直接调用 curl.exe
curl.exe -s -b cookie.txt -X POST http://localhost:8080/api/teachers/import -F "file=@teachers.xlsx"
```

## 10. 常见错误码

| 状态码 | 触发场景（教师模块） | 典型 message / data |
|---|---|---|
| 400 | 学院不存在：`POST`/`PUT` 传入不存在的 `collegeId` | `所属学院不存在` |
| 400 | 职称不在字典（助教/讲师/副教授/教授） | `职称只能为助教、讲师、副教授或教授` |
| 400 | 学历不在字典（专科/本科/硕士/博士） | `学历只能为专科、本科、硕士或博士` |
| 400 | 请求体校验失败：`username` 为空、`sex` 非男/女、`mobile` 非 11 位手机号、`password` 长度不在 6–32 | `参数错误`，`data` 为 `字段 -> 提示` |
| 400 | 设置班主任时班级不存在 | `班级不存在` |
| 400 | 参数类型错误（如 `page=abc`、`collegeId` 非数字） | `参数错误` |
| 401 | 未登录、Session 过期或登录角色与接口不匹配（如学生调用教师接口） | `未登录或登录已过期` |
| 403 | 教师（角色 3）调用 `DELETE /api/teachers/{id}`、`PUT|DELETE /{id}/head-class`、`/export`、`/import` | `无权限访问` |
| 403 | 学生（角色 2）调用任意 `/api/teachers/**` | `无权限访问` |
| 404 | 详情/修改/删除/课程列表使用的 `id` 不存在 | `教师不存在` |
| 409 | 删除存在授课课程的教师且未带 `force=true` | `该教师存在授课课程，请先转移或使用 force=true` |
| 409 | 设置班主任时教师与班级不在同一学院 | `班主任必须与班级属于同一学院` |
| 409 | 教师已担任其他班级的班主任 | `该教师已担任其他班级的班主任，一名教师只能带一个班级` |
| 409 | 目标班级已有其他班主任 | `该班级已有班主任，请先解除原班主任` |
| 500 | 未预期的数据库/服务异常 | `服务器内部错误` |

补充说明：

- 旧版页面链路 `/teacher/**` 返回 `AjaxResult`（`{"success":true/false,"message":"..."}`），
  校验失败不返回 HTTP 错误码，前端按 `success=false` 与 `message` 提示。
- 导入接口对单行失败不中断，整体仍返回 200，需检查 `data.failedCount` 与 `data.errors`。
- 删除成功后返回 204，无响应体；调试点可直接看 HTTP 状态码。
