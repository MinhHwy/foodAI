package com.foodai.backend.repository;

import com.foodai.backend.entity.UserAllergy;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAllergyRepository extends JpaRepository<UserAllergy, Long> {
	List<UserAllergy> findByUserIdOrderByIdAsc(Long userId);
	void deleteByUserId(Long userId);
}
