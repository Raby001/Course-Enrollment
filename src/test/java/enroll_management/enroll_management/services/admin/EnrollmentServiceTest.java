package enroll_management.enroll_management.services.admin;

import enroll_management.enroll_management.Entities.Course;
import enroll_management.enroll_management.Entities.Enrollment;
import enroll_management.enroll_management.Entities.Schedule;
import enroll_management.enroll_management.Entities.User;
import enroll_management.enroll_management.dto.admin.EnrollmentCreateDto;
import enroll_management.enroll_management.dto.admin.EnrollmentDto;
import enroll_management.enroll_management.enums.EnrollmentStatus;
import enroll_management.enroll_management.enums.ScheduleStatus;
import enroll_management.enroll_management.exception.ResourceNotFoundException;
import enroll_management.enroll_management.repositories.CourseRepository;
import enroll_management.enroll_management.repositories.EnrollmentRepository;
import enroll_management.enroll_management.repositories.ScheduleRepository;
import enroll_management.enroll_management.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnrollmentServiceTest {

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ScheduleRepository scheduleRepository;

    @InjectMocks
    private EnrollmentService enrollmentService;

    private User student;
    private Course existingCourse;
    private Course targetCourse;
    private Authentication studentAuth;
    private Authentication adminAuth;

    @BeforeEach
    void setUp() {
        student = new User();
        student.setId(1L);
        student.setUsername("student1");
        student.setFirstName("Jane");
        student.setLastName("Doe");

        existingCourse = new Course();
        existingCourse.setId(10L);
        existingCourse.setCourseCode("CS101");
        existingCourse.setCourseName("Data Structures");
        existingCourse.setMaxCapacity(30);

        targetCourse = new Course();
        targetCourse.setId(20L);
        targetCourse.setCourseCode("CS201");
        targetCourse.setCourseName("Operating Systems");
        targetCourse.setMaxCapacity(30);

        studentAuth = new UsernamePasswordAuthenticationToken(
                "student1",
                "password",
                List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))
        );

        adminAuth = new UsernamePasswordAuthenticationToken(
                "admin",
                "password",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
    }

    @Test
    void createEnrollment_whenNewStartsDuringExisting_throwsScheduleConflict() {
        Schedule existingSchedule = buildSchedule(existingCourse, DayOfWeek.MONDAY, 8, 0, 10, 0, "SCHEDULED");
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.MONDAY, 9, 0, 11, 0, "SCHEDULED");

        stubStudentEnrollmentPrerequisites(List.of(newSchedule), List.of(activeEnrollment(existingCourse)), List.of(existingSchedule));

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> enrollmentService.createEnrollment(dto, studentAuth)
        );

        assertTrue(ex.getMessage().contains("Schedule conflict"));
        assertTrue(ex.getMessage().contains("Data Structures"));
        assertTrue(ex.getMessage().contains("MONDAY"));
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void createEnrollment_whenNewEndsDuringExisting_throwsScheduleConflict() {
        Schedule existingSchedule = buildSchedule(existingCourse, DayOfWeek.MONDAY, 8, 0, 10, 0, "SCHEDULED");
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.MONDAY, 7, 0, 9, 0, "SCHEDULED");

        stubStudentEnrollmentPrerequisites(List.of(newSchedule), List.of(activeEnrollment(existingCourse)), List.of(existingSchedule));

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        assertThrows(IllegalStateException.class, () -> enrollmentService.createEnrollment(dto, studentAuth));
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void createEnrollment_whenNewIsBackToBackWithExisting_succeeds() {
        Schedule existingSchedule = buildSchedule(existingCourse, DayOfWeek.MONDAY, 8, 0, 10, 0, "SCHEDULED");
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.MONDAY, 10, 0, 12, 0, "SCHEDULED");

        stubStudentEnrollmentPrerequisites(List.of(newSchedule), List.of(activeEnrollment(existingCourse)), List.of(existingSchedule));
        stubSaveEnrollment();

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        EnrollmentDto result = enrollmentService.createEnrollment(dto, studentAuth);

        assertNotNull(result);
        assertEquals(EnrollmentStatus.ENROLLED, result.getStatus());
        assertEquals(targetCourse.getId(), result.getCourseId());
        verify(enrollmentRepository).save(any(Enrollment.class));
    }

    @Test
    void createEnrollment_whenDifferentDayOfWeek_succeeds() {
        Schedule existingSchedule = buildSchedule(existingCourse, DayOfWeek.MONDAY, 8, 0, 10, 0, "SCHEDULED");
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.TUESDAY, 9, 0, 11, 0, "SCHEDULED");

        stubStudentEnrollmentPrerequisites(List.of(newSchedule), List.of(activeEnrollment(existingCourse)), List.of(existingSchedule));
        stubSaveEnrollment();

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        EnrollmentDto result = enrollmentService.createEnrollment(dto, studentAuth);

        assertNotNull(result);
        verify(enrollmentRepository).save(any(Enrollment.class));
    }

    @Test
    void createEnrollment_whenSchedulesAreCancelled_ignoresConflictAndSucceeds() {
        Schedule cancelledExisting = buildSchedule(existingCourse, DayOfWeek.MONDAY, 8, 0, 10, 0, "CANCELLED");
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.MONDAY, 9, 0, 11, 0, "SCHEDULED");

        stubStudentEnrollmentPrerequisites(List.of(newSchedule), List.of(activeEnrollment(existingCourse)), List.of(cancelledExisting));
        stubSaveEnrollment();

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        EnrollmentDto result = enrollmentService.createEnrollment(dto, studentAuth);

        assertNotNull(result);
        verify(enrollmentRepository).save(any(Enrollment.class));
    }

    @Test
    void createEnrollment_whenStudentHasNoActiveEnrolledCourses_succeeds() {
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.MONDAY, 9, 0, 11, 0, "SCHEDULED");

        when(userRepository.findByUsername("student1")).thenReturn(Optional.of(student));
        when(courseRepository.findById(targetCourse.getId())).thenReturn(Optional.of(targetCourse));
        when(enrollmentRepository.existsByStudentIdAndCourseId(student.getId(), targetCourse.getId())).thenReturn(false);
        when(enrollmentRepository.countByCourseIdAndStatus(targetCourse.getId(), EnrollmentStatus.ENROLLED)).thenReturn(0L);
        when(scheduleRepository.findByCourseIdAndStatusNot(targetCourse.getId(), ScheduleStatus.CANCELLED.name()))
                .thenReturn(List.of(newSchedule));
        when(enrollmentRepository.findByStudentIdAndStatus(student.getId(), EnrollmentStatus.ENROLLED))
                .thenReturn(Collections.emptyList());
        stubSaveEnrollment();

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        EnrollmentDto result = enrollmentService.createEnrollment(dto, studentAuth);

        assertNotNull(result);
        verify(scheduleRepository, never()).findByCourseIdInAndStatusNot(any(), any());
        verify(enrollmentRepository).save(any(Enrollment.class));
    }

    @Test
    void createEnrollment_whenTargetCourseHasNoActiveSchedules_succeeds() {
        when(userRepository.findByUsername("student1")).thenReturn(Optional.of(student));
        when(courseRepository.findById(targetCourse.getId())).thenReturn(Optional.of(targetCourse));
        when(enrollmentRepository.existsByStudentIdAndCourseId(student.getId(), targetCourse.getId())).thenReturn(false);
        when(enrollmentRepository.countByCourseIdAndStatus(targetCourse.getId(), EnrollmentStatus.ENROLLED)).thenReturn(0L);
        when(scheduleRepository.findByCourseIdAndStatusNot(targetCourse.getId(), ScheduleStatus.CANCELLED.name()))
                .thenReturn(Collections.emptyList());
        stubSaveEnrollment();

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        EnrollmentDto result = enrollmentService.createEnrollment(dto, studentAuth);

        assertNotNull(result);
        verify(enrollmentRepository, never()).findByStudentIdAndStatus(any(), any());
        verify(enrollmentRepository).save(any(Enrollment.class));
    }

    @Test
    void createEnrollment_asAdminWithScheduleConflict_throwsIllegalStateException() {
        Schedule existingSchedule = buildSchedule(existingCourse, DayOfWeek.WEDNESDAY, 13, 0, 15, 0, "SCHEDULED");
        Schedule newSchedule = buildSchedule(targetCourse, DayOfWeek.WEDNESDAY, 14, 0, 16, 0, "SCHEDULED");

        when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
        when(courseRepository.findById(targetCourse.getId())).thenReturn(Optional.of(targetCourse));
        when(enrollmentRepository.existsByStudentIdAndCourseId(student.getId(), targetCourse.getId())).thenReturn(false);
        when(enrollmentRepository.countByCourseIdAndStatus(targetCourse.getId(), EnrollmentStatus.ENROLLED)).thenReturn(5L);
        when(scheduleRepository.findByCourseIdAndStatusNot(targetCourse.getId(), ScheduleStatus.CANCELLED.name()))
                .thenReturn(List.of(newSchedule));
        when(enrollmentRepository.findByStudentIdAndStatus(student.getId(), EnrollmentStatus.ENROLLED))
                .thenReturn(List.of(activeEnrollment(existingCourse)));
        when(scheduleRepository.findByCourseIdInAndStatusNot(List.of(existingCourse.getId()), ScheduleStatus.CANCELLED.name()))
                .thenReturn(List.of(existingSchedule));

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setStudentId(student.getId());
        dto.setCourseId(targetCourse.getId());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> enrollmentService.createEnrollment(dto, adminAuth)
        );

        assertTrue(ex.getMessage().contains("Schedule conflict"));
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void createEnrollment_whenCourseFull_rejectsBeforeScheduleConflictCheck() {
        targetCourse.setMaxCapacity(10);

        when(userRepository.findByUsername("student1")).thenReturn(Optional.of(student));
        when(courseRepository.findById(targetCourse.getId())).thenReturn(Optional.of(targetCourse));
        when(enrollmentRepository.existsByStudentIdAndCourseId(student.getId(), targetCourse.getId())).thenReturn(false);
        when(enrollmentRepository.countByCourseIdAndStatus(targetCourse.getId(), EnrollmentStatus.ENROLLED)).thenReturn(10L);

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(targetCourse.getId());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> enrollmentService.createEnrollment(dto, studentAuth)
        );

        assertTrue(ex.getMessage().contains("already full"));
        verifyNoInteractions(scheduleRepository);
    }

    @Test
    void createEnrollment_whenCourseDoesNotExist_throwsResourceNotFound() {
        when(userRepository.findByUsername("student1")).thenReturn(Optional.of(student));
        when(courseRepository.findById(999L)).thenReturn(Optional.empty());

        EnrollmentCreateDto dto = new EnrollmentCreateDto();
        dto.setCourseId(999L);

        assertThrows(ResourceNotFoundException.class, () -> enrollmentService.createEnrollment(dto, studentAuth));
        verifyNoInteractions(scheduleRepository);
    }

    private void stubStudentEnrollmentPrerequisites(List<Schedule> newCourseSchedules,
                                                    List<Enrollment> activeEnrollments,
                                                    List<Schedule> existingSchedules) {
        when(userRepository.findByUsername("student1")).thenReturn(Optional.of(student));
        when(courseRepository.findById(targetCourse.getId())).thenReturn(Optional.of(targetCourse));
        when(enrollmentRepository.existsByStudentIdAndCourseId(student.getId(), targetCourse.getId())).thenReturn(false);
        when(enrollmentRepository.countByCourseIdAndStatus(targetCourse.getId(), EnrollmentStatus.ENROLLED)).thenReturn(1L);
        when(scheduleRepository.findByCourseIdAndStatusNot(targetCourse.getId(), ScheduleStatus.CANCELLED.name()))
                .thenReturn(newCourseSchedules);
        when(enrollmentRepository.findByStudentIdAndStatus(student.getId(), EnrollmentStatus.ENROLLED))
                .thenReturn(activeEnrollments);
        when(scheduleRepository.findByCourseIdInAndStatusNot(List.of(existingCourse.getId()), ScheduleStatus.CANCELLED.name()))
                .thenReturn(existingSchedules);
    }

    private void stubSaveEnrollment() {
        when(enrollmentRepository.save(any(Enrollment.class))).thenAnswer(invocation -> {
            Enrollment saved = invocation.getArgument(0);
            saved.setId(100L);
            return saved;
        });
    }

    private Enrollment activeEnrollment(Course course) {
        Enrollment enrollment = new Enrollment(student, course);
        enrollment.setStatus(EnrollmentStatus.ENROLLED);
        return enrollment;
    }

    private Schedule buildSchedule(Course course,
                                   DayOfWeek dayOfWeek,
                                   int startHour,
                                   int startMin,
                                   int endHour,
                                   int endMin,
                                   String status) {
        Schedule schedule = new Schedule();
        schedule.setCourse(course);
        schedule.setDayOfWeek(dayOfWeek);
        schedule.setStartTime(LocalTime.of(startHour, startMin));
        schedule.setEndTime(LocalTime.of(endHour, endMin));
        schedule.setStatus(status);
        return schedule;
    }
}
