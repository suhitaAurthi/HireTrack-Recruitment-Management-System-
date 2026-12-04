package com.rms.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "jobs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, length = 80)
    private String department;

    @Column(nullable = false, length = 80)
    private String location;

    @Column(nullable = false, length = 50)
    private String employmentType; // Full-Time, Part-Time, Contract, Remote

    @Column(columnDefinition = "TEXT", nullable = false)
    private String description;

    @Column(columnDefinition = "TEXT")
    private String requirements;

    @Column(length = 80)
    private String category;

    @Column(precision = 12, scale = 2)
    private BigDecimal salaryMin;

    @Column(precision = 12, scale = 2)
    private BigDecimal salaryMax;

    private LocalDate applicationDeadline;

    // The database default lets this column be added to a table that already has rows.
    @Builder.Default
    @ColumnDefault("1")
    @Column(nullable = false)
    private Integer openPositions = 1;

    @Column(length = 200)
    private String educationRequirement;

    private Integer minExperienceYears;

    @Builder.Default
    @ElementCollection
    @CollectionTable(name = "job_skills", joinColumns = @JoinColumn(name = "job_id"))
    @Column(name = "skill", nullable = false, length = 50)
    private Set<String> requiredSkills = new HashSet<>();

    @Builder.Default
    @Column(nullable = false)
    private Boolean active = true;

    // True by default so that vacancies saved before this column existed stay visible.
    // JobService creates new vacancies unpublished.
    @Builder.Default
    @ColumnDefault("true")
    @Column(nullable = false)
    private Boolean published = true;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private JobStatus status;

    /** The recruiter (or admin) who created and owns this vacancy. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private User createdBy;

    /** Optional recruiter team this vacancy is shared with (only active when team is APPROVED). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    private RecruiterTeam team;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    /**
     * Resolves the authoritative vacancy status (DRAFT, PUBLISHED, CLOSED, EXPIRED).
     * Manual CLOSED always remains distinguishable from automatic EXPIRED.
     */
    @Transient
    public JobStatus getEffectiveStatus() {
        if (status == JobStatus.CLOSED || !Boolean.TRUE.equals(active)) {
            return JobStatus.CLOSED;
        }
        if (status == JobStatus.EXPIRED) {
            return JobStatus.EXPIRED;
        }
        if (Boolean.TRUE.equals(published) && isDeadlinePassed()) {
            return JobStatus.EXPIRED;
        }
        if (status == JobStatus.DRAFT || !Boolean.TRUE.equals(published)) {
            return JobStatus.DRAFT;
        }
        return JobStatus.PUBLISHED;
    }

    /** Synchronizes persisted status to EXPIRED when a published vacancy passes its deadline. */
    public boolean syncExpirationIfNeeded() {
        if (Boolean.TRUE.equals(active)
                && Boolean.TRUE.equals(published)
                && status != JobStatus.CLOSED
                && status != JobStatus.EXPIRED
                && isDeadlinePassed()) {
            this.status = JobStatus.EXPIRED;
            return true;
        }
        return false;
    }

    /**
     * Candidates may see and apply for a vacancy only while it is PUBLISHED
     * (active, published, not closed, and not past its application deadline).
     */
    public boolean isVisibleToCandidates() {
        return getEffectiveStatus() == JobStatus.PUBLISHED;
    }

    /** Interviews may only be scheduled for PUBLISHED, non-expired, non-closed vacancies. */
    @Transient
    public boolean isEligibleForInterviews() {
        return getEffectiveStatus() == JobStatus.PUBLISHED;
    }

    /** The deadline day itself still accepts applications. A vacancy without a deadline never expires. */
    public boolean isDeadlinePassed() {
        return applicationDeadline != null && applicationDeadline.isBefore(LocalDate.now());
    }
}
