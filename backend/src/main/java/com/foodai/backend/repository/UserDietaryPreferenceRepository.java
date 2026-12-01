package com.foodai.backend.repository;

import com.foodai.backend.entity.UserDietaryPreference;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserDietaryPreferenceRepository extends JpaRepository<UserDietaryPreference, Long> {
	List<UserDietaryPreference> findByUserIdOrderByIdAsc(Long userId);
	void deleteByUserId(Long userId);
}
