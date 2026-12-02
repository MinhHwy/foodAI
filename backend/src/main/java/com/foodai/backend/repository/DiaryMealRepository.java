package com.foodai.backend.repository;

import com.foodai.backend.entity.DiaryMeal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiaryMealRepository extends JpaRepository<DiaryMeal, Long> {
    boolean existsByIdAndUserId(Long id, Long userId);
    Optional<DiaryMeal> findByIdAndUserId(Long id, Long userId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from DiaryMeal m where m.id = :id and m.user.id = :userId")
    Optional<DiaryMeal> findOwnedForUpdate(@org.springframework.data.repository.query.Param("id") Long id,
                                         @org.springframework.data.repository.query.Param("userId") Long userId);
    List<DiaryMeal> findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(
            Long userId, LocalDate from, LocalDate to);
}
