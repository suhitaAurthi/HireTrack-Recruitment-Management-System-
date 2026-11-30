package com.rms.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * An interview scheduled for a candidate's job application.
 *
 * Relationships (aligned with Member 2's schema on develop):
 * - Many interviews can belong to one Application (e.g. multiple rounds).
 * - Many interviews can be conducted by one interviewer (a User with ROLE_RECRUITER / ROLE_ADMIN).
 */
@Entity
@Table(name = "interviews")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class Interview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "interviewer_id", nullable = false)
    private User interviewer;

    /** Start time of the interview. */
    @Column(name = "scheduled_at", nullable = false)
    private LocalDateTime scheduledAt;

    /** Length of the interview in minutes (15-480). End time = scheduledAt + durationMinutes. */
    @Column(name = "duration_minutes", nullable = false)
    @Builder.Default
    private Integer durationMinutes = DEFAULT_DURATION_MINUTES;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InterviewMode mode;

    /** Physical location, used when mode is ONSITE. */
    @Column(length = 150)
    private String location;

    /** Video call link, used when mode is ONLINE. */
    @Column(name = "meeting_link", length = 255)
    private String meetingLink;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private InterviewStatus status = InterviewStatus.SCHEDULED;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public static final int DEFAULT_DURATION_MINUTES = 60;
    public static final int MIN_DURATION_MINUTES = 15;
    public static final int MAX_DURATION_MINUTES = 480;

    /** Calculated end time (not stored). */
    @Transient
    public LocalDateTime getEndsAt() {
        if (scheduledAt == null) {
            return null;
        }
        int minutes = durationMinutes != null ? durationMinutes : DEFAULT_DURATION_MINUTES;
        return scheduledAt.plusMinutes(minutes);
    }

    /** Only SCHEDULED interviews are active; CANCELLED and COMPLETED ones never block a slot. */
    @Transient
    public boolean isActive() {
        return status == InterviewStatus.SCHEDULED;
    }

    /** True if this interview's [start, end) time range overlaps the given range. */
    public boolean overlaps(LocalDateTime otherStart, LocalDateTime otherEnd) {
        return scheduledAt.isBefore(otherEnd) && otherStart.isBefore(getEndsAt());
    }
}
