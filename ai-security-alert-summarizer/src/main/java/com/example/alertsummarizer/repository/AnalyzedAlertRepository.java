package com.example.alertsummarizer.repository;

import com.example.alertsummarizer.model.AnalyzedAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

/**
 * 告警数据仓库（Spring Data JPA）
 * 
 * 学习点：
 * - 继承JpaRepository就自动拥有了CRUD能力
 * - 可以自定义查询方法（按命名规则自动推导SQL）
 * - 也可以用@Query写原生SQL
 */
public interface AnalyzedAlertRepository extends JpaRepository<AnalyzedAlert, Long> {

    // 按严重级别查询
    List<AnalyzedAlert> findBySeverityOrderByCreatedAtDesc(String severity);

    // 按攻击类型查询
    List<AnalyzedAlert> findByAttackTypeOrderByCreatedAtDesc(String attackType);

    // 按来源查询
    List<AnalyzedAlert> findBySourceOrderByCreatedAtDesc(String source);

    // 查询最近N条告警
    List<AnalyzedAlert> findTop20ByOrderByCreatedAtDesc();

    // 统计各严重级别的数量
    @Query("SELECT a.severity, COUNT(a) FROM AnalyzedAlert a GROUP BY a.severity")
    List<Object[]> countBySeverity();

    // 统计各攻击类型的数量
    @Query("SELECT a.attackType, COUNT(a) FROM AnalyzedAlert a GROUP BY a.attackType")
    List<Object[]> countByAttackType();
}
