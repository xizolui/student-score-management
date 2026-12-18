-- 教师管理模块迁移脚本（存量库升级用）
--
-- 新库由 sql.sql 统一维护，直接导入 sql.sql 即可；本脚本仅用于已经上线的存量库升级。
--
-- 目的：为 s_teacher.sn（工号）增加唯一键 uk_teacher_sn，
--       与教师新增接口的「生成不重复工号」、导入的「工号已存在」逐行校验互为兜底，
--       防止并发新增或误操作写入重复工号。
--
-- 执行前请确认无重复工号：下面第 1 步的 SELECT 必须返回 0 行，
-- 否则 ALTER TABLE 会因唯一键冲突失败（不满足唯一性的存量数据不会被静默修改）。

-- 1) 重复工号检测：返回 0 行才可继续执行后面的 ALTER
SELECT sn,
       COUNT(*)               AS cnt,
       GROUP_CONCAT(id)       AS ids,
       GROUP_CONCAT(username) AS usernames
FROM s_teacher
GROUP BY sn
HAVING COUNT(*) > 1;

-- 2) 附带检查空工号（sn 为 NOT NULL，但历史上可能写入空串）
SELECT id, username, sn
FROM s_teacher
WHERE sn IS NULL OR TRIM(sn) = '';

-- 3) 清理提示：若第 1 步有重复，请先人工确认归属，再按下面示例改名后重跑第 1 步。
--    切勿直接执行，示例仅用于说明「保留最早一条、其余追加 id 后缀」的常见处理方式：
--    UPDATE s_teacher t
--    JOIN (SELECT sn, MIN(id) AS keep_id FROM s_teacher GROUP BY sn HAVING COUNT(*) > 1) d
--      ON d.sn = t.sn AND t.id <> d.keep_id
--    SET t.sn = CONCAT(t.sn, '-', t.id);

-- 4) 添加工号唯一键（幂等性由 MySQL 保证：重复执行会提示 Duplicate key name，可忽略）
ALTER TABLE s_teacher
    ADD UNIQUE KEY uk_teacher_sn (sn);

-- 5) 回滚语句：确认无需该约束时执行
-- ALTER TABLE s_teacher DROP INDEX uk_teacher_sn;
