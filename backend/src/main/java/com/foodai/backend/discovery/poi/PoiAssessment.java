package com.foodai.backend.discovery.poi;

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
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "discovery_poi_assessments")
public class PoiAssessment {

    public enum Tier {
        SOURCE_BACKED, VERIFIED, REJECTED
    }

    public enum AssessmentState {
        PENDING, ASSESSED, HOLD
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "poi_id", nullable = false)
    private OverturePoi poi;

    @Column(name = "policy_version", nullable = false, length = 20)
    private String policyVersion;

    @Column(name = "assessed_at", nullable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime assessedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "tier")
    private Tier tier;

    @Enumerated(EnumType.STRING)
    @Column(name = "assessment_state", nullable = false)
    private AssessmentState assessmentState = AssessmentState.PENDING;

    @Column(name = "reasons", nullable = false, columnDefinition = "JSON")
    private String reasons;

    @Column(name = "soft_flags", columnDefinition = "JSON")
    private String softFlags;

    @Column(name = "hold_reasons", columnDefinition = "JSON")
    private String holdReasons;

    @Column(name = "review_priority")
    @JdbcTypeCode(SqlTypes.TINYINT)
    private Integer reviewPriority;

    protected PoiAssessment() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public OverturePoi getPoi() { return poi; }
    public void setPoi(OverturePoi poi) { this.poi = poi; }

    public String getPolicyVersion() { return policyVersion; }
    public void setPolicyVersion(String policyVersion) { this.policyVersion = policyVersion; }

    public LocalDateTime getAssessedAt() { return assessedAt; }
    public void setAssessedAt(LocalDateTime assessedAt) { this.assessedAt = assessedAt; }

    public Tier getTier() { return tier; }
    public void setTier(Tier tier) { this.tier = tier; }

    public AssessmentState getAssessmentState() { return assessmentState; }
    public void setAssessmentState(AssessmentState assessmentState) { this.assessmentState = assessmentState; }

    public String getReasons() { return reasons; }
    public void setReasons(String reasons) { this.reasons = reasons; }

    public String getSoftFlags() { return softFlags; }
    public void setSoftFlags(String softFlags) { this.softFlags = softFlags; }

    public String getHoldReasons() { return holdReasons; }
    public void setHoldReasons(String holdReasons) { this.holdReasons = holdReasons; }

    public Integer getReviewPriority() { return reviewPriority; }
    public void setReviewPriority(Integer reviewPriority) { this.reviewPriority = reviewPriority; }
}
