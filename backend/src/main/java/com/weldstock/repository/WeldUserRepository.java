package com.weldstock.repository;

import com.weldstock.entity.WeldUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WeldUserRepository extends JpaRepository<WeldUser, String> {
    Optional<WeldUser> findByUsernameIgnoreCase(String username);
    boolean existsByUsernameIgnoreCase(String username);
}
