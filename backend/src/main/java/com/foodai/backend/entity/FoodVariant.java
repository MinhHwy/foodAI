package com.foodai.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A user-selectable variant of a base food (e.g. "Bánh mì thịt" under "Bánh mì").
 * HITL architecture: the AI recognises the base food, the user confirms the variant,
 * the backend calculates nutrition from the variant's own per-100 g values.
 * Variants without documented nutrition stay PENDING (all values NULL), never zero.
 */
@Entity
@Table(name = "food_variants")
public class FoodVariant {
	public enum EstimationMethod { DIRECT_REFERENCE, RECIPE_CALCULATION, MANUFACTURER_LABEL, LABORATORY }
	public enum VerificationStatus { UNVERIFIED, SECONDARY_SOURCE_UNVERIFIED, PRIMARY_SOURCE_VERIFIED }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "food_id", nullable = false)
	private Food food;

	@Column(name = "variant_key", nullable = false, length = 80)
	private String variantKey;

	@Column(name = "name_vi", nullable = false, length = 200)
	private String nameVi;

	@Column(name = "description", columnDefinition = "TEXT")
	private String description;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "aliases_vi", columnDefinition = "JSON")
	private List<String> aliasesVi;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "ai_variant_keys", columnDefinition = "JSON")
	private List<String> aiVariantKeys;

	@Column(name = "is_other", nullable = false)
	private boolean other;

	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	@Column(name = "is_active", nullable = false)
	private boolean active = true;

	@Enumerated(EnumType.STRING)
	@Column(name = "nutrition_status", nullable = false)
	private Food.NutritionStatus nutritionStatus = Food.NutritionStatus.PENDING;

	@Column(name = "calories_per_100g_kcal", precision = 8, scale = 2)
	private BigDecimal caloriesPer100gKcal;

	@Column(name = "protein_per_100g_g", precision = 8, scale = 2)
	private BigDecimal proteinPer100gG;

	@Column(name = "carbs_per_100g_g", precision = 8, scale = 2)
	private BigDecimal carbsPer100gG;

	@Column(name = "fat_per_100g_g", precision = 8, scale = 2)
	private BigDecimal fatPer100gG;

	@Enumerated(EnumType.STRING)
	@Column(name = "data_quality")
	private Food.DataQuality dataQuality;

	@Enumerated(EnumType.STRING)
	@Column(name = "estimation_method")
	private EstimationMethod estimationMethod;

	@Enumerated(EnumType.STRING)
	@Column(name = "verification_status", nullable = false)
	private VerificationStatus verificationStatus = VerificationStatus.UNVERIFIED;

	@Column(name = "nutrition_source", length = 1000)
	private String nutritionSource;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "nutrition_basis", columnDefinition = "JSON")
	private Map<String, Object> nutritionBasis;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
	private LocalDateTime updatedAt;

	public FoodVariant() {}

	/** True only when every macro is present and the status says AVAILABLE. */
	public boolean hasNutrition() {
		return !other && nutritionStatus == Food.NutritionStatus.AVAILABLE && caloriesPer100gKcal != null
				&& proteinPer100gG != null && carbsPer100gG != null && fatPer100gG != null;
	}

	public boolean belongsTo(Food candidate) {
		return candidate != null && food != null && food.getId() != null && food.getId().equals(candidate.getId());
	}

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public Food getFood() { return food; }
	public void setFood(Food food) { this.food = food; }
	public String getVariantKey() { return variantKey; }
	public void setVariantKey(String variantKey) { this.variantKey = variantKey; }
	public String getNameVi() { return nameVi; }
	public void setNameVi(String nameVi) { this.nameVi = nameVi; }
	public String getDescription() { return description; }
	public void setDescription(String description) { this.description = description; }
	public List<String> getAliasesVi() { return aliasesVi; }
	public void setAliasesVi(List<String> aliasesVi) { this.aliasesVi = aliasesVi; }
	public List<String> getAiVariantKeys() { return aiVariantKeys; }
	public void setAiVariantKeys(List<String> aiVariantKeys) { this.aiVariantKeys = aiVariantKeys; }
	public boolean isOther() { return other; }
	public void setOther(boolean other) { this.other = other; }
	public int getDisplayOrder() { return displayOrder; }
	public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }
	public boolean isActive() { return active; }
	public void setActive(boolean active) { this.active = active; }
	public Food.NutritionStatus getNutritionStatus() { return nutritionStatus; }
	public void setNutritionStatus(Food.NutritionStatus nutritionStatus) { this.nutritionStatus = nutritionStatus; }
	public BigDecimal getCaloriesPer100gKcal() { return caloriesPer100gKcal; }
	public void setCaloriesPer100gKcal(BigDecimal value) { this.caloriesPer100gKcal = value; }
	public BigDecimal getProteinPer100gG() { return proteinPer100gG; }
	public void setProteinPer100gG(BigDecimal value) { this.proteinPer100gG = value; }
	public BigDecimal getCarbsPer100gG() { return carbsPer100gG; }
	public void setCarbsPer100gG(BigDecimal value) { this.carbsPer100gG = value; }
	public BigDecimal getFatPer100gG() { return fatPer100gG; }
	public void setFatPer100gG(BigDecimal value) { this.fatPer100gG = value; }
	public Food.DataQuality getDataQuality() { return dataQuality; }
	public void setDataQuality(Food.DataQuality dataQuality) { this.dataQuality = dataQuality; }
	public EstimationMethod getEstimationMethod() { return estimationMethod; }
	public void setEstimationMethod(EstimationMethod estimationMethod) { this.estimationMethod = estimationMethod; }
	public VerificationStatus getVerificationStatus() { return verificationStatus; }
	public void setVerificationStatus(VerificationStatus verificationStatus) { this.verificationStatus = verificationStatus; }
	public String getNutritionSource() { return nutritionSource; }
	public void setNutritionSource(String nutritionSource) { this.nutritionSource = nutritionSource; }
	public Map<String, Object> getNutritionBasis() { return nutritionBasis; }
	public void setNutritionBasis(Map<String, Object> nutritionBasis) { this.nutritionBasis = nutritionBasis; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public LocalDateTime getUpdatedAt() { return updatedAt; }
}
