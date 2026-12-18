package com.wdd.studentmanager.api.teacher.service;

import com.wdd.studentmanager.api.teacher.dto.TeacherCreateRequest;
import com.wdd.studentmanager.api.teacher.dto.TeacherUpdateRequest;
import com.wdd.studentmanager.api.teacher.vo.TeacherCourseVO;
import com.wdd.studentmanager.api.teacher.vo.TeacherImportResult;
import com.wdd.studentmanager.api.teacher.vo.TeacherVO;
import com.wdd.studentmanager.common.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 教师 REST 接口服务。
 */
public interface TeacherApiService {

    PageResult<TeacherVO> page(int page, int size, String name, Integer collegeId, String title, String education);

    TeacherVO detail(int id);

    TeacherVO create(TeacherCreateRequest request);

    TeacherVO update(int id, TeacherUpdateRequest request);

    void delete(int id, boolean force);

    TeacherVO assignHeadClazz(int id, int clazzId);

    TeacherVO clearHeadClazz(int id);

    /** 查询教师授课课程及实际选课人数 */
    List<TeacherCourseVO> courses(int teacherId);

    /** 按列表筛选条件导出教师信息到 xlsx 流 */
    void export(HttpServletResponse response, String name, Integer collegeId, String title, String education)
            throws IOException;

    /** 解析 xlsx 批量导入教师，逐行容错 */
    TeacherImportResult importTeachers(MultipartFile file) throws IOException;
}
