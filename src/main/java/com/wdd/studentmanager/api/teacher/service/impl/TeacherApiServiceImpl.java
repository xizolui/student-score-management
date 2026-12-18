package com.wdd.studentmanager.api.teacher.service.impl;

import com.wdd.studentmanager.api.teacher.dto.TeacherCreateRequest;
import com.wdd.studentmanager.api.teacher.dto.TeacherUpdateRequest;
import com.wdd.studentmanager.api.teacher.service.TeacherApiService;
import com.wdd.studentmanager.api.teacher.vo.TeacherCourseVO;
import com.wdd.studentmanager.api.teacher.vo.TeacherImportResult;
import com.wdd.studentmanager.api.teacher.vo.TeacherVO;
import com.wdd.studentmanager.common.BusinessException;
import com.wdd.studentmanager.common.ClazzDetailCache;
import com.wdd.studentmanager.common.CourseDetailCache;
import com.wdd.studentmanager.common.ErrorCode;
import com.wdd.studentmanager.common.PageResult;
import com.wdd.studentmanager.domain.Teacher;
import com.wdd.studentmanager.mapper.TeacherApiMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.List;
import java.util.Set;

/**
 * 教师 REST 接口服务实现。
 */
@Service
public class TeacherApiServiceImpl implements TeacherApiService {

    private static final Logger log = LoggerFactory.getLogger(TeacherApiServiceImpl.class);

    /** 职称字典 */
    private static final Set<String> TITLES = Set.of("助教", "讲师", "副教授", "教授");
    /** 学历字典 */
    private static final Set<String> EDUCATIONS = Set.of("专科", "本科", "硕士", "博士");

    /** 导入时最多回显的失败明细条数 */
    private static final int MAX_ERRORS = 20;
    /** 导入模板列数：工号、姓名、所属学院、性别、电话、QQ、职称、学历 */
    private static final int IMPORT_COLUMNS = 8;

    private final TeacherApiMapper teacherApiMapper;
    private final CourseDetailCache courseDetailCache;
    private final ClazzDetailCache clazzDetailCache;

    public TeacherApiServiceImpl(TeacherApiMapper teacherApiMapper,
                                 CourseDetailCache courseDetailCache,
                                 ClazzDetailCache clazzDetailCache) {
        this.teacherApiMapper = teacherApiMapper;
        this.courseDetailCache = courseDetailCache;
        this.clazzDetailCache = clazzDetailCache;
    }

    @Override
    public PageResult<TeacherVO> page(int page, int size, String name, Integer collegeId,
                                      String title, String education) {
        int safePage = page < 1 ? 1 : page;
        int safeSize = size < 1 ? 10 : Math.min(size, 100);
        String keyword = trimToNull(name);
        String titleFilter = trimToNull(title);
        String educationFilter = trimToNull(education);
        long total = teacherApiMapper.countPage(keyword, collegeId, titleFilter, educationFilter);
        List<TeacherVO> records = teacherApiMapper.queryPage(keyword, collegeId, titleFilter, educationFilter,
                (safePage - 1) * safeSize, safeSize);
        return new PageResult<>(records, total, safePage, safeSize);
    }

    @Override
    public TeacherVO detail(int id) {
        TeacherVO teacher = teacherApiMapper.findVOById(id);
        if (teacher == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教师不存在");
        }
        return teacher;
    }

    @Override
    public TeacherVO create(TeacherCreateRequest request) {
        if (teacherApiMapper.countCollegeById(request.getCollegeId()) == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "所属学院不存在");
        }
        String sn = nextTeacherSn();
        Teacher teacher = new Teacher();
        teacher.setSn(sn);
        teacher.setUsername(request.getUsername());
        teacher.setPassword(request.getPassword());
        teacher.setCollegeId(request.getCollegeId());
        teacher.setSex(request.getSex());
        teacher.setMobile(request.getMobile());
        teacher.setQq(request.getQq());
        teacher.setTitle(checkTitle(request.getTitle()));
        teacher.setEducation(checkEducation(request.getEducation()));
        teacher.setPhoto(request.getPhoto());
        teacherApiMapper.insertTeacher(teacher);
        return teacherApiMapper.findVOById(teacher.getId());
    }

    @Override
    public TeacherVO update(int id, TeacherUpdateRequest request) {
        if (teacherApiMapper.findVOById(id) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教师不存在");
        }
        if (teacherApiMapper.countCollegeById(request.getCollegeId()) == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "所属学院不存在");
        }
        Teacher teacher = new Teacher();
        teacher.setId(id);
        teacher.setUsername(request.getUsername());
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            teacher.setPassword(request.getPassword());
        }
        teacher.setCollegeId(request.getCollegeId());
        teacher.setSex(request.getSex());
        teacher.setMobile(request.getMobile());
        teacher.setQq(request.getQq());
        teacher.setTitle(checkTitle(request.getTitle()));
        teacher.setEducation(checkEducation(request.getEducation()));
        teacher.setPhoto(request.getPhoto());
        teacherApiMapper.updateTeacher(teacher);
        // 教师姓名等信息会出现在班级详情的 headTeacherName 中
        clazzDetailCache.evict(teacherApiMapper.findHeadClazzIdByTeacherId(id));
        return teacherApiMapper.findVOById(id);
    }

    @Override
    @Transactional
    public void delete(int id, boolean force) {
        if (teacherApiMapper.findVOById(id) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教师不存在");
        }
        Integer headClazzId = teacherApiMapper.findHeadClazzIdByTeacherId(id);
        if (teacherApiMapper.countCourseByTeacherId(id) > 0) {
            if (!force) {
                throw new BusinessException(ErrorCode.CONFLICT, "该教师存在授课课程，请先转移或使用 force=true");
            }
            teacherApiMapper.deleteScoresByTeacherId(id);
            teacherApiMapper.deleteSelectedCourseByTeacherId(id);
            teacherApiMapper.deleteAttendanceByTeacherId(id);
            teacherApiMapper.deleteCoursesByTeacherId(id);
            courseDetailCache.evictAll();
        }
        teacherApiMapper.deleteTeacherById(id);
        // 外键 ON DELETE SET NULL 会清空班主任字段，缓存需要同步失效
        clazzDetailCache.evict(headClazzId);
    }

    @Override
    @Transactional
    public TeacherVO assignHeadClazz(int id, int clazzId) {
        if (teacherApiMapper.findVOById(id) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教师不存在");
        }
        Integer clazzCollegeId = teacherApiMapper.findCollegeIdByClazzId(clazzId);
        if (clazzCollegeId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "班级不存在");
        }
        Integer teacherCollegeId = teacherApiMapper.findCollegeIdByTeacherId(id);
        if (teacherCollegeId == null || !teacherCollegeId.equals(clazzCollegeId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "班主任必须与班级属于同一学院");
        }
        Integer currentClazzId = teacherApiMapper.findHeadClazzIdByTeacherId(id);
        if (currentClazzId != null && currentClazzId != clazzId) {
            throw new BusinessException(ErrorCode.CONFLICT, "该教师已担任其他班级的班主任，一名教师只能带一个班级");
        }
        Integer currentHeadTeacherId = teacherApiMapper.findHeadTeacherIdByClazzId(clazzId);
        if (currentHeadTeacherId != null && currentHeadTeacherId != id) {
            throw new BusinessException(ErrorCode.CONFLICT, "该班级已有班主任，请先解除原班主任");
        }
        teacherApiMapper.assignHeadTeacher(clazzId, id);
        clazzDetailCache.evict(clazzId);
        return teacherApiMapper.findVOById(id);
    }

    @Override
    @Transactional
    public TeacherVO clearHeadClazz(int id) {
        if (teacherApiMapper.findVOById(id) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教师不存在");
        }
        Integer clazzId = teacherApiMapper.findHeadClazzIdByTeacherId(id);
        teacherApiMapper.clearHeadTeacherByTeacherId(id);
        clazzDetailCache.evict(clazzId);
        return teacherApiMapper.findVOById(id);
    }

    @Override
    public List<TeacherCourseVO> courses(int teacherId) {
        if (teacherApiMapper.findVOById(teacherId) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教师不存在");
        }
        return teacherApiMapper.selectCoursesByTeacherId(teacherId);
    }

    @Override
    public void export(HttpServletResponse response, String name, Integer collegeId,
                       String title, String education) throws IOException {
        List<TeacherVO> teachers = teacherApiMapper.listForExport(trimToNull(name), collegeId,
                trimToNull(title), trimToNull(education));

        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment;filename=" + URLEncoder.encode("教师信息.xlsx", "UTF-8"));

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            XSSFSheet sheet = workbook.createSheet("教师列表");
            XSSFRow header = sheet.createRow(0);
            String[] headers = {"工号", "姓名", "所属学院", "性别", "电话", "QQ", "职称", "学历"};
            for (int column = 0; column < headers.length; column++) {
                header.createCell(column).setCellValue(headers[column]);
            }
            int rowIndex = 1;
            for (TeacherVO teacher : teachers) {
                XSSFRow row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(cellValue(teacher.getSn()));
                row.createCell(1).setCellValue(cellValue(teacher.getUsername()));
                row.createCell(2).setCellValue(cellValue(teacher.getCollegeName()));
                row.createCell(3).setCellValue(cellValue(teacher.getSex()));
                row.createCell(4).setCellValue(cellValue(teacher.getMobile()));
                row.createCell(5).setCellValue(cellValue(teacher.getQq()));
                row.createCell(6).setCellValue(cellValue(teacher.getTitle()));
                row.createCell(7).setCellValue(cellValue(teacher.getEducation()));
            }
            workbook.write(response.getOutputStream());
            response.getOutputStream().flush();
        }
    }

    @Override
    public TeacherImportResult importTeachers(MultipartFile file) throws IOException {
        TeacherImportResult result = new TeacherImportResult();
        int failedCount = 0;
        try (InputStream inputStream = file.getInputStream();
             XSSFWorkbook workbook = new XSSFWorkbook(inputStream)) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                XSSFRow row = sheet.getRow(rowIndex);
                if (isBlankRow(row, formatter, evaluator)) {
                    continue;
                }
                // 提示中的行号与 Excel 中看到的行号一致（表头为第 1 行）
                int rowNo = rowIndex + 1;
                String sn = cellText(row, 0, formatter, evaluator);
                String username = cellText(row, 1, formatter, evaluator);
                String collegeName = cellText(row, 2, formatter, evaluator);
                String sex = cellText(row, 3, formatter, evaluator);
                String mobile = cellText(row, 4, formatter, evaluator);
                String qq = cellText(row, 5, formatter, evaluator);
                String title = cellText(row, 6, formatter, evaluator);
                String education = cellText(row, 7, formatter, evaluator);

                if (username.isEmpty()) {
                    failedCount++;
                    addError(result, rowNo, "姓名不能为空");
                    continue;
                }
                Integer collegeId = collegeName.isEmpty()
                        ? null : teacherApiMapper.findCollegeIdByName(collegeName);
                if (collegeId == null) {
                    failedCount++;
                    addError(result, rowNo, "学院不存在");
                    continue;
                }
                if (!title.isEmpty() && !TITLES.contains(title)) {
                    failedCount++;
                    addError(result, rowNo, "职称不合法");
                    continue;
                }
                if (!education.isEmpty() && !EDUCATIONS.contains(education)) {
                    failedCount++;
                    addError(result, rowNo, "学历不合法");
                    continue;
                }
                if (mobile.length() > 12) {
                    failedCount++;
                    addError(result, rowNo, "电话长度不能超过 12 位");
                    continue;
                }
                if (qq.length() > 18) {
                    failedCount++;
                    addError(result, rowNo, "QQ 长度不能超过 18 位");
                    continue;
                }
                if (!sn.isEmpty() && teacherApiMapper.countBySn(sn) > 0) {
                    failedCount++;
                    addError(result, rowNo, "工号已存在");
                    continue;
                }

                Teacher teacher = new Teacher();
                teacher.setSn(sn.isEmpty() ? "T" + System.currentTimeMillis() + rowNo : sn);
                teacher.setUsername(username);
                teacher.setPassword("123456");
                teacher.setCollegeId(collegeId);
                teacher.setSex("女".equals(sex) ? "女" : "男");
                teacher.setMobile(mobile.isEmpty() ? null : mobile);
                teacher.setQq(qq.isEmpty() ? null : qq);
                teacher.setTitle(title.isEmpty() ? null : title);
                teacher.setEducation(education.isEmpty() ? null : education);
                try {
                    teacherApiMapper.insertTeacher(teacher);
                    result.setSuccessCount(result.getSuccessCount() + 1);
                } catch (RuntimeException e) {
                    // 单行入库失败不影响其余数据
                    failedCount++;
                    log.warn("导入教师失败，行号 {}", rowNo, e);
                    addError(result, rowNo, "保存失败");
                }
            }
        }
        result.setFailedCount(failedCount);
        return result;
    }

    /** 判断导入行是否为空行（8 列均为空） */
    private boolean isBlankRow(XSSFRow row, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null) {
            return true;
        }
        for (int column = 0; column < IMPORT_COLUMNS; column++) {
            if (!cellText(row, column, formatter, evaluator).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 读取单元格文本，兼容数字、字符串与公式单元格 */
    private String cellText(XSSFRow row, int column, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null) {
            return "";
        }
        XSSFCell cell = row.getCell(column);
        if (cell == null) {
            return "";
        }
        try {
            return formatter.formatCellValue(cell, evaluator).trim();
        } catch (RuntimeException e) {
            // 公式无法计算时退回读取单元格原始内容，避免单行异常中断整个导入
            return formatter.formatCellValue(cell).trim();
        }
    }

    /** 导出时把空值统一写成空字符串，避免单元格出现 null */
    private String cellValue(String value) {
        return value == null ? "" : value;
    }

    /** 记录失败明细，最多保留 MAX_ERRORS 条 */
    private void addError(TeacherImportResult result, int rowNo, String message) {
        if (result.getErrors().size() < MAX_ERRORS) {
            result.getErrors().add("第" + rowNo + "行：" + message);
        }
    }

    /** 去除首尾空白，空串归一为 null */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 生成唯一工号：毫秒时间戳为基准，同毫秒内连续新增时依次追加序号，避免撞号返回 409。
     */
    private String nextTeacherSn() {
        String base = "T" + System.currentTimeMillis();
        String sn = base;
        int seq = 0;
        while (teacherApiMapper.countBySn(sn) > 0) {
            seq++;
            sn = base + seq;
        }
        return sn;
    }

    /**
     * 校验职称：空值放行，非空时必须是字典内的取值。
     */
    private String checkTitle(String title) {
        String value = title == null ? null : title.trim();
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (!TITLES.contains(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "职称只能为助教、讲师、副教授或教授");
        }
        return value;
    }

    /**
     * 校验学历：空值放行，非空时必须是字典内的取值。
     */
    private String checkEducation(String education) {
        String value = education == null ? null : education.trim();
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (!EDUCATIONS.contains(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "学历只能为专科、本科、硕士或博士");
        }
        return value;
    }
}
