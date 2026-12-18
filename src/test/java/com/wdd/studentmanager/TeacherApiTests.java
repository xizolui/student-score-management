package com.wdd.studentmanager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 教师模块专项回归：职称/学历高级筛选、授课课程列表、Excel 导入导出与权限矩阵。
 *
 * <p>每个用例运行在测试事务中并自动回滚，测试数据使用唯一时间戳后缀，不污染演示数据。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("教师模块接口回归")
class TeacherApiTests {

    /** 导入模板表头 */
    private static final String[] IMPORT_HEADERS = {"工号", "姓名", "所属学院", "性别", "电话", "QQ", "职称", "学历"};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SqlSessionTemplate sqlSessionTemplate;

    // ==================== 高级筛选 ====================

    @Test
    @DisplayName("列表组合筛选：姓名、学院、职称与学历同时生效")
    void listFiltersByTitleEducationWithCollegeAndName() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        int collegeId = firstCollegeId();
        String name = "筛选教授" + suffix;
        createTeacher(admin, name, collegeId, "教授", "博士");

        mockMvc.perform(get("/api/teachers")
                        .param("name", name)
                        .param("collegeId", String.valueOf(collegeId))
                        .param("title", "教授")
                        .param("education", "博士")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value(name))
                .andExpect(jsonPath("$.data.records[0].title").value("教授"))
                .andExpect(jsonPath("$.data.records[0].education").value("博士"));
    }

    @Test
    @DisplayName("组合筛选无匹配时 total 为 0")
    void listFiltersReturnEmptyWhenNoMatch() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        int collegeId = firstCollegeId();
        createTeacher(admin, "无匹配教授" + suffix, collegeId, "教授", "博士");

        mockMvc.perform(get("/api/teachers")
                        .param("title", "教授")
                        .param("education", "专科")
                        .param("collegeId", String.valueOf(collegeId))
                        .param("name", "无匹配教授" + suffix)
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));
    }

    @Test
    @DisplayName("筛选分页：countPage 与 queryPage 使用同一组条件")
    void filteredPaginationKeepsCountConsistent() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        int collegeId = firstCollegeId();
        String prefix = "分页教授" + suffix;
        createTeacher(admin, prefix + "甲", collegeId, "教授", "博士");
        createTeacher(admin, prefix + "乙", collegeId, "教授", "博士");

        mockMvc.perform(get("/api/teachers")
                        .param("name", prefix)
                        .param("title", "教授")
                        .param("education", "博士")
                        .param("page", "1")
                        .param("size", "1")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(1)));

        mockMvc.perform(get("/api/teachers")
                        .param("name", prefix)
                        .param("title", "教授")
                        .param("education", "博士")
                        .param("page", "2")
                        .param("size", "1")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(1)));
    }

    @Test
    @DisplayName("非法职称或学历作为筛选条件时返回空列表而不是 500")
    void illegalTitleOrEducationReturnsEmptyList() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");

        mockMvc.perform(get("/api/teachers").param("title", "院士").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));

        mockMvc.perform(get("/api/teachers").param("education", "幼儿园").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));
    }

    @Test
    @DisplayName("旧版列表接口支持职称与学历筛选")
    void legacyListSupportsTitleAndEducationFilter() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        int collegeId = firstCollegeId();
        String name = "旧版筛选教授" + suffix;
        createTeacher(admin, name, collegeId, "教授", "博士");

        mockMvc.perform(post("/teacher/getTeacherList")
                        .param("page", "1")
                        .param("rows", "100")
                        .param("teacherName", name)
                        .param("collegeid", String.valueOf(collegeId))
                        .param("title", "教授")
                        .param("education", "博士")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(post("/teacher/getTeacherList")
                        .param("page", "1")
                        .param("rows", "100")
                        .param("teacherName", name)
                        .param("title", "助教")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    // ==================== 授课课程 ====================

    @Test
    @DisplayName("授课课程列表返回该教师的课程，studentCount 与选课记录一致")
    void coursesReturnTeacherCoursesWithActualStudentCount() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        int teacherId = createTeacher(admin, "授课教师" + suffix, firstCollegeId(), "讲师", "硕士");
        int emptyCourseId = createCourse("空选课" + suffix, teacherId);
        int courseId = createCourse("有选课" + suffix, teacherId);

        List<Integer> studentIds = jdbcTemplate.queryForList(
                "SELECT id FROM s_student ORDER BY id LIMIT 2", Integer.class);
        for (Integer studentId : studentIds) {
            jdbcTemplate.update("INSERT INTO s_selected_course(student_id, course_id) VALUES (?, ?)",
                    studentId, courseId);
        }

        Integer actualCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM s_selected_course WHERE course_id = ?", Integer.class, courseId);

        MvcResult result = mockMvc.perform(get("/api/teachers/" + teacherId + "/courses").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].id").value(emptyCourseId))
                .andExpect(jsonPath("$.data[0].studentCount").value(0))
                .andExpect(jsonPath("$.data[1].id").value(courseId))
                .andExpect(jsonPath("$.data[1].maxNum").value(50))
                .andReturn();

        JsonNode data = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertEquals(actualCount.intValue(), data.get(1).path("studentCount").asInt());
        assertEquals(2, actualCount.intValue());
    }

    @Test
    @DisplayName("教师不存在时授课课程返回 404")
    void coursesOfMissingTeacherReturnNotFound() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");

        mockMvc.perform(get("/api/teachers/99999999/courses").session(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("教师不存在"));
    }

    // ==================== 导出 ====================

    @Test
    @DisplayName("导出返回 xlsx 且表头与筛选结果正确")
    void exportReturnsXlsxWithFixedHeader() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        int collegeId = firstCollegeId();
        String collegeName = collegeName(collegeId);
        String name = "导出教授" + suffix;
        createTeacher(admin, name, collegeId, "教授", "博士");

        MvcResult result = mockMvc.perform(get("/api/teachers/export")
                        .param("name", name)
                        .param("collegeId", String.valueOf(collegeId))
                        .param("title", "教授")
                        .param("education", "博士")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("spreadsheetml.sheet")))
                .andExpect(header().string("Content-Disposition",
                        containsString(URLEncoder.encode("教师信息.xlsx", "UTF-8"))))
                .andReturn();

        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertEquals(IMPORT_HEADERS.length, sheet.getRow(0).getLastCellNum(), "表头列数应为 8");
            for (int column = 0; column < IMPORT_HEADERS.length; column++) {
                assertEquals(IMPORT_HEADERS[column], sheet.getRow(0).getCell(column).getStringCellValue());
            }
            assertEquals(1, sheet.getLastRowNum(), "筛选后应只有 1 行数据");
            XSSFRow dataRow = sheet.getRow(1);
            assertEquals(name, dataRow.getCell(1).getStringCellValue());
            assertEquals(collegeName, dataRow.getCell(2).getStringCellValue());
            assertEquals("教授", dataRow.getCell(6).getStringCellValue());
            assertEquals("博士", dataRow.getCell(7).getStringCellValue());
        }
    }

    @Test
    @DisplayName("导出无匹配数据时只输出表头")
    void exportWithoutMatchOutputsHeaderOnly() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");

        MvcResult result = mockMvc.perform(get("/api/teachers/export")
                        .param("name", "不存在的教师" + suffix())
                        .session(admin))
                .andExpect(status().isOk())
                .andReturn();

        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertEquals(0, sheet.getLastRowNum(), "无匹配数据时只剩表头行");
            assertEquals("工号", sheet.getRow(0).getCell(0).getStringCellValue());
        }
    }

    // ==================== 导入 ====================

    @Test
    @DisplayName("导入合法行入库，空行跳过，性别非法按默认“男”处理")
    void importInsertsValidRowsAndSkipsBlankRows() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        String collegeName = collegeName(firstCollegeId());
        String sn = "IMP" + suffix;
        String firstName = "导入甲" + suffix;
        String secondName = "导入乙" + suffix;

        MockMultipartFile file = workbookFile(
                new String[]{sn, firstName, collegeName, "女", "13900000000", "123456", "讲师", "硕士"},
                new String[]{},
                new String[]{"", secondName, collegeName, "未知", "", "", "", ""});

        mockMvc.perform(multipart("/api/teachers/import").file(file).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.successCount").value(2))
                .andExpect(jsonPath("$.data.failedCount").value(0))
                .andExpect(jsonPath("$.data.errors", hasSize(0)));

        Map<String, Object> saved = jdbcTemplate.queryForMap(
                "SELECT sn, sex, password, college_id, title, education FROM s_teacher WHERE username = ?",
                firstName);
        assertEquals(sn, saved.get("sn"));
        assertEquals("女", saved.get("sex"));
        assertEquals("123456", saved.get("password"));
        assertEquals("讲师", saved.get("title"));
        assertEquals("硕士", saved.get("education"));

        Map<String, Object> generated = jdbcTemplate.queryForMap(
                "SELECT sn, sex FROM s_teacher WHERE username = ?", secondName);
        assertTrue(String.valueOf(generated.get("sn")).startsWith("T"), "未填工号时应自动生成 T 开头工号");
        assertEquals("男", generated.get("sex"), "非法性别按默认男处理");
    }

    @Test
    @DisplayName("导入逐行校验：姓名/学院/职称/学历/电话/QQ/重复工号失败均带行号")
    void importRecordsRowLevelErrors() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        String collegeName = collegeName(firstCollegeId());
        String existsSn = jdbcTemplate.queryForObject(
                "SELECT sn FROM s_teacher ORDER BY id LIMIT 1", String.class);

        MockMultipartFile file = workbookFile(
                new String[]{"", "", collegeName, "男", "", "", "", ""},
                new String[]{"", "学院错误" + suffix, "不存在的学院", "男", "", "", "", ""},
                new String[]{"", "职称错误" + suffix, collegeName, "男", "", "", "院士", ""},
                new String[]{"", "学历错误" + suffix, collegeName, "男", "", "", "", "幼儿园"},
                new String[]{"", "电话超长" + suffix, collegeName, "男", repeat("1", 13), "", "", ""},
                new String[]{"", "QQ超长" + suffix, collegeName, "男", "", repeat("2", 19), "", ""},
                new String[]{existsSn, "工号重复" + suffix, collegeName, "男", "", "", "", ""});

        MvcResult result = mockMvc.perform(multipart("/api/teachers/import").file(file).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.successCount").value(0))
                .andExpect(jsonPath("$.data.failedCount").value(7))
                .andExpect(jsonPath("$.data.errors", hasSize(7)))
                .andReturn();

        JsonNode errors = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("errors");
        String[] expected = {
                "第2行：姓名不能为空",
                "第3行：学院不存在",
                "第4行：职称不合法",
                "第5行：学历不合法",
                "第6行：电话长度不能超过 12 位",
                "第7行：QQ 长度不能超过 18 位",
                "第8行：工号已存在"
        };
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], errors.get(i).asText());
        }
        assertEquals(Integer.valueOf(0), jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM s_teacher WHERE username LIKE ?", Integer.class, "%" + suffix),
                "失败行不应入库");
    }

    // ==================== 权限矩阵 ====================

    @Test
    @DisplayName("权限：未登录 401；教师可查看但不可删除/导入/导出")
    void permissionMatrixOnTeacherEndpoints() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        int teacherId = createTeacher(admin, "权限教师" + suffix(), firstCollegeId(), "助教", "本科");

        mockMvc.perform(get("/api/teachers/" + teacherId + "/courses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/api/teachers/export"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        MockHttpSession teacher = login("张三", "123456", "3");
        mockMvc.perform(get("/api/teachers").session(teacher))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/teachers/" + teacherId + "/courses").session(teacher))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/teachers/" + teacherId).session(teacher))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/api/teachers/export").session(teacher))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(multipart("/api/teachers/import")
                        .file(workbookFile(new String[]{"", "教师越权" + suffix(), "软件学院", "男", "", "", "", ""}))
                        .session(teacher))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(multipart("/api/teachers/import")
                        .file(workbookFile(new String[]{"", "未登录" + suffix(), "软件学院", "男", "", "", "", ""})))
                .andExpect(status().isUnauthorized());
    }

    // ==================== 旧版校验 ====================

    @Test
    @DisplayName("旧版新增教师：学院不存在时返回失败并提示所属学院不存在")
    void legacyAddTeacherRejectsMissingCollege() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String name = "旧版学院不存在" + suffix();

        mockMvc.perform(multipart("/teacher/addTeacher")
                        .param("username", name)
                        .param("password", "123456")
                        .param("sex", "男")
                        .param("collegeId", "99999999")
                        .param("title", "讲师")
                        .param("education", "硕士")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("所属学院不存在"));

        assertEquals(Integer.valueOf(0), jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM s_teacher WHERE username = ?", Integer.class, name), "校验失败的教师不应入库");
    }

    @Test
    @DisplayName("旧版新增教师：职称不在字典内时被拒绝")
    void legacyAddTeacherRejectsIllegalTitle() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String name = "旧版职称非法" + suffix();

        mockMvc.perform(multipart("/teacher/addTeacher")
                        .param("username", name)
                        .param("password", "123456")
                        .param("sex", "男")
                        .param("collegeId", String.valueOf(firstCollegeId()))
                        .param("title", "院士")
                        .param("education", "博士")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("职称不合法"));

        assertEquals(Integer.valueOf(0), jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM s_teacher WHERE username = ?", Integer.class, name), "校验失败的教师不应入库");
    }

    @Test
    @DisplayName("旧版编辑教师：学院不存在时被拒绝且原学院不变")
    void legacyEditTeacherRejectsMissingCollege() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        int collegeId = firstCollegeId();
        String name = "旧版编辑校验" + suffix();
        int teacherId = createTeacher(admin, name, collegeId, "讲师", "硕士");

        mockMvc.perform(multipart("/teacher/editTeacher")
                        .param("id", String.valueOf(teacherId))
                        .param("username", name)
                        .param("sex", "男")
                        .param("collegeId", "99999999")
                        .param("title", "教授")
                        .param("education", "博士")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("所属学院不存在"));

        assertEquals(Integer.valueOf(collegeId), jdbcTemplate.queryForObject(
                        "SELECT college_id FROM s_teacher WHERE id = ?", Integer.class, teacherId),
                "学院校验失败时不应改写原记录");
    }

    // ==================== 详情课程数 ====================

    @Test
    @DisplayName("教师详情的授课课程数与 s_course 实际条数一致")
    void detailCourseCountMatchesActualCourses() throws Exception {
        MockHttpSession admin = login("admin", "123456", "1");
        String suffix = suffix();
        String name = "课程数教师" + suffix;
        int teacherId = createTeacher(admin, name, firstCollegeId(), "副教授", "博士");

        mockMvc.perform(get("/api/teachers/" + teacherId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseCount").value(0));

        createCourse("课程数甲" + suffix, teacherId);
        createCourse("课程数乙" + suffix, teacherId);
        // JdbcTemplate 绕过 MyBatis，一级缓存里仍是造数据前的详情快照，需手动清一次
        sqlSessionTemplate.clearCache();
        Integer actual = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM s_course WHERE teacher_id = ?", Integer.class, teacherId);
        assertEquals(Integer.valueOf(2), actual, "该教师应有 2 门授课课程");

        mockMvc.perform(get("/api/teachers/" + teacherId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseCount").value(actual));

        mockMvc.perform(get("/api/teachers").param("name", name).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(teacherId))
                .andExpect(jsonPath("$.data.records[0].courseCount").value(actual));
    }

    // ==================== 工具方法 ====================

    private MockHttpSession login(String username, String password, String type) throws Exception {
        MockHttpSession session = new MockHttpSession();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", password);
        body.put("type", type);
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        return session;
    }

    private int createTeacher(MockHttpSession session, String username, int collegeId,
                              String title, String education) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", "123456");
        body.put("collegeId", collegeId);
        body.put("sex", "男");
        body.put("title", title);
        body.put("education", education);
        MvcResult result = mockMvc.perform(post("/api/teachers").contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)).session(session))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(201))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asInt();
    }

    private int createCourse(String name, int teacherId) {
        jdbcTemplate.update("INSERT INTO s_course(name, teacher_id, course_date, selected_num, max_num) "
                + "VALUES (?, ?, ?, ?, ?)", name, teacherId, "周一 1-2 节", 0, 50);
        Integer id = jdbcTemplate.queryForObject("SELECT id FROM s_course WHERE name = ?", Integer.class, name);
        return id == null ? 0 : id;
    }

    /** 生成导入用的 xlsx：第一行为表头，其余行按传入的列值写入（空数组即整行为空） */
    private MockMultipartFile workbookFile(String[]... rows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            XSSFSheet sheet = workbook.createSheet("教师信息");
            XSSFRow header = sheet.createRow(0);
            for (int column = 0; column < IMPORT_HEADERS.length; column++) {
                header.createCell(column).setCellValue(IMPORT_HEADERS[column]);
            }
            for (int index = 0; index < rows.length; index++) {
                XSSFRow row = sheet.createRow(index + 1);
                String[] values = rows[index];
                for (int column = 0; column < values.length; column++) {
                    if (values[column] != null) {
                        row.createCell(column).setCellValue(values[column]);
                    }
                }
            }
            workbook.write(output);
            return new MockMultipartFile("file", "teachers.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private int firstCollegeId() {
        Integer id = jdbcTemplate.queryForObject("SELECT id FROM s_college ORDER BY id LIMIT 1", Integer.class);
        return id == null ? 0 : id;
    }

    private String collegeName(int collegeId) {
        return jdbcTemplate.queryForObject("SELECT name FROM s_college WHERE id = ?", String.class, collegeId);
    }

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private String suffix() {
        return String.valueOf(System.nanoTime());
    }

    private String repeat(String text, int times) {
        StringBuilder builder = new StringBuilder(text.length() * times);
        for (int i = 0; i < times; i++) {
            builder.append(text);
        }
        return builder.toString();
    }
}
