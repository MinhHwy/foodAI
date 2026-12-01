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
@Table(name = "user_dietary_preferences")
public class UserDietaryPreference {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "preference_key", nullable = false, length = 64)
	private String preferenceKey;

	@Column(name = "preference_label", nullable = false, length = 120)
	private String preferenceLabel;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private LocalDateTime createdAt;

	public UserDietaryPreference() {}

	public UserDietaryPreference(User user, String preferenceKey, String preferenceLabel) {
		this.user = user;
		this.preferenceKey = preferenceKey;
		this.preferenceLabel = preferenceLabel;
	}

	public Long getId() { return id; }
	public User getUser() { return user; }
	public void setUser(User user) { this.user = user; }
	public String getPreferenceKey() { return preferenceKey; }
	public void setPreferenceKey(String preferenceKey) { this.preferenceKey = preferenceKey; }
	public String getPreferenceLabel() { return preferenceLabel; }
	public void setPreferenceLabel(String preferenceLabel) { this.preferenceLabel = preferenceLabel; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
