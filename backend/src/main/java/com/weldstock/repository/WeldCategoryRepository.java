package com.weldstock.repository;

import com.weldstock.entity.WeldCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface WeldCategoryRepository extends JpaRepository<WeldCategory, String> {
    Optional<WeldCategory> findByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCase(String name);
    List<WeldCategory> findAllByOrderByDisplayOrderAscNameAsc();

    @Query("SELECT COALESCE(MAX(c.displayOrder), 0) FROM WeldCategory c")
    int findMaxDisplayOrder();
}
