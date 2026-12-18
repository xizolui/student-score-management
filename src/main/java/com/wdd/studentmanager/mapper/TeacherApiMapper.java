package com.wdd.studentmanager.mapper;

import com.wdd.studentmanager.api.teacher.vo.TeacherCourseVO;
import com.wdd.studentmanager.api.teacher.vo.TeacherVO;
import com.wdd.studentmanager.domain.Teacher;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 教师 REST 接口专用 Mapper。
 */
public interface TeacherApiMapper {

    List<TeacherVO> queryPage(@Param("name") String name,
                              @Param("collegeId") Integer collegeId,
                              @Param("title") String title,
                              @Param("education") String education,
                              @Param("offset") int offset,
                              @Param("size") int size);

    long countPage(@Param("name") String name,
                   @Param("collegeId") Integer collegeId,
                   @Param("title") String title,
                   @Param("education") String education);

    /** 导出用：按筛选条件取出全部教师，不分页 */
    List<TeacherVO> listForExport(@Param("name") String name,
                                  @Param("collegeId") Integer collegeId,
                                  @Param("title") String title,
                                  @Param("education") String education);

    /** 查询该教师授课的课程及实际选课人数 */
    List<TeacherCourseVO> selectCoursesByTeacherId(@Param("teacherId") int teacherId);

    TeacherVO findVOById(@Param("id") int id);

    int countCollegeById(@Param("collegeId") int collegeId);

    /** 按学院名称查询学院 id，导入时用于把学院列转换为外键 */
    Integer findCollegeIdByName(@Param("name") String name);

    Integer findCollegeIdByTeacherId(@Param("teacherId") int teacherId);

    Integer findCollegeIdByClazzId(@Param("clazzId") int clazzId);

    int countBySn(@Param("sn") String sn);

    int insertTeacher(Teacher teacher);

    int updateTeacher(Teacher teacher);

    int countCourseByTeacherId(@Param("teacherId") int teacherId);

    int deleteScoresByTeacherId(@Param("teacherId") int teacherId);

    int deleteSelectedCourseByTeacherId(@Param("teacherId") int teacherId);

    int deleteAttendanceByTeacherId(@Param("teacherId") int teacherId);

    int deleteCoursesByTeacherId(@Param("teacherId") int teacherId);

    int deleteTeacherById(@Param("id") int id);

    Integer findHeadClazzIdByTeacherId(@Param("teacherId") int teacherId);

    Integer findHeadTeacherIdByClazzId(@Param("clazzId") int clazzId);

    int assignHeadTeacher(@Param("clazzId") int clazzId, @Param("teacherId") int teacherId);

    int clearHeadTeacherByTeacherId(@Param("teacherId") int teacherId);
}
