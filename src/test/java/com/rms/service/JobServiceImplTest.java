package com.rms.service;

import com.rms.dto.JobRequestDto;
import com.rms.dto.JobResponseDto;
import com.rms.entity.Job;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.pattern.flyweight.SkillFlyweightFactory;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.JobRepository;
import com.rms.service.impl.JobServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobServiceImplTest {

    @Mock
    private JobRepository jobRepository;

    @Mock
    private ApplicationRepository applicationRepository;

    private JobService jobService;

    @BeforeEach
    void setUp() {
        jobService = new JobServiceImpl(jobRepository, applicationRepository, new SkillFlyweightFactory());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should create an active vacancy with trimmed text and one position by default")
    void shouldCreateJobWithDefaults() {
        returnSavedJob();
        JobRequestDto request = validRequest()
                .title("  Backend Engineer  ")
                .category("   ")
                .requiredSkills(Set.of(" Java "))
                .build();

        JobResponseDto created = jobService.createJob(request);

        assertThat(created.getTitle()).isEqualTo("Backend Engineer");
        assertThat(created.getCategory()).isNull();
        assertThat(created.getOpenPositions()).isEqualTo(1);
        assertThat(created.getRequiredSkills()).containsExactly("Java");
        assertThat(created.getActive()).isTrue();
        assertThat(created.getPublished()).isFalse();
    }

    @Test
    @DisplayName("Should publish an open vacancy")
    void shouldPublishOpenJob() {
        Job job = existingJob(true);
        job.setPublished(false);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));
        returnSavedJob();

        assertThat(jobService.publishJob(1L).getPublished()).isTrue();
    }

    @Test
    @DisplayName("Should refuse to publish a closed vacancy")
    void shouldNotPublishClosedJob() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(false)));

        assertThatThrownBy(() -> jobService.publishJob(1L))
                .isInstanceOf(InvalidRequestException.class);
        verify(jobRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should unpublish a vacancy without closing it")
    void shouldUnpublishJob() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(true)));
        returnSavedJob();

        JobResponseDto unpublished = jobService.unpublishJob(1L);

        assertThat(unpublished.getPublished()).isFalse();
        assertThat(unpublished.getActive()).isTrue();
    }

    @Test
    @DisplayName("Should fail to publish a vacancy that does not exist")
    void shouldThrowWhenPublishingMissingJob() {
        when(jobRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.publishJob(9L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should hide an unpublished vacancy from candidates")
    void shouldHideUnpublishedJobFromCandidate() {
        signInAs("ROLE_CANDIDATE");
        Job job = existingJob(true);
        job.setPublished(false);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> jobService.getJobById(1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should reject a new vacancy whose deadline is in the past")
    void shouldRejectPastDeadlineOnCreate() {
        JobRequestDto request = validRequest().applicationDeadline(LocalDate.now().minusDays(1)).build();

        assertThatThrownBy(() -> jobService.createJob(request))
                .isInstanceOf(InvalidRequestException.class);
        verify(jobRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should replace the details of an existing vacancy")
    void shouldUpdateJob() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(true)));
        returnSavedJob();
        JobRequestDto request = validRequest().title("Lead Engineer").openPositions(4).build();

        JobResponseDto updated = jobService.updateJob(1L, request);

        assertThat(updated.getTitle()).isEqualTo("Lead Engineer");
        assertThat(updated.getOpenPositions()).isEqualTo(4);
    }

    @Test
    @DisplayName("Should allow editing a vacancy whose unchanged deadline has passed")
    void shouldKeepUnchangedPastDeadline() {
        LocalDate passed = LocalDate.now().minusDays(5);
        Job job = existingJob(true);
        job.setApplicationDeadline(passed);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));
        returnSavedJob();

        JobResponseDto updated = jobService.updateJob(1L, validRequest().applicationDeadline(passed).build());

        assertThat(updated.getApplicationDeadline()).isEqualTo(passed);
    }

    @Test
    @DisplayName("Should reject moving the deadline to a past date")
    void shouldRejectNewPastDeadlineOnUpdate() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(true)));
        JobRequestDto request = validRequest().applicationDeadline(LocalDate.now().minusDays(1)).build();

        assertThatThrownBy(() -> jobService.updateJob(1L, request))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("Should fail to update a vacancy that does not exist")
    void shouldThrowWhenUpdatingMissingJob() {
        when(jobRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.updateJob(9L, validRequest().build()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should permanently delete a vacancy without applications")
    void shouldDeleteJobWithoutApplications() {
        Job job = existingJob(true);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));
        when(applicationRepository.existsByJobId(1L)).thenReturn(false);

        assertThat(jobService.deleteJob(1L)).isEmpty();
        verify(jobRepository).delete(job);
    }

    @Test
    @DisplayName("Should close instead of delete a vacancy that has applications")
    void shouldCloseJobWithApplications() {
        Job job = existingJob(true);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));
        when(applicationRepository.existsByJobId(1L)).thenReturn(true);
        returnSavedJob();

        Optional<JobResponseDto> closed = jobService.deleteJob(1L);

        assertThat(closed).get().extracting(JobResponseDto::getActive).isEqualTo(false);
        verify(jobRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Should hide a closed vacancy from candidates")
    void shouldHideClosedJobFromCandidate() {
        signInAs("ROLE_CANDIDATE");
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(false)));

        assertThatThrownBy(() -> jobService.getJobById(1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should show a closed vacancy to recruiters")
    void shouldShowClosedJobToRecruiter() {
        signInAs("ROLE_RECRUITER");
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(false)));

        assertThat(jobService.getJobById(1L).getActive()).isFalse();
    }

    @Test
    @DisplayName("Should list the active vacancies")
    void shouldListActiveJobs() {
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(existingJob(true)));

        assertThat(jobService.getActiveJobs())
                .extracting(JobResponseDto::getTitle)
                .containsExactly("Backend Engineer");
    }

    @Test
    @DisplayName("Should list every vacancy for recruiters, including drafts and closed ones")
    void shouldListAllJobsNewestFirst() {
        Job draft = existingJob(true);
        draft.setId(2L);
        draft.setTitle("Data Analyst");
        draft.setPublished(false);
        Job closed = existingJob(false);
        when(jobRepository.findAll(any(org.springframework.data.domain.Sort.class)))
                .thenReturn(List.of(draft, closed));

        assertThat(jobService.getAllJobs())
                .extracting(JobResponseDto::getTitle)
                .containsExactly("Data Analyst", "Backend Engineer");
        assertThat(jobService.getAllJobs())
                .extracting(JobResponseDto::getPublished)
                .containsExactly(false, true);
    }

    @Test
    @DisplayName("Should close an open vacancy")
    void shouldCloseJob() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(true)));
        returnSavedJob();

        assertThat(jobService.closeJob(1L).getActive()).isFalse();
    }

    @Test
    @DisplayName("Should reopen a closed vacancy as unpublished")
    void shouldReopenClosedJobAsUnpublished() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(false)));
        returnSavedJob();

        JobResponseDto reopened = jobService.reopenJob(1L);

        assertThat(reopened.getActive()).isTrue();
        assertThat(reopened.getPublished()).isFalse();
    }

    @Test
    @DisplayName("Should refuse to reopen a vacancy that is already open")
    void shouldNotReopenOpenJob() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(existingJob(true)));

        assertThatThrownBy(() -> jobService.reopenJob(1L))
                .isInstanceOf(InvalidRequestException.class);
        verify(jobRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should fail to close a vacancy that does not exist")
    void shouldThrowWhenClosingMissingJob() {
        when(jobRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.closeJob(9L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should hide an expired vacancy from candidates")
    void shouldHideExpiredJobFromCandidate() {
        signInAs("ROLE_CANDIDATE");
        when(jobRepository.findById(1L)).thenReturn(Optional.of(jobWithDeadline(LocalDate.now().minusDays(1))));

        assertThatThrownBy(() -> jobService.getJobById(1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should still show a vacancy to candidates on its deadline day")
    void shouldShowJobOnDeadlineDay() {
        signInAs("ROLE_CANDIDATE");
        when(jobRepository.findById(1L)).thenReturn(Optional.of(jobWithDeadline(LocalDate.now())));

        assertThat(jobService.getJobById(1L).getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should refuse to publish a vacancy whose deadline has passed")
    void shouldNotPublishExpiredJob() {
        when(jobRepository.findById(1L)).thenReturn(Optional.of(jobWithDeadline(LocalDate.now().minusDays(1))));

        assertThatThrownBy(() -> jobService.publishJob(1L))
                .isInstanceOf(InvalidRequestException.class);
        verify(jobRepository, never()).save(any());
    }

    private Job jobWithDeadline(LocalDate deadline) {
        Job job = existingJob(true);
        job.setApplicationDeadline(deadline);
        return job;
    }

    @Test
    @DisplayName("Search: Should match the title ignoring case and surrounding spaces")
    void shouldSearchTitleIgnoringCase() {
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(titled("Senior Java Engineer"), titled("DevOps Lead")));

        assertThat(jobService.searchActiveJobs("  JAVA ")).extracting(JobResponseDto::getTitle)
                .containsExactly("Senior Java Engineer");
    }

    @Test
    @DisplayName("Search: A blank query should return every open vacancy")
    void shouldReturnAllForBlankSearch() {
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(titled("Senior Java Engineer"), titled("DevOps Lead")));

        assertThat(jobService.searchActiveJobs("   ")).hasSize(2);
        assertThat(jobService.searchActiveJobs(null)).hasSize(2);
    }

    @Test
    @DisplayName("Search: Special characters should be matched literally, not as patterns")
    void shouldTreatSearchTextLiterally() {
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(titled("Engineer (Java)"), titled("Data Analyst")));

        assertThat(jobService.searchActiveJobs("(java)")).extracting(JobResponseDto::getTitle)
                .containsExactly("Engineer (Java)");
        assertThat(jobService.searchActiveJobs("%")).isEmpty();
        assertThat(jobService.searchActiveJobs(".*")).isEmpty();
    }

    @Test
    @DisplayName("Filter: Should keep only vacancies in the chosen category, location and employment type")
    void shouldFilterByCategoryLocationAndType() {
        Job match = existingJob(true);
        match.setCategory("DevOps");
        Job otherLocation = existingJob(true);
        otherLocation.setCategory("DevOps");
        otherLocation.setLocation("Dhaka");
        Job otherType = existingJob(true);
        otherType.setCategory("DevOps");
        otherType.setEmploymentType("Contract");
        Job otherCategory = existingJob(true);
        otherCategory.setCategory("Data");
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(match, otherLocation, otherType, otherCategory));

        assertThat(jobService.searchActiveJobs(null, "devops", " khulna ", "FULL-TIME"))
                .hasSize(1);
    }

    @Test
    @DisplayName("Filter: Should combine the title search with the filters")
    void shouldCombineTitleWithFilters() {
        Job javaInKhulna = titled("Senior Java Engineer");
        Job javaInDhaka = titled("Junior Java Engineer");
        javaInDhaka.setLocation("Dhaka");
        Job devOpsInKhulna = titled("DevOps Lead");
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(javaInKhulna, javaInDhaka, devOpsInKhulna));

        assertThat(jobService.searchActiveJobs("java", null, "Khulna", null))
                .extracting(JobResponseDto::getTitle)
                .containsExactly("Senior Java Engineer");
    }

    @Test
    @DisplayName("Filter: Blank filters should be ignored")
    void shouldIgnoreBlankFilters() {
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(existingJob(true), titled("DevOps Lead")));

        assertThat(jobService.searchActiveJobs(" ", "  ", "", null)).hasSize(2);
    }

    @Test
    @DisplayName("Filter: A vacancy with no category should not match a category filter")
    void shouldNotMatchMissingCategory() {
        when(jobRepository.findOpenForApplications(LocalDate.now()))
                .thenReturn(List.of(existingJob(true)));

        assertThat(jobService.searchActiveJobs(null, "DevOps", null, null)).isEmpty();
    }

    @Test
    @DisplayName("Filter: Category filter should match literally, not as a pattern")
    void shouldMatchCategoryLiterally() {
        Job job = existingJob(true);
        job.setCategory("Data");
        when(jobRepository.findOpenForApplications(LocalDate.now())).thenReturn(List.of(job));

        assertThat(jobService.searchActiveJobs(null, ".*", null, null)).isEmpty();
    }

    private Job titled(String title) {
        Job job = existingJob(true);
        job.setTitle(title);
        return job;
    }

    private void returnSavedJob() {
        when(jobRepository.save(any(Job.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void signInAs(String role) {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("user", "password", role));
    }

    private Job existingJob(boolean active) {
        return Job.builder()
                .id(1L)
                .title("Backend Engineer")
                .department("Engineering")
                .location("Khulna")
                .employmentType("Full-Time")
                .description("Build REST APIs.")
                .active(active)
                .build();
    }

    private JobRequestDto.JobRequestDtoBuilder validRequest() {
        return JobRequestDto.builder()
                .title("Backend Engineer")
                .department("Engineering")
                .location("Khulna")
                .employmentType("Full-Time")
                .description("Build REST APIs.");
    }
}
