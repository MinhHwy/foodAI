package com.foodai.backend.discovery.poi;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "discovery_pois")
public class OverturePoi {

    public enum CanonicalCategory {
        RESTAURANT, CAFE, FAST_FOOD, FOOD_COURT,
        NOODLE_SHOP, RICE_SHOP, STREET_FOOD, GROCERY_MARKET
    }

    public enum OperationalStatus {
        UNKNOWN, OPEN, TEMPORARILY_CLOSED, PERMANENTLY_CLOSED
    }

    public enum MenuEvidence {
        NONE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "overture_id", nullable = false, length = 100)
    private String overtureId;

    @Column(name = "provider_id", nullable = false, length = 40)
    private String providerId = "overture-dn";

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "name_folded", nullable = false, length = 255)
    private String nameFolded;

    @Enumerated(EnumType.STRING)
    @Column(name = "canonical_category", nullable = false)
    private CanonicalCategory canonicalCategory;

    @Column(name = "raw_categories", nullable = false, columnDefinition = "JSON")
    private String rawCategories;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "area_label", length = 200)
    private String areaLabel;

    @Column(name = "latitude", nullable = false, precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", nullable = false, precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "source_confidence", precision = 5, scale = 4)
    private BigDecimal sourceConfidence;

    @Column(name = "source_version")
    private Integer sourceVersion;

    @Column(name = "source_attribution", nullable = false, columnDefinition = "JSON")
    private String sourceAttribution;

    @Column(name = "website_url", length = 2048)
    private String websiteUrl;

    @Column(name = "phone", length = 50)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "operational_status", nullable = false)
    private OperationalStatus operationalStatus = OperationalStatus.UNKNOWN;

    @Enumerated(EnumType.STRING)
    @Column(name = "menu_evidence", nullable = false)
    private MenuEvidence menuEvidence = MenuEvidence.NONE;

    @Column(name = "source_raw", columnDefinition = "JSON")
    private String sourceRaw;

    @Column(name = "ingested_at", nullable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime ingestedAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime updatedAt;

    protected OverturePoi() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getOvertureId() { return overtureId; }
    public void setOvertureId(String overtureId) { this.overtureId = overtureId; }

    public String getProviderId() { return providerId; }
    public void setProviderId(String providerId) { this.providerId = providerId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getNameFolded() { return nameFolded; }
    public void setNameFolded(String nameFolded) { this.nameFolded = nameFolded; }

    public CanonicalCategory getCanonicalCategory() { return canonicalCategory; }
    public void setCanonicalCategory(CanonicalCategory canonicalCategory) { this.canonicalCategory = canonicalCategory; }

    public String getRawCategories() { return rawCategories; }
    public void setRawCategories(String rawCategories) { this.rawCategories = rawCategories; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public String getAreaLabel() { return areaLabel; }
    public void setAreaLabel(String areaLabel) { this.areaLabel = areaLabel; }

    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }

    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }

    public BigDecimal getSourceConfidence() { return sourceConfidence; }
    public void setSourceConfidence(BigDecimal sourceConfidence) { this.sourceConfidence = sourceConfidence; }

    public Integer getSourceVersion() { return sourceVersion; }
    public void setSourceVersion(Integer sourceVersion) { this.sourceVersion = sourceVersion; }

    public String getSourceAttribution() { return sourceAttribution; }
    public void setSourceAttribution(String sourceAttribution) { this.sourceAttribution = sourceAttribution; }

    public String getWebsiteUrl() { return websiteUrl; }
    public void setWebsiteUrl(String websiteUrl) { this.websiteUrl = websiteUrl; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public OperationalStatus getOperationalStatus() { return operationalStatus; }
    public void setOperationalStatus(OperationalStatus operationalStatus) { this.operationalStatus = operationalStatus; }

    public MenuEvidence getMenuEvidence() { return menuEvidence; }
    public void setMenuEvidence(MenuEvidence menuEvidence) { this.menuEvidence = menuEvidence; }

    public String getSourceRaw() { return sourceRaw; }
    public void setSourceRaw(String sourceRaw) { this.sourceRaw = sourceRaw; }

    public LocalDateTime getIngestedAt() { return ingestedAt; }
    public void setIngestedAt(LocalDateTime ingestedAt) { this.ingestedAt = ingestedAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
