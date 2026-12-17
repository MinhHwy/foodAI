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

/**
 * Small / medium / large serving definition. variant == null means the portion applies to
 * every variant of the food that has no variant-specific portion. Grams are estimates
 * (weight_basis = ESTIMATED_SERVING) unless a measured/label basis is recorded.
 */
@Entity
@Table(name = "food_portions")
public class FoodPortion {
	public enum PortionKey { SMALL, MEDIUM, LARGE }
	public enum WeightBasis { ESTIMATED_SERVING, MEASURED_REFERENCE, MANUFACTURER_LABEL }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "food_id", nullable = false)
	private Food food;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "variant_id")
	private FoodVariant variant;

	@Enumerated(EnumType.STRING)
	@Column(name = "portion_key", nullable = false)
	private PortionKey portionKey;

	@Column(name = "label_vi", nullable = false, length = 80)
	private String labelVi;

	@Column(name = "serving_unit", nullable = false, length = 40)
	private String servingUnit;

	@Column(name = "grams", nullable = false, precision = 9, scale = 2)
	private BigDecimal grams;

	@Enumerated(EnumType.STRING)
	@Column(name = "weight_basis", nullable = false)
	private WeightBasis weightBasis;

	@Column(name = "basis_note", length = 500)
	private String basisNote;

	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	@Column(name = "is_active", nullable = false)
	private boolean active = true;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
	private LocalDateTime updatedAt;

	public FoodPortion() {}

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public Food getFood() { return food; }
	public void setFood(Food food) { this.food = food; }
	public FoodVariant getVariant() { return variant; }
	public void setVariant(FoodVariant variant) { this.variant = variant; }
	public PortionKey getPortionKey() { return portionKey; }
	public void setPortionKey(PortionKey portionKey) { this.portionKey = portionKey; }
	public String getLabelVi() { return labelVi; }
	public void setLabelVi(String labelVi) { this.labelVi = labelVi; }
	public String getServingUnit() { return servingUnit; }
	public void setServingUnit(String servingUnit) { this.servingUnit = servingUnit; }
	public BigDecimal getGrams() { return grams; }
	public void setGrams(BigDecimal grams) { this.grams = grams; }
	public WeightBasis getWeightBasis() { return weightBasis; }
	public void setWeightBasis(WeightBasis weightBasis) { this.weightBasis = weightBasis; }
	public String getBasisNote() { return basisNote; }
	public void setBasisNote(String basisNote) { this.basisNote = basisNote; }
	public int getDisplayOrder() { return displayOrder; }
	public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }
	public boolean isActive() { return active; }
	public void setActive(boolean active) { this.active = active; }
}
