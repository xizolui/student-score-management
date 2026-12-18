package com.wdd.studentmanager.api.teacher.vo;

import java.util.ArrayList;
import java.util.List;

/**
 * 教师批量导入结果。
 */
public class TeacherImportResult {

    /** 成功导入条数 */
    private int successCount;
    /** 失败条数 */
    private int failedCount;
    /** 失败明细，最多保留前 20 条 */
    private List<String> errors = new ArrayList<>();

    public int getSuccessCount() {
        return successCount;
    }

    public void setSuccessCount(int successCount) {
        this.successCount = successCount;
    }

    public int getFailedCount() {
        return failedCount;
    }

    public void setFailedCount(int failedCount) {
        this.failedCount = failedCount;
    }

    public List<String> getErrors() {
        return errors;
    }

    public void setErrors(List<String> errors) {
        this.errors = errors;
    }
}
