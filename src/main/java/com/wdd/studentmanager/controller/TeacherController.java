package com.wdd.studentmanager.controller;

import com.wdd.studentmanager.common.ClazzDetailCache;
import com.wdd.studentmanager.domain.Teacher;
import com.wdd.studentmanager.mapper.TeacherMapper;
import com.wdd.studentmanager.service.TeacherService;
import com.wdd.studentmanager.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * @Classname TeacherController
 * @Description None
 * @Date 2019/6/28 18:49
 * @Created by WDD
 */
@Controller
@RequestMapping("/teacher")
public class TeacherController {

    /** 职称字典，与 REST 层保持一致 */
    private static final Set<String> TITLES = Set.of("助教", "讲师", "副教授", "教授");
    /** 学历字典，与 REST 层保持一致 */
    private static final Set<String> EDUCATIONS = Set.of("专科", "本科", "硕士", "博士");

    @Autowired
    private TeacherService teacherService;
    @Autowired
    private TeacherMapper teacherMapper;
    @Autowired
    private ClazzDetailCache clazzDetailCache;


    @RequestMapping("/teacher_list")
    public String teacherList(){
        return "teacher/teacherList";
    }

    /**
     * 异步加载老师数据列表
     * @param page
     * @param rows
     * @param teacherName
     * @param collegeid
     * @param title 职称筛选
     * @param education 学历筛选
     * @param from
     * @param session
     * @return
     */
    @PostMapping("/getTeacherList")
    @ResponseBody
    public Object getTeacherList(@RequestParam(value = "page", defaultValue = "1")Integer page,
                                 @RequestParam(value = "rows", defaultValue = "100")Integer rows,
                                 String teacherName,
                                 @RequestParam(value = "collegeid", defaultValue = "0")String collegeid,
                                 String title, String education, String from, HttpSession session){
        Map<String,Object> paramMap = new HashMap();
        paramMap.put("pageno",page);
        paramMap.put("pagesize",rows);
        if(!StringUtils.isEmpty(teacherName))  paramMap.put("username",teacherName);
        if(!collegeid.equals("0"))  paramMap.put("collegeid",collegeid);
        if(!StringUtils.isEmpty(title))  paramMap.put("title",title);
        if(!StringUtils.isEmpty(education))  paramMap.put("education",education);

        //判断是老师还是学生权限
        Teacher teacher = (Teacher) session.getAttribute(Const.TEACHER);
        if(!StringUtils.isEmpty(teacher)){
            //是老师权限，只能查询自己的信息
            paramMap.put("teacherid",teacher.getId());
        }

        PageBean<Teacher> pageBean = teacherService.queryPage(paramMap);
        if(!StringUtils.isEmpty(from) && from.equals("combox")){
            return pageBean.getDatas();
        }else{
            Map<String,Object> result = new HashMap();
            result.put("total",pageBean.getTotalsize());
            result.put("rows",pageBean.getDatas());
            return result;
        }
    }

    /**
     * 删除教师
     * @param data
     * @return
     */
    @PostMapping("/deleteTeacher")
    @ResponseBody
    public AjaxResult deleteTeacher(Data data){
        AjaxResult ajaxResult = new AjaxResult();
        try {
            File fileDir = UploadUtil.getImgDirFile();
            for(Integer id : data.getIds()){
                Teacher byId = teacherService.findById(id);
                if(!StringUtils.isEmpty(byId.getPhoto())){
                    File file = new File(fileDir.getAbsolutePath() + File.separator + byId.getPhoto());
                    if(file != null){
                        file.delete();
                    }
                }
            }
            int count = teacherService.deleteTeacher(data.getIds());
            if(count > 0){
                // 删除教师会通过外键置空班主任，班级详情缓存整体失效
                clazzDetailCache.evictAll();
                ajaxResult.setSuccess(true);
                ajaxResult.setMessage("删除成功");
            }else{
                ajaxResult.setSuccess(false);
                ajaxResult.setMessage("删除失败");
            }
        }catch (Exception e){
            e.printStackTrace();
            ajaxResult.setSuccess(false);
            ajaxResult.setMessage("删除失败");
        }
        return ajaxResult;
    }

    /**
     * 添加教师
     * @param files
     * @param teacher
     * @return
     * @throws IOException
     */
    @RequestMapping("/addTeacher")
    @ResponseBody
    public AjaxResult addTeacher(@RequestParam(value = "file", required = false) MultipartFile[] files, Teacher teacher) throws IOException {

        AjaxResult ajaxResult = new AjaxResult();
        String invalidMessage = validateTeacher(teacher);
        if (invalidMessage != null) {
            ajaxResult.setSuccess(false);
            ajaxResult.setMessage(invalidMessage);
            return ajaxResult;
        }
        teacher.setSn(SnGenerateUtil.generateTeacherSn(teacher.getCollegeId()));

        // 存放上传图片的文件夹
        File fileDir = UploadUtil.getImgDirFile();
        if(files != null){
            for(MultipartFile fileImg : files){
                if(fileImg == null || fileImg.isEmpty() || StringUtils.isEmpty(fileImg.getOriginalFilename())){
                    continue;
                }

                // 拿到文件名
                String extName = fileImg.getOriginalFilename().substring(fileImg.getOriginalFilename().lastIndexOf("."));
                String uuidName = UUID.randomUUID().toString();

                try {
                    // 构建真实的文件路径
                    File newFile = new File(fileDir.getAbsolutePath() + File.separator +uuidName+ extName);

                    // 上传图片到 -》 “绝对路径”
                    fileImg.transferTo(newFile);

                } catch (IOException e) {
                    e.printStackTrace();
                }
                teacher.setPhoto(uuidName+extName);
            }
        }
        //保存学生信息到数据库
        try{
            int count = teacherService.addTeacher(teacher);
            if(count > 0){
                ajaxResult.setSuccess(true);
                ajaxResult.setMessage("保存成功");
            }else{
                ajaxResult.setSuccess(false);
                ajaxResult.setMessage("保存失败");
            }
        }catch (Exception e){
            e.printStackTrace();
            ajaxResult.setSuccess(false);
            ajaxResult.setMessage("保存失败");
        }

        ajaxResult.setSuccess(true);
        return ajaxResult;
    }

    @PostMapping("/editTeacher")
    @ResponseBody
    public AjaxResult editTeacher(@RequestParam(value = "file", required = false) MultipartFile[] files,Teacher teacher){
        AjaxResult ajaxResult = new AjaxResult();
        String invalidMessage = validateTeacher(teacher);
        if (invalidMessage != null) {
            ajaxResult.setSuccess(false);
            ajaxResult.setMessage(invalidMessage);
            return ajaxResult;
        }

        // 存放上传图片的文件夹
        File fileDir = UploadUtil.getImgDirFile();
        if(files == null) {
            files = new MultipartFile[0];
        }
        for(MultipartFile fileImg : files){

            if(fileImg == null || fileImg.isEmpty() || StringUtils.isEmpty(fileImg.getOriginalFilename())){
                continue;
            }

            // 拿到文件名
            String extName = fileImg.getOriginalFilename().substring(fileImg.getOriginalFilename().lastIndexOf("."));
            String uuidName = UUID.randomUUID().toString();

            try {
                // 构建真实的文件路径
                File newFile = new File(fileDir.getAbsolutePath() + File.separator +uuidName+ extName);
                // 上传图片到 -》 “绝对路径”
                fileImg.transferTo(newFile);

                Teacher byId = teacherService.findById(teacher.getId());
                File file = new File(fileDir.getAbsolutePath() + File.separator + byId.getPhoto());
                if(file != null){
                    file.delete();
                }

            } catch (IOException e) {
                e.printStackTrace();
            }
            teacher.setPhoto(uuidName+extName);
        }

        try{
            int count = teacherService.editTeacher(teacher);
            if(count > 0){
                // 教师姓名会出现在班级详情的班主任字段中
                clazzDetailCache.evictAll();
                ajaxResult.setSuccess(true);
                ajaxResult.setMessage("修改成功");
            }else{
                ajaxResult.setSuccess(false);
                ajaxResult.setMessage("修改失败");
            }
        }catch(Exception e){
            e.printStackTrace();
            ajaxResult.setSuccess(false);
            ajaxResult.setMessage("修改失败");
        }
        return ajaxResult;
    }

    /**
     * 新增/编辑教师的公共校验：学院必选且必须存在，职称与学历为空或属于字典。
     *
     * @param teacher 页面提交的教师信息
     * @return 校验失败时的提示信息；校验通过返回 null
     */
    private String validateTeacher(Teacher teacher) {
        if(teacher.getCollegeId() <= 0){
            return "请选择所属学院";
        }
        if(teacherMapper.countCollegeById(teacher.getCollegeId()) == 0){
            return "所属学院不存在";
        }
        if(!StringUtils.isEmpty(teacher.getTitle()) && !TITLES.contains(teacher.getTitle())){
            return "职称不合法";
        }
        if(!StringUtils.isEmpty(teacher.getEducation()) && !EDUCATIONS.contains(teacher.getEducation())){
            return "学历不合法";
        }
        return null;
    }
}
