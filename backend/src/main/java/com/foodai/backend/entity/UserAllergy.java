package com.foodai.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_allergies")
public class UserAllergy {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "allergen_key", nullable = false, length = 64)
	private String allergenKey;

	@Column(name = "allergen_label", nullable = false, length = 120)
	private String allergenLabel;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private LocalDateTime createdAt;

	public UserAllergy() {}

	public UserAllergy(User user, String allergenKey, String allergenLabel) {
		this.user = user;
		this.allergenKey = allergenKey;
		this.allergenLabel = allergenLabel;
	}

	public Long getId() { return id; }
	public User getUser() { return user; }
	public void setUser(User user) { this.user = user; }
	public String getAllergenKey() { return allergenKey; }
	public void setAllergenKey(String allergenKey) { this.allergenKey = allergenKey; }
	public String getAllergenLabel() { return allergenLabel; }
	public void setAllergenLabel(String allergenLabel) { this.allergenLabel = allergenLabel; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
