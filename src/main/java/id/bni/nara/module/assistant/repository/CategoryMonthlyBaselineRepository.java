package id.bni.nara.module.assistant.repository;

import id.bni.nara.module.assistant.model.entity.CategoryMonthlyBaseline;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CategoryMonthlyBaselineRepository extends JpaRepository<CategoryMonthlyBaseline, String> {

    List<CategoryMonthlyBaseline> findByUserId(String userId);
}
