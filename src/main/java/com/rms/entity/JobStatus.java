package com.rms.entity;

/**
 * Distinct lifecycle statuses for a job vacancy.
 * CLOSED (manual) and EXPIRED (deadline passed) remain strictly distinguishable.
 */
public enum JobStatus {
    DRAFT,
    PUBLISHED,
    CLOSED,
    EXPIRED
}
